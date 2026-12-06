package com.gcs.gRPCModbusAdapter.functions

import com.gcs.gRPCModbusAdapter.functions.args.ReadHoldingRegisterFunctionArgs
import com.gcs.gRPCModbusAdapter.functions.utils.MessageCRCService
import com.gcs.gRPCModbusAdapter.functions.utils.toShort
import com.gcs.gRPCModbusAdapter.functions.utils.toUInt16
import com.gcs.gRPCModbusAdapter.functions.watertank.SystemConfig
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import mu.KotlinLogging
import org.springframework.stereotype.Service
import reactor.core.scheduler.Scheduler

@Service
class ReadSystemConfigFunction(crcService: MessageCRCService, scheduler: Scheduler) :
    ModbusFunctionBase<ReadHoldingRegisterFunctionArgs, String>(crcService, 11, KotlinLogging.logger { }, scheduler) {

    override val functionName: String
        get() = FunctionName

    override fun extractValue(response: ByteArray): String {
        val config = SystemConfig(
            topSensorOffset = response.toShort(3).toInt(),
            bottomSensorOffset = response.toShort(5).toInt(),
            logLevel = response.toUInt16(7)
        )
        return Json.encodeToString(config)
    }

    companion object {
        const val FunctionName = "ReadSystemConfig"
    }
}
