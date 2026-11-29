package com.gcs.gRPCModbusAdapter.functions

import com.gcs.gRPCModbusAdapter.functions.args.ReadHoldingRegisterFunctionArgs
import com.gcs.gRPCModbusAdapter.functions.utils.MessageCRCService
import com.gcs.gRPCModbusAdapter.functions.utils.toUInt16
import com.gcs.gRPCModbusAdapter.functions.watertank.DisplayConfig
import com.gcs.gRPCModbusAdapter.functions.watertank.DisplayThresholds
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import mu.KotlinLogging
import org.springframework.stereotype.Service
import reactor.core.scheduler.Scheduler

@Service
class ReadDisplayConfigFunction(crcService: MessageCRCService, scheduler: Scheduler) :
    ModbusFunctionBase<ReadHoldingRegisterFunctionArgs, String>(crcService, 13, KotlinLogging.logger { }, scheduler) {

    override val functionName: String
        get() = FunctionName

    override fun extractValue(response: ByteArray): String {
        val config = DisplayConfig(
            top = DisplayThresholds(
                coldMedium = response.toUInt16(3),
                mediumHigh = response.toUInt16(5)
            ),
            bottom = DisplayThresholds(
                coldMedium = response.toUInt16(7),
                mediumHigh = response.toUInt16(9)
            )
        )
        return Json.encodeToString(config)
    }

    companion object {
        const val FunctionName = "ReadDisplayConfig"
    }
}
