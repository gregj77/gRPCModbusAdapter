package com.gcs.gRPCModbusAdapter.functions

import com.fazecast.jSerialComm.SerialPortTimeoutException
import com.gcs.gRPCModbusAdapter.functions.args.FunctionArgs
import com.gcs.gRPCModbusAdapter.functions.utils.CommunicationLogger
import com.gcs.gRPCModbusAdapter.functions.utils.MessageCRCService
import com.gcs.gRPCModbusAdapter.functions.utils.toHexString
import mu.KLogger
import org.springframework.beans.factory.annotation.Autowired
import reactor.core.Exceptions
import reactor.core.publisher.Flux
import reactor.core.publisher.Mono
import reactor.core.publisher.SignalType
import reactor.core.scheduler.Scheduler
import reactor.util.retry.Retry
import reactor.util.retry.Retry.RetrySignal
import java.net.SocketTimeoutException
import java.time.Duration
import java.time.Instant
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.pow


interface ModbusFunction {
    val functionName: String
}

val executionId = AtomicInteger(0)

abstract class ModbusFunctionBase<in TArgs : FunctionArgs, TResult : Any>(
    private val crcService: MessageCRCService,
    private val responseMessageSize: Int,
    private val logger: KLogger,
    private val scheduler: Scheduler) : ModbusFunction{

    @Autowired
    lateinit var payloadLogger: CommunicationLogger

    fun execute(args: TArgs): Mono<TResult> {
        val id = executionId.incrementAndGet()
        val requestContext = args.requestDescription.takeIf { it.isNotBlank() }?.let { " [$it]" } ?: ""
        logger.debug { "[$id] preparing message for ${args.deviceId} to query ${args.registerId}$requestContext ..." }
        val request = args.toMessage { crcService.calculateCRC(it) }
        logger.debug { "[$id] message for ${args.deviceId} to query ${args.registerId}$requestContext - calculated ${request.size} bytes" }
        logger.trace { "[$id] ${args.deviceId}.${args.registerId} request frame [${request.size} bytes]: ${request.toHexString()}" }
        val response = ByteArray(responseMessageSize)
        val start = Instant.now().toEpochMilli()
        val readValue = AtomicReference<Any>()

        return Mono.defer {
            args.driver
                .communicateAsync(request)
                .take(response.size.toLong())
                .index()
                .collect({ response }, { buffer, valueAndIndex -> buffer[valueAndIndex.t1.toInt()] = valueAndIndex.t2 })
                .doOnNext {payloadLogger.logCommunication(request, it) }
        }
            .flatMap { extractOrThrow(id, args, it, readValue) }
            .retryWhen(createRetryStrategy(id))
            .timeout(RESPONSE_TIMEOUT, scheduler)
            .doFinally {signalType ->
                var responsePayload: String = ""
                val shouldLog  = when (signalType) {
                    SignalType.ON_ERROR -> true
                    SignalType.ON_COMPLETE, SignalType.CANCEL -> {
                        responsePayload = " (${readValue.get()})"
                        true
                    }
                    else -> false
                }
                if (shouldLog) {
                    val stop = Instant.now().toEpochMilli()
                    logger.info { "[$id] ${args.deviceId}.${args.registerId} function $functionName$requestContext - completed with '$signalType$responsePayload' after ${stop - start} ms" }
                }
            }
    }

    private fun extractOrThrow(id: Int, args: TArgs, response: ByteArray, readValue: AtomicReference<Any>): Mono<TResult> {
        logger.trace { "[$id] ${args.deviceId}.${args.registerId} response frame [${response.size} bytes]: ${response.toHexString()}" }
        // TCP transports (CrcFreeTransport) carry no CRC, so the check is skipped
        // there; every serial frame is still CRC-validated.
        if (!args.requiresCrcValidation || crcService.checkCrc(response)) {

            if (!args.responseDeviceMatchesRequest(response)) {
                logger.warn { "[$id] deviceId ${args.deviceId} in response does not match requested deviceId ${response[0]} [${response.toHexString()}]" }
                return Mono.error(DeviceIdCheckError(args.deviceId, response[0]))
            }

            val result = extractValue(response)
            logger.debug { "[$id] got valid response from ${args.deviceId} query ${args.registerId} -> [${response.size} bytes]: $result, [${response.toHexString()}]" }
            readValue.set(result)
            return Mono.just(result)
        }

        logger.debug { "[$id] failed to validate CRC from ${args.deviceId} response query ${args.registerId} - [${response.toHexString()}]" }
        return Mono.error(CrcCheckError())
    }

    protected abstract fun extractValue(response: ByteArray): TResult

    private fun createRetryStrategy(id: Int): Retry {
        return Retry.from { companion: Flux<RetrySignal> ->
            companion.flatMap { retrySignal ->
                val retries = retrySignal.totalRetries()
                val failure = retrySignal.failure()

                if (retries < MAX_RETRIES && (failure is CheckError || failure is SerialPortTimeoutException || failure is SocketTimeoutException)) {
                    val delay = retryDelayMillis(retries)
                    logger.debug { "[$id] transient '${failure.message}' - retrying (attempt ${retries + 2} of ${MAX_RETRIES + 1}) in ${delay} ms" }
                    Mono.delay(Duration.ofMillis(delay)).thenReturn(retrySignal)
                } else {
                    logger.warn { "[$id] retry quota exceeded after ${retries + 1} attempt(s) - aborting call" }
                    Mono.error(Exceptions.retryExhausted("retries exhausted", failure))
                }
            }
        }
    }

    /**
     * Exponential back-off between retries. A single dropped RS-485 frame usually clears within a
     * couple of hundred milliseconds, so spreading the attempts apart gives the bus time to settle
     * instead of hammering it back-to-back.
     */
    private fun retryDelayMillis(retry: Long): Long {
        val delay = INITIAL_RETRY_DELAY_MS * RETRY_DELAY_MULTIPLIER.pow(retry.toInt())
        return delay.toLong().coerceAtMost(MAX_RETRY_DELAY_MS)
    }

    companion object {
        /** Retries after the first transmission (so at most [MAX_RETRIES] + 1 frames are sent). */
        const val MAX_RETRIES = 3

        /** Delay before the first retry. */
        const val INITIAL_RETRY_DELAY_MS = 300L

        /** Every retry waits this many times longer than the previous one. */
        const val RETRY_DELAY_MULTIPLIER = 2.0

        /** Upper bound for the back-off delay. */
        const val MAX_RETRY_DELAY_MS = 1_500L

        /**
         * Overall budget for all attempts. It must stay comfortably above the sum of the
         * per-attempt read time (the driver's MAX_RETRIES_ON_TIMEOUT * READ_WAIT_TIMEOUT) plus the
         * back-off delays, otherwise the outer timeout fires before the last retry completes and
         * the (otherwise recoverable) reading is lost.
         */
        val RESPONSE_TIMEOUT: Duration = Duration.ofSeconds(10)
    }
}

