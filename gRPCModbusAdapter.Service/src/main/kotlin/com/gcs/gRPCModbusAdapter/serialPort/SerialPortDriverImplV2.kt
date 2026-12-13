package com.gcs.gRPCModbusAdapter.serialPort

import com.fazecast.jSerialComm.SerialPort
import com.fazecast.jSerialComm.SerialPortIOException
import com.fazecast.jSerialComm.SerialPortInvalidPortException
import com.fazecast.jSerialComm.SerialPortTimeoutException
import com.gcs.gRPCModbusAdapter.config.SerialPortConfig
import com.google.common.util.concurrent.Monitor
import io.micrometer.core.instrument.Counter
import mu.KotlinLogging
import org.springframework.boot.actuate.health.Health
import reactor.core.Disposable
import reactor.core.publisher.Flux
import reactor.core.publisher.FluxSink
import reactor.core.publisher.Sinks
import reactor.core.publisher.SynchronousSink
import reactor.core.scheduler.Scheduler
import reactor.util.retry.Retry
import java.time.Duration
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.system.measureTimeMillis


class SerialPortDriverImplV2(
    private val cfg: SerialPortConfig,
    private val scheduler: Scheduler,
    private val serialPortFactory: (String) -> SerialPort,
    private val writtenBytesCounter: Counter,
    private val readBytesCounter: Counter,
) : SerialPortDriver {
    private val logger = KotlinLogging.logger {}
    private val id = AtomicInteger(0)
    private val running = AtomicBoolean(false)

    /**
     * The command stream is re-created on every (re)initialisation of the port. A unicast
     * sink allows a single subscriber only, so a fresh instance is required each time the
     * driver reopens the underlying port (e.g. after a USB serial disconnect).
     */
    @Volatile
    private var requestsStream: Sinks.Many<Triple<Int, ByteArray, FluxSink<Byte>>> =
        Sinks.many().unicast().onBackpressureError()

    // Written on the serial thread (rs485driver-1) and read by health() from the HTTP thread.
    @Volatile
    private var lastError: String? = null
    private val subscription: Disposable
    private val lock: Monitor = Monitor()

    override val name: String
        get() = cfg.name

    override val isRunning: Boolean
        get() = running.get()

    init {
        subscription = Flux.create<Unit> { observer ->
            // Called when the underlying port dies for good (e.g. the USB serial adapter was
            // disconnected - "disabled by hub (EMI?)" - or a write returned short because the
            // file descriptor became invalid). By erroring the create-observer the retryWhen
            // below tears the current subscription down and re-opens the port, instead of
            // leaving it permanently dead. The signal is deferred to the scheduler so that we
            // never error the observer from inside a command handler owned by the very
            // subscription we are about to tear down.
            val onFatalPortError: (Throwable) -> Unit = { cause ->
                logger.warn { "$name - fatal port error - re-initialising the port: ${cause.message}" }
                lastError = "port error - ${cause.message}"
                running.set(false)
                try {
                    scheduler.schedule { if (!observer.isCancelled) observer.error(cause) }
                } catch (err: Exception) {
                    logger.debug { "$name - could not schedule re-init (${err.message}); signalling directly" }
                    runCatching { observer.error(cause) }
                }
            }

            try {
                logger.debug { "initializing serial port [${scheduler.now(TimeUnit.SECONDS)}]" }
                val serialPort = serialPortFactory(cfg.name)
                logger.debug { "setting port parameters..." }

                logger.debug { "registering data listener..." }
                with(serialPort) {
                    setComPortParameters(cfg.baudRate, cfg.dataBits, cfg.stopBits.value, cfg.parity.value)
                    setComPortTimeouts(SerialPort.TIMEOUT_READ_SEMI_BLOCKING, READ_WAIT_TIMEOUT, 0)
                    if (!openPort()) {
                        logger.warn { "openPort returned false" }
                        observer.error(Exception("openPort returned false"))
                        return@create
                    }
                }

                val stream = Sinks.many().unicast().onBackpressureError<Triple<Int, ByteArray, FluxSink<Byte>>>()
                requestsStream = stream

                val commandStreamToken = stream
                    .asFlux()
                    .publishOn(scheduler)
                    .handle<Unit> { it, sink ->
                        processRequest(serialPort, it.first, it.second, it.third, sink, onFatalPortError)
                    }
                    .subscribe()

                observer.onCancel {
                    if (running.get()) {
                        logger.debug { "closing serial port due to cancel event" }
                        onCleanup(commandStreamToken, serialPort)
                    }
                }

                observer.onDispose {
                    if (running.get()) {
                        logger.debug { "closing serial port due to unsubscribe event" }
                        onCleanup(commandStreamToken, serialPort)
                    }
                }

                logger.debug { "all is initialized" }
                running.set(true)
                lastError = ""
                observer.next(Unit)

            } catch (err: SerialPortInvalidPortException) {
                lastError = "invalid serial port specification - ${err.message}"
                observer.error(RetryableException("$name - InvalidPort: ${err.message}"))
            }catch (err: SerialPortIOException) {
                lastError = "serial port IO exception - ${err.message}"
                observer.error(RetryableException("$name - I/O Exception: ${err.message}"))
            } catch (err: Exception) {
                lastError = "unhandled error - ${err.message} <${err.javaClass.name}>"
                observer.error(RetryableException("$name - ${err.message} <${err.javaClass.name}>"))
            }
        }
            .retryWhen(
                Retry.fixedDelay(Long.MAX_VALUE, Duration.ofSeconds(5L)).scheduler(scheduler))
            .subscribe(
                { logger.info { "serial port $name is up and running with settings $cfg" } },
                { err ->
                    lastError = "cannot initialize serial port ${cfg.name} - ${err.message} <${err.javaClass.name}>"
                    logger.error { lastError }
                })
    }

    override fun communicateAsync(data: ByteArray): Flux<Byte> {
        val cmdId = id.incrementAndGet()

        if (isRunning.not()) {
            return Flux.error(IllegalStateException("$name - failed to schedule command $cmdId - port not initialized!"))
        }

        return Flux.create<Byte?> {
            val cmd = Triple(cmdId, data, it)
            val result = requestsStream.tryEmitNext(cmd)
            if (result != Sinks.EmitResult.OK) {
                it.error(Exception("$name - failed to schedule command ${cmd.first} -> ${result.name}"))
            }
        }.delaySubscription(Duration.ofMillis(10L), scheduler)
    }

    override fun dispose() {
        logger.info { "Shutting down serial port service" }
        subscription.dispose()
    }


    private fun processRequest(
        port: SerialPort,
        cmdId: Int,
        bytes: ByteArray,
        responseOutStream: FluxSink<Byte>,
        processingComplete: SynchronousSink<Unit>,
        onFatalPortError: (Throwable) -> Unit
    ) {
        lock.enterInterruptibly()

        try {
            logger.debug { "$name - about to execute command $cmdId... [${bytes.size} bytes]" }

            port.flushIOBuffers()

            val writtenBytes = port.writeBytes(bytes, bytes.size)
            writtenBytesCounter.increment(writtenBytes.toDouble())

            if (writtenBytes != bytes.size) {
                // A short write means the underlying file descriptor is unusable - typically the
                // USB serial adapter was disconnected (dmesg: "disabled by hub (EMI?)"). Ask the
                // driver to re-open the port instead of leaving it permanently dead.
                val msg = "$name - could not write all required bytes for command $cmdId (wrote $writtenBytes/${bytes.size})"
                logger.warn { msg }
                responseOutStream.error(Exception(msg))
                // Close the dead descriptor here: onCleanup is guarded by isRunning, which the
                // fatal-error signal below turns off, so it would skip closing this port.
                runCatching { port.closePort() }
                onFatalPortError(RetryableException("$name - port write failed (wrote $writtenBytes/${bytes.size})"))
                return
            }

            val input = port.inputStream
            var retriesLeft = MAX_RETRIES_ON_TIMEOUT
            var totalBytes = 0

            val timeTaken = measureTimeMillis {
                try {
                    var readBytes = 0
                    while (!responseOutStream.isCancelled) {
                        try {
                            val data = input.read()
                            if (data != -1) {
                                ++readBytes
                                ++totalBytes
                                readBytesCounter.increment()
                                responseOutStream.next(data.toByte())
                            } else {
                                responseOutStream.error(Exception("end of stream detected"))
                                break
                            }
                        } catch (e: SerialPortTimeoutException) {
                            if (--retriesLeft >= 0) {
                                logger.debug { "$name - timeout while waiting for response of $cmdId; read $readBytes bytes so far..." }
                            } else {
                                logger.warn { "$name - reached $MAX_RETRIES_ON_TIMEOUT retires for $cmdId; read total $totalBytes bytes" }
                                throw e
                            }
                        }
                    }
                    logger.debug { "$name - caller for $cmdId cancelled data collection after collecting $readBytes bytes" }
                } catch (e: SerialPortIOException) {
                    logger.warn { "$name - command $cmdId failed with an I/O error - re-initialising the port: ${e.message}" }
                    responseOutStream.error(e)
                    runCatching { port.closePort() }
                    onFatalPortError(RetryableException("$name - I/O error: ${e.message}"))
                    return
                } catch (e: Exception) {
                    logger.warn { "$name - command $cmdId failed to execute with ${e.message} <${e.javaClass.name}>" }
                    responseOutStream.error(e)
                    return
                }
            }
            logger.debug { "$name command $cmdId complete after $timeTaken millis" }
        } finally {
            lock.leave()
            // The sink may already be terminated when a fatal error is tearing the port down.
            runCatching { processingComplete.next(Unit) }
        }
    }

    private fun onCleanup(commandHandlerToken: Disposable, serialPort: SerialPort) {
        commandHandlerToken.dispose()
        running.set(false)
        with(serialPort) {
            // The device may already be gone - closing a dead port must not break re-init.
            runCatching { removeDataListener() }
            runCatching { closePort() }
        }
    }

    override fun health(): Health {
        return if (isRunning) {
            Health.up().build()
        } else if (subscription.isDisposed) {
            Health.down().withDetail("status", "already disposed").build()
        } else {
            Health.outOfService().withDetail("lastError", lastError).build()
        }
    }

    companion object {
        const val MAX_RETRIES_ON_TIMEOUT = 4
        const val READ_WAIT_TIMEOUT = 250
    }
}