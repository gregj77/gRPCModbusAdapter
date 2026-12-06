package com.gcs.gRPCModbusAdapter.service

import com.gcs.gRPCModbusAdapter.devices.DeviceFunction
import com.gcs.gRPCModbusAdapter.devices.DeviceCommand
import com.gcs.gRPCModbusAdapter.devices.DeviceResponse
import com.gcs.gRPCModbusAdapter.devices.ModbusDevice
import mu.KotlinLogging
import org.springframework.stereotype.Service
import reactor.core.publisher.Flux
import reactor.core.publisher.Mono
import reactor.core.scheduler.Scheduler
import java.time.Duration
import java.util.concurrent.ThreadLocalRandom
import java.util.concurrent.atomic.AtomicLong

@Service
class ModbusServiceAdapter(private val devices: Map<String, ModbusDevice>, private val scheduler: Scheduler) {
    private val logger = KotlinLogging.logger {}
    private val delay = AtomicLong(0)

    fun subscribeForDeviceData(deviceName: String, functionName: String, interval: Int): Flux<DeviceResponse> {

        logger.info { "validating request $deviceName.$functionName ${ if (interval==0) "ONCE" else "every $interval seconds"}..." }
        val device = devices[deviceName] ?: run {
            logger.warn { "trying to query non-existing device $deviceName" }
            throw IllegalArgumentException("device = $deviceName")
        }

        val function = if (device.supportsFunction(functionName)) {
            DeviceFunction.valueOf(functionName)
        } else {
            logger.warn { "device $deviceName doesn't support function $functionName!" }
            throw IllegalArgumentException("functionName = $functionName")
        }

        if (interval < 0) {
            logger.warn { "query interval $deviceName.$functionName must be >= 0" }
            throw IllegalArgumentException("interval = $interval")
        }

        val currentDelay = introduceInitialDelay(interval)
        val query = (if (interval != 0) {
            Flux
                .interval(
                    Duration.ofMillis(currentDelay),
                    Duration.ofSeconds(interval.toLong()),
                    scheduler)
                .flatMap { device.queryDevice(function) }
        } else {
            Flux
                .interval(
                    Duration.ofMillis(currentDelay),
                    scheduler)
                .take(1L)
                .flatMap { device.queryDevice(function) }
        })
            .doOnSubscribe { logger.info { "subscription $deviceName.$functionName activated every $interval s with delay $currentDelay ms" }  }
            .onErrorContinue { err, _ -> logger.warn { "got error $deviceName.$functionName - ${err.message} <${err.javaClass.name}>" } }
            .doOnNext { logger.debug { "next item from $deviceName.$function = $it" } }

        logger.info { "request $deviceName.$functionName validated - will start producing data every $interval seconds" }

        return query
    }

    fun writeDeviceCommand(deviceName: String, commandName: String, commandData: Any): Mono<Boolean> {
        logger.info { "validating request $deviceName.$commandName..." }
        val device = devices[deviceName] ?: run {
            logger.warn { "trying to query non-existing device $deviceName" }
            throw IllegalArgumentException("device = $deviceName")
        }

        val command = if (device.supportsCommand(commandName)) {
            DeviceCommand.valueOf(commandName)
        } else {
            logger.warn { "device $deviceName doesn't support command $commandName!" }
            throw IllegalArgumentException("command = $commandName")
        }


        logger.info { "request $deviceName.$commandName validated, executing..." }

        return device.commandDevice(command, commandData)
            .doOnSubscribe { logger.info { "subscription $deviceName.$commandName activated" }  }
            .onErrorContinue { err, _ -> logger.warn { "got error $deviceName.$commandName - ${err.message} <${err.javaClass.name}>" } }
            .doOnNext { logger.debug { "next item from $deviceName.$commandName = $it" } }
    }

    /**
     * Staggers the first read of every subscription so that many of them do not hit the bus
     * at the same moment.
     *
     * Periodic subscriptions take the next slot of the ramp ([INITIAL_DELAY_STEP_MS] apart),
     * so the n-th one starts n slots after the first. The ramp is bounded: as soon as the
     * next slot would exceed [MAX_INITIAL_DELAY_MS] the counter is reset and the ramp starts
     * over from the first slot, so no subscription ever waits longer than 10 s.
     *
     * One-shot reads (`interval == 0`) are only de-correlated from each other, so they get a
     * small random delay (0..[ONE_SHOT_DELAY_MAX_MS] ms) and never consume a ramp slot.
     */
    internal fun introduceInitialDelay(interval: Int): Long {
        if (interval == 0) {
            return ThreadLocalRandom.current().nextLong(0L, ONE_SHOT_DELAY_MAX_MS + 1L)
        }

        while (true) {
            val current = delay.get()
            val next = current + INITIAL_DELAY_STEP_MS

            if (next > MAX_INITIAL_DELAY_MS) {
                // Cap reached - recycle the ramp: this subscription takes the first slot again
                // (the counter is set to that slot, so the following one gets the second slot).
                if (delay.compareAndSet(current, INITIAL_DELAY_STEP_MS)) return INITIAL_DELAY_STEP_MS
                continue
            }

            if (delay.compareAndSet(current, next)) return next
        }
    }

    companion object {
        /** Slot size of the initial-delay ramp: consecutive subscriptions start one slot apart. */
        const val INITIAL_DELAY_STEP_MS = 61L

        /** Upper bound of the ramp; once the next slot would exceed it, the ramp restarts. */
        const val MAX_INITIAL_DELAY_MS = 10_000L

        /** One-shot reads are spread over this random window instead of the ramp. */
        const val ONE_SHOT_DELAY_MAX_MS = 100L
    }
}