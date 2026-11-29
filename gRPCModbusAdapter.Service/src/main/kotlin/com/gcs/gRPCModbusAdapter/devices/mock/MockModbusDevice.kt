package com.gcs.gRPCModbusAdapter.devices.mock

import com.gcs.gRPCModbusAdapter.devices.DeviceCommand
import com.gcs.gRPCModbusAdapter.devices.DeviceFunction
import com.gcs.gRPCModbusAdapter.devices.DeviceResponse
import com.gcs.gRPCModbusAdapter.devices.ModbusDevice
import mu.KotlinLogging
import reactor.core.publisher.Mono
import kotlin.reflect.full.createInstance

class MockModbusDevice(
    val deviceId: Byte,
    override val name: String,
    logicHandlers: Set<Class<*>>
    ) : ModbusDevice {

    private val logger = KotlinLogging.logger {}
    private val queryHandlers: Map<DeviceFunction, MockQueryLogicHandler>
    private var commandsProcessedCounter: Int = 0

    init {

        var queryHandlers = mutableMapOf<DeviceFunction, MockQueryLogicHandler>()
        logicHandlers.forEach { handlerClass ->

            val handler = handlerClass.kotlin.createInstance()
            if (handler is MockQueryLogicHandler) {
                queryHandlers[handler.function] = handler
                logger.info { "added MOCK query handler for function ${handler.function} to device $name" }
            }
        }

        this.queryHandlers = queryHandlers
    }
    override val commandsProcessed: Int
        get() = ++commandsProcessedCounter

    override fun queryDevice(function: DeviceFunction): Mono<DeviceResponse> {
        queryHandlers[function]?.let { handler ->
            return Mono.just(handler.queryDevice(name)).doOnNext {
                logger.info { "queried MOCK $name for function $function and got response $it" }
            }
        } ?: run {
            logger.warn { "Device $name doesn't support function $function" }
            return Mono.error(IllegalArgumentException("Function $function is not supported by $name"))
        }
    }

    override fun commandDevice(function: DeviceCommand, commandData: Any): Mono<Boolean> {
        TODO("Not yet implemented")
    }

    override fun supportsFunction(functionName: String): Boolean {
        return queryHandlers.containsKey(DeviceFunction.valueOf(functionName))
    }

    override fun supportsCommand(functionName: String): Boolean {
        TODO("Not yet implemented")
    }
}