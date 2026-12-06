package com.gcs.gRPCModbusAdapter.functions

import com.gcs.gRPCModbusAdapter.functions.args.ReadInputRegisterFunctionArgs
import com.gcs.gRPCModbusAdapter.functions.utils.MessageCRCService
import com.gcs.gRPCModbusAdapter.functions.utils.toUInt16
import com.gcs.gRPCModbusAdapter.functions.watertank.RuleType
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import mu.KotlinLogging
import org.springframework.stereotype.Service
import reactor.core.scheduler.Scheduler

/**
 * Reads input registers 6..7 (the two adjacent rule masks) in one FC 04 frame: the running
 * mask (register 6) and the enabled mask (register 7). Response size = 3 + 2*2 + 2 = 9 bytes.
 */
@Service
class ReadRuleMasksFunction(crcService: MessageCRCService, scheduler: Scheduler) :
    ModbusFunctionBase<ReadInputRegisterFunctionArgs, String>(crcService, 9, KotlinLogging.logger { }, scheduler) {

    override val functionName: String
        get() = FunctionName

    override fun extractValue(response: ByteArray): String {
        // data starts at index 3; register 6 is at index 3, register 7 at index 5
        val runningMask = response.toUInt16(3)
        val enabledMask = response.toUInt16(5)
        return Json.encodeToString(RuleType.fromMasks(runningMask, enabledMask))
    }

    companion object {
        const val FunctionName = "ReadRuleMasks"
    }
}
