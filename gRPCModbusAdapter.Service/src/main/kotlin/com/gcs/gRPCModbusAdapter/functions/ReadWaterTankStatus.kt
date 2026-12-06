package com.gcs.gRPCModbusAdapter.functions

import com.gcs.gRPCModbusAdapter.functions.args.ReadWaterTankFunctionArgs
import com.gcs.gRPCModbusAdapter.functions.utils.MessageCRCService
import com.gcs.gRPCModbusAdapter.functions.utils.toUInt16
import com.gcs.gRPCModbusAdapter.functions.watertank.BoilerStatus
import com.gcs.gRPCModbusAdapter.functions.watertank.HeatPumpStatus
import com.gcs.gRPCModbusAdapter.functions.watertank.RuleState
import com.gcs.gRPCModbusAdapter.functions.watertank.RuleStateValue
import com.gcs.gRPCModbusAdapter.functions.watertank.RuleType
import com.gcs.gRPCModbusAdapter.functions.watertank.TankReading
import com.gcs.gRPCModbusAdapter.functions.watertank.TempStatus
import com.gcs.gRPCModbusAdapter.functions.watertank.WaterTankStatus
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import mu.KotlinLogging
import org.springframework.stereotype.Service
import reactor.core.scheduler.Scheduler

/**
 * Reads the whole water-tank input bank (registers 0..27) in a single FC 04 frame and
 * decodes it into a coherent snapshot (see communication_interface.md §1). Response
 * size = 3 (addr/FC/byte count) + 2*28 (data) + 2 (CRC) = 61 bytes.
 */
@Service
class ReadWaterTankStatus(crcService: MessageCRCService, scheduler: Scheduler) :
    ModbusFunctionBase<ReadWaterTankFunctionArgs, String>(crcService, 61, KotlinLogging.logger { }, scheduler) {

    override val functionName: String
        get() = FunctionName

    override fun extractValue(response: ByteArray): String {
        // data starts at index 3; input register n lives at 3 + 2*n
        fun reg(register: Int): Int = response.toUInt16(3 + 2 * register)

        val boilerRegister = reg(3)
        val rawProgress = reg(5)
        val configOverrideMask = (reg(8).toLong() and 0xFFFFL) or ((reg(27).toLong() and 0xFFFFL) shl 16)

        val result = WaterTankStatus(
            top = unpackModbusRegister(reg(0)),
            bottom = unpackModbusRegister(reg(1)),
            boiler = BoilerStatus(
                setpoint = boilerRegister shr 8,
                givenToBoiler = boilerRegister and 0xFF
            ),
            heatPump = HeatPumpStatus(
                relayOn = reg(2) == 1,
                requestCount = reg(6)
            ),
            heatingProgress = if (rawProgress == 0xFFFF) -1 else rawProgress,
            runningRulesMask = reg(4),
            enabledRulesMask = reg(7),
            configOverrideMask = configOverrideMask,
            configWriteAccepted = reg(9) == 0,
            ruleStates = RuleType.values().map { rule ->
                RuleState(
                    id = rule.bit,
                    name = rule.toString(),
                    state = RuleStateValue.fromCode(reg(10 + Integer.numberOfTrailingZeros(rule.bit)))
                )
            },
            rejectedCommandId = reg(26)
        )

        return Json.encodeToString(result)
    }

    fun unpackModbusRegister(registerValue: Int): TankReading {
        // 1. Extract the Status (the 10,000s digit)
        val statusCode = registerValue / 10000

        // 2. Extract the Temperature part (the remainder, 10 bits)
        val rawTemp = (registerValue % 10000) and 0x03FF

        val status = when (statusCode) {
            1 -> TempStatus.LOW
            2 -> TempStatus.MEDIUM
            3 -> TempStatus.HIGH
            5 -> TempStatus.ERROR
            else -> TempStatus.UNKNOWN
        }

        return TankReading(
            temperature = rawTemp / 10.0,
            status = status
        )
    }

    companion object {
        const val FunctionName = "ReadWaterTankStatus"
    }
}
