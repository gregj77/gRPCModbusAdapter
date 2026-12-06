package com.gcs.gRPCModbusAdapter.functions

import com.gcs.gRPCModbusAdapter.functions.args.ReadHoldingRegisterFunctionArgs
import com.gcs.gRPCModbusAdapter.functions.utils.MessageCRCService
import com.gcs.gRPCModbusAdapter.functions.utils.toUInt16
import com.gcs.gRPCModbusAdapter.functions.watertank.BoilerControlConfig
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import mu.KotlinLogging
import org.springframework.stereotype.Service
import reactor.core.scheduler.Scheduler

@Service
class ReadBoilerControlConfigFunction(crcService: MessageCRCService, scheduler: Scheduler) :
    ModbusFunctionBase<ReadHoldingRegisterFunctionArgs, String>(crcService, 11, KotlinLogging.logger { }, scheduler) {

    override val functionName: String
        get() = FunctionName

    override fun extractValue(response: ByteArray): String {
        val config = BoilerControlConfig(
            sensorTimeoutMin = response.toUInt16(3),
            efficiencyTimeoutMin = response.toUInt16(5),
            heatOffset = response.toUInt16(7)
        )
        return Json.encodeToString(config)
    }

    companion object {
        const val FunctionName = "ReadBoilerControlConfig"
    }
}
