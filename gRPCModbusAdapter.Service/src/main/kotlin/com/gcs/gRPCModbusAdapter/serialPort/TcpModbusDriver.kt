package com.gcs.gRPCModbusAdapter.serialPort

import com.gcs.gRPCModbusAdapter.functions.utils.toHexString
import mu.KotlinLogging
import org.springframework.boot.actuate.health.Health
import reactor.core.Disposable
import reactor.core.publisher.Flux
import reactor.core.publisher.Sinks
import reactor.core.scheduler.Scheduler
import reactor.util.retry.Retry
import java.io.IOException
import java.io.InputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.time.Duration
import java.util.concurrent.CompletableFuture
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * Creates the TCP socket used by a [TcpModbusDriver]. Injected so tests can supply a
 * loopback/fake socket instead of opening a real connection.
 */
fun interface TcpSocketFactory {
    fun create(host: String, port: Int, connectTimeoutMillis: Int): Socket
}

/**
 * A Modbus TCP master that presents itself to the rest of the adapter as a
 * [SerialPortDriver]. The device and function layers are protocol agnostic: they hand
 * a Modbus **RTU** frame (`[slave id][PDU][CRC]`) to [communicateAsync] and expect the
 * response back in the same shape.
 *
 * A request drops the RTU slave address and CRC, wraps the PDU in a Modbus TCP MBAP
 * header and sends it over a persistent socket; the MBAP response is reshaped back
 * into an RTU frame (slave id + PDU + 2 placeholder CRC bytes) so the shared
 * [com.gcs.gRPCModbusAdapter.functions.ModbusFunctionBase] parsing works unchanged.
 * The placeholder CRC is never checked because this driver is a [CrcFreeTransport].
 *
 * A single serialised worker (the shared [scheduler]) owns all socket I/O, so requests
 * can never interleave on the wire, mirroring [SerialPortDriverImpl].
 */
