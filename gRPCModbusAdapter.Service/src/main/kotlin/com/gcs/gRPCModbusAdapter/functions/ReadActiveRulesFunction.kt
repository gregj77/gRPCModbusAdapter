package com.gcs.gRPCModbusAdapter.functions

import com.gcs.gRPCModbusAdapter.functions.args.ReadInputRegisterFunctionArgs
import com.gcs.gRPCModbusAdapter.functions.args.RegisterId
import com.gcs.gRPCModbusAdapter.functions.utils.MessageCRCService
import com.gcs.gRPCModbusAdapter.functions.utils.toUInt16
import com.gcs.gRPCModbusAdapter.functions.watertank.RuleType
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import mu.KotlinLogging
import org.springframework.stereotype.Service
import reactor.core.scheduler.Scheduler

@Service
class ReadActiveRulesFunction(crcService: MessageCRCService, scheduler: Scheduler) :
    ModbusFunctionBase<ReadInputRegisterFunctionArgs, String>(crcService, 7, KotlinLogging.logger { }, scheduler) {

    override val functionName: String
        get() = FunctionName

    override fun extractValue(response: ByteArray): String {
        val rulesMask = response.toUInt16(3)
        return Json.encodeToString(RuleType.fromActiveMask(rulesMask))
    }

    companion object {
        const val FunctionName = "ReadActiveRules"
    }
}
