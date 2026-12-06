package com.gcs.gRPCModbusAdapter.functions

import com.gcs.gRPCModbusAdapter.functions.args.WriteTriggerRulesArgs
import com.gcs.gRPCModbusAdapter.functions.utils.MessageCRCServiceImpl
import mu.KotlinLogging
import org.springframework.stereotype.Service
import reactor.core.scheduler.Scheduler

/**
 * `CMD_TRIGGER_RULE` (3): start the rules in the mask now (enabling them if needed).
 */
@Service
class TriggerWaterTankRulesFunction(crcService: MessageCRCServiceImpl, scheduler: Scheduler)
    : ModbusFunctionBase<WriteTriggerRulesArgs, Boolean>(crcService, 8, KotlinLogging.logger { }, scheduler) {
    override fun extractValue(response: ByteArray): Boolean {
        return response[1] == 0x10.toByte()
    }

    override val functionName: String
        get() = FunctionName

    companion object {
        const val FunctionName = "TriggerWaterTankRules"
    }
}