class TcpModbusDriver(
    override val name: String,
    private val host: String,
    private val port: Int,
    private val connectTimeoutMillis: Int,
    private val responseTimeoutMillis: Int,
    private val scheduler: Scheduler,
    private val socketFactory: TcpSocketFactory = TcpSocketFactory { targetHost, targetPort, timeout ->
        Socket().apply { connect(InetSocketAddress(targetHost, targetPort), timeout) }
    },
) : SerialPortDriver, CrcFreeTransport {

    private val logger = KotlinLogging.logger {}

    private val id = AtomicInteger(0)
    private val transactionId = AtomicInteger(0)
    private val running = AtomicBoolean(false)

    @Volatile private var socket: Socket? = null
    @Volatile private var lastError: String? = null

    private val commandsStream = Sinks.many().unicast()
        .onBackpressureBuffer<Triple<Int, ByteArray, CompletableFuture<List<Byte>>>>()

    private val linkSubscription: Disposable
    private val requestSubscription: Disposable

    init {
        // Keep trying to (re)open the link; the ESP32 only binds port 502 once WiFi
        // is up, so the first attempts may legitimately fail.
        linkSubscription = Flux.create<Unit> { observer ->
            try {
                logger.debug { "$name - opening Modbus TCP link to $host:$port" }
                connect()
                observer.onCancel { closeQuietly() }
                observer.onDispose { closeQuietly() }
                running.set(true)
                lastError = null
                observer.next(Unit)
            } catch (err: Exception) {
                lastError = "$name - cannot connect to $host:$port - ${err.message} <${err.javaClass.name}>"
                observer.error(RetryableException(lastError!!))
            }
        }
            .retryWhen(Retry.fixedDelay(RETRY_FOREVER, Duration.ofSeconds(5L)).scheduler(scheduler))
            .subscribe(
                { logger.info { "modbus tcp link $name ($host:$port) is up" } },
                { err -> logger.error { lastError ?: err.message } })

        requestSubscription = commandsStream.asFlux()
            .publishOn(scheduler)
            .subscribe { (cmdId, frame, result) -> onHandleCommand(cmdId, frame, result) }
    }

    override val isRunning: Boolean
        get() = running.get()

    override fun communicateAsync(data: ByteArray): Flux<Byte> {
        val cmdId = id.incrementAndGet()

        if (!running.get()) {
            return Flux.error(IllegalStateException("$name - failed to schedule command $cmdId - link not initialized!"))
        }

        val result = CompletableFuture<List<Byte>>()
        val cmd = Triple(cmdId, data, result)
        val emitResult = commandsStream.tryEmitNext(cmd)
        return if (emitResult != Sinks.EmitResult.OK) {
            Flux.error(Exception("$name - failed to schedule command $cmdId -> ${emitResult.name}"))
        } else {
            Flux.create { sink ->
                result.handle { value, error ->
                    if (error != null) {
                        sink.error(error)
                    } else {
                        value.forEach(sink::next)
                        sink.complete()
                    }
                }
            }
        }
    }

    override fun dispose() {
        logger.info { "shutting down modbus tcp link $name" }
        running.set(false)
        requestSubscription.dispose()
        linkSubscription.dispose()
        closeQuietly()
    }

    override fun isDisposed(): Boolean = linkSubscription.isDisposed

    override fun health(): Health {
        val active = socket
        return when {
            !running.get() -> Health.outOfService().withDetail("status", lastError ?: "not connected").build()
            active == null || active.isClosed -> Health.outOfService().withDetail("status", "socket not open").build()
            else -> Health.up().withDetail("endpoint", "$host:$port").build()
        }
    }

    // ── internals ─────────────────────────────────────────────────────────

    private fun connect() {
        closeQuietly()
        val fresh = socketFactory.create(host, port, connectTimeoutMillis)
        fresh.tcpNoDelay = true
        fresh.soTimeout = responseTimeoutMillis
        socket = fresh
    }

    private fun closeQuietly() {
        val current = socket
        socket = null
        try {
            current?.close()
        } catch (_: Exception) {
            // best effort
        }
    }

    private fun ensureConnected(): Socket {
        val current = socket
        if (current != null && current.isConnected && !current.isClosed) {
            return current
        }
        logger.debug { "$name - (re)connecting to $host:$port" }
        connect()
        return socket ?: throw IOException("$name - no socket after connect")
    }


    private fun onHandleCommand(cmdId: Int, frame: ByteArray, result: CompletableFuture<List<Byte>>) {
        try {
            if (frame.size < 4) {
                throw IOException("$name - command $cmdId frame too short (${frame.size} bytes)")
            }
            val activeSocket = ensureConnected()
            val unitId = frame[0]
            // Strip the RTU slave address (first byte) and the 2 trailing CRC bytes.
            val pdu = frame.copyOfRange(1, frame.size - 2)

            val request = buildRequest(unitId, pdu)
            val output = activeSocket.getOutputStream()
            output.write(request)
            output.flush()
            logger.trace { "$name - command $cmdId sent ${request.size} bytes: ${request.toHexString()}" }

            result.complete(readResponse(activeSocket.inputStream, request))
        } catch (err: Exception) {
            logger.debug { "$name - command $cmdId failed: ${err.message} <${err.javaClass.name}>" }
            // Drop the link so the next attempt reconnects cleanly (a timed-out read
            // might otherwise leave a late frame in the stream).
            closeQuietly()
            result.completeExceptionally(err)
        }
    }

    private fun buildRequest(unitId: Byte, pdu: ByteArray): ByteArray {
        val transaction = transactionId.incrementAndGet() and 0xFFFF
        val request = ByteArray(MBAP_LENGTH + pdu.size)
        request[0] = (transaction shr 8).toByte()
        request[1] = (transaction and 0xFF).toByte()
        request[2] = 0                                    // protocol id = 0 (Modbus)
        request[3] = 0
        val length = 1 + pdu.size                         // unit id + PDU
        request[4] = (length shr 8).toByte()
        request[5] = (length and 0xFF).toByte()
        request[6] = unitId
        pdu.copyInto(request, MBAP_LENGTH)
        return request
    }

    /**
     * Reads one MBAP frame and returns it reshaped as an RTU response frame so the
     * shared parsing keeps working: `[unitId][PDU][crcLo][crcHi]` (the CRC bytes are
     * placeholders - TCP frames are not CRC-validated).
     */
    private fun readResponse(input: InputStream, request: ByteArray): List<Byte> {
        val header = readExact(input, MBAP_LENGTH)

        val expectedTransaction = ((request[0].toInt() and 0xFF) shl 8) or (request[1].toInt() and 0xFF)
        val transaction = ((header[0].toInt() and 0xFF) shl 8) or (header[1].toInt() and 0xFF)
        val protocolId = ((header[2].toInt() and 0xFF) shl 8) or (header[3].toInt() and 0xFF)
        val length = ((header[4].toInt() and 0xFF) shl 8) or (header[5].toInt() and 0xFF)
        val unitId = header[6]

        if (protocolId != 0) {
            throw IOException("$name - invalid MBAP protocol id $protocolId")
        }
        if (transaction != expectedTransaction) {
            throw IOException("$name - transaction id mismatch: expected $expectedTransaction, got $transaction")
        }
        if (length < 2) {
            throw IOException("$name - invalid MBAP length $length")
        }

        val pdu = readExact(input, length - 1)
        if (pdu.isEmpty()) {
            throw IOException("$name - empty PDU")
        }

        val function = pdu[0].toInt() and 0xFF
        if ((function and 0x80) != 0) {
            val code = if (pdu.size > 1) pdu[1].toInt() and 0xFF else 0
            throw ModbusTcpException(
                "$name - exception response to function 0x%02X: code 0x%02X".format(function and 0x7F, code))
        }

        val response = ArrayList<Byte>(pdu.size + 3)
        response.add(unitId)
        pdu.forEach { response.add(it) }
        response.add(0)   // placeholder CRC low
        response.add(0)   // placeholder CRC high
        return response
    }

    private fun readExact(input: InputStream, count: Int): ByteArray {
        val buffer = ByteArray(count)
        var read = 0
        while (read < count) {
            val n = input.read(buffer, read, count - read)
            if (n < 0) {
                throw IOException("$name - connection closed after $read of $count bytes")
            }
            read += n
        }
        return buffer
    }

    companion object {
        /** MBAP header length that precedes every Modbus TCP PDU. */
        const val MBAP_LENGTH = 7

        /** Retry.fixedDelay sentinel: keep retrying the link open forever. */
        const val RETRY_FOREVER = Long.MAX_VALUE
    }

}

/** A Modbus TCP exception response (function code with the 0x80 bit set). */
class ModbusTcpException(message: String) : IOException(message)

