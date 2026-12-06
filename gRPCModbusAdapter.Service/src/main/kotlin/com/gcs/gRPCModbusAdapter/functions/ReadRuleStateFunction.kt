package com.gcs.gRPCModbusAdapter.functions

import com.gcs.gRPCModbusAdapter.functions.args.ReadInputRegisterFunctionArgs
import com.gcs.gRPCModbusAdapter.functions.utils.MessageCRCService
import com.gcs.gRPCModbusAdapter.functions.utils.toUInt16
import com.gcs.gRPCModbusAdapter.functions.watertank.RuleState
import com.gcs.gRPCModbusAdapter.functions.watertank.RuleStateValue
import com.gcs.gRPCModbusAdapter.functions.watertank.RuleType
import com.gcs.gRPCModbusAdapter.functions.watertank.WaterTankRuleState
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import mu.KotlinLogging
import org.springframework.stereotype.Service
import reactor.core.scheduler.Scheduler

/**
 * Reads input registers 6..23 (the rule API block) in one FC 04 frame: the running and
 * enabled masks and the 16 per-rule lifecycle states. Response size = 3 + 2*18 + 2 = 41 bytes.
 */
@Service
class ReadRuleStateFunction(crcService: MessageCRCService, scheduler: Scheduler) :
    ModbusFunctionBase<ReadInputRegisterFunctionArgs, String>(crcService, 41, KotlinLogging.logger { }, scheduler) {

    override val functionName: String
        get() = FunctionName

    override fun extractValue(response: ByteArray): String {
        // data starts at index 3; the read starts at register 6, so register n is at 3 + 2*(n - 6)
        fun reg(register: Int): Int = response.toUInt16(3 + 2 * (register - 6))

        val result = WaterTankRuleState(
            runningRulesMask = reg(6),
            enabledRulesMask = reg(7),
            ruleStates = RuleType.values().map { rule ->
                RuleState(
                    id = rule.bit,
                    name = rule.toString(),
                    state = RuleStateValue.fromCode(reg(8 + Integer.numberOfTrailingZeros(rule.bit)))
                )
            }
        )
        return Json.encodeToString(result)
    }

    companion object {
        const val FunctionName = "ReadRuleState"
    }
}
