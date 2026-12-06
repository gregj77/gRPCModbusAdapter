package com.gcs.gRPCModbusAdapter.functions

import com.gcs.gRPCModbusAdapter.functions.args.ReadHoldingRegisterFunctionArgs
import com.gcs.gRPCModbusAdapter.functions.utils.MessageCRCService
import com.gcs.gRPCModbusAdapter.functions.utils.toShort
import com.gcs.gRPCModbusAdapter.functions.utils.toUInt16
import com.gcs.gRPCModbusAdapter.functions.watertank.HighProdConfig
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import mu.KotlinLogging
import org.springframework.stereotype.Service
import reactor.core.scheduler.Scheduler

@Service
class ReadHighProdConfigFunction(crcService: MessageCRCService, scheduler: Scheduler) :
    ModbusFunctionBase<ReadHoldingRegisterFunctionArgs, String>(crcService, 17, KotlinLogging.logger { }, scheduler) {

    override val functionName: String
        get() = FunctionName

    override fun extractValue(response: ByteArray): String {
        val config = HighProdConfig(
            maxTankTemp = response.toUInt16(3),
            minRunTime = response.toUInt16(5),
            confirmationTime = response.toUInt16(7),
            watchdogTimeout = response.toUInt16(9),
            pvThreshold = response.toShort(11).toInt(),
            importLimit = response.toShort(13).toInt()
        )
        return Json.encodeToString(config)
    }

    companion object {
        const val FunctionName = "ReadHighProdConfig"
    }
}
