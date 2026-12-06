package com.gcs.gRPCModbusAdapter.functions

import com.gcs.gRPCModbusAdapter.functions.args.WriteCancelRulesArgs
import com.gcs.gRPCModbusAdapter.functions.utils.MessageCRCServiceImpl
import mu.KotlinLogging
import org.springframework.stereotype.Service
import reactor.core.scheduler.Scheduler

/**
 * `CMD_CANCEL_RULE` (4): stop the rules in the mask but keep them enabled (`Idle`).
 */
@Service
class CancelWaterTankRulesFunction(crcService: MessageCRCServiceImpl, scheduler: Scheduler)
    : ModbusFunctionBase<WriteCancelRulesArgs, Boolean>(crcService, 8, KotlinLogging.logger { }, scheduler) {
    override fun extractValue(response: ByteArray): Boolean {
        return response[1] == 0x10.toByte()
    }

    override val functionName: String
        get() = FunctionName

    companion object {
        const val FunctionName = "CancelWaterTankRules"
    }
}
