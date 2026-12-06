package com.gcs.gRPCModbusAdapter.functions.watertank

import kotlinx.serialization.Serializable


@Serializable
enum class TempStatus {
    LOW, MEDIUM, HIGH, ERROR, UNKNOWN
}

@Serializable
data class TankReading(
    val temperature: Double,
    val status: TempStatus
)

/**
 * Boiler state decoded from input register 3: the high byte carries the aggregated
 * request (the hottest of all active boiler requests, `90` = no request) and the low
 * byte the temperature the emulated NTC sensor currently feeds to the boiler
 * (`90` = idle / off).
 */
@Serializable
data class BoilerStatus(
    val setpoint: Int,
    val givenToBoiler: Int
)

/**
 * Heat pump state: input register 2 is the physical relay (`0`/`1`) and register 6 the
 * number of rules currently requesting the heat pump.
 */
@Serializable
data class HeatPumpStatus(
    val relayOn: Boolean,
    val requestCount: Int
)

@Serializable
enum class RuleType(val bit: Int) {
    MIN_TEMPERATURE(1),
    HIGH_PRODUCTION_YIELD(2),
    HOT_WATER_BOOST(4),
    LEGIONELLA(8),
    LOW_TEMPERATURE_BOOST(16),
    HEAT_PUMP_CONTROL(0x20),
    BOILER_CONTROL(0x40);

    companion object {
        fun fromActiveMask(rulesMask: Int): List<RuleStatus> {
            return RuleType.values().map { rule ->
                RuleStatus(
                    id = rule.bit,
                    name = rule.toString(),
                    isActive = (rulesMask and rule.bit) != 0,
                    isEnabled = null
                )
            }
        }

        fun fromEnabledMask(rulesMask: Int): List<RuleStatus> {
            return RuleType.values().map { rule ->
                RuleStatus(
                    id = rule.bit,
                    name = rule.toString(),
                    isActive = null,
                    isEnabled = (rulesMask and rule.bit) != 0
                )
            }
        }
    }
}

@Serializable
data class RuleStatus(
    val id: Int,
    val name: String,
    val isActive: Boolean?,
    val isEnabled: Boolean?
)

/** Per-rule lifecycle state, reported in input register `10 + rule bit`. */
@Serializable
enum class RuleStateValue {
    DISABLED, IDLE, RUNNING, COMPLETED, TRIPPED, UNKNOWN;

    companion object {
        fun fromCode(code: Int): RuleStateValue = when (code) {
            0 -> DISABLED
            1 -> IDLE
            2 -> RUNNING
            3 -> COMPLETED
            4 -> TRIPPED
            else -> UNKNOWN
        }
    }
}

@Serializable
data class RuleState(
    val id: Int,
    val name: String,
    val state: RuleStateValue
)

@Serializable
data class WaterTankStatus(
    val top: TankReading,
    val bottom: TankReading,
    val boiler: BoilerStatus,
    val heatPump: HeatPumpStatus,
    /** Heating progress 0..100, or -1 when the last cycle ended in a safety stop (`0xFFFF`). */
    val heatingProgress: Int,
    val runningRulesMask: Int,
    val enabledRulesMask: Int,
    /** 32-bit config-override mask (input register 8 low half + register 27 high half). */
    val configOverrideMask: Long,
    /** `true` when the last config write was accepted (input register 9 == 0). */
    val configWriteAccepted: Boolean,
    val ruleStates: List<RuleState>,
    /** Id of the last host command rejected by the device (`0` = none). */
    val rejectedCommandId: Int
)

fun Iterable<RuleType>.toMask(): Int {
    return this.fold(0) { acc, rule -> acc or rule.bit }
}

private const val CMD_SET_RULES_MASK = 1
private const val CMD_TRIGGER_RULE = 3
private const val CMD_CANCEL_RULE = 4

/**
 * Builds the 3-register command block (registers 1000-1002) for a rule-mask command:
 * register 1000 = command id, registers 1001-1002 = 32-bit rule mask (all rules in one
 * message). The command id selects the lifecycle action: 1 = `CMD_SET_RULES_MASK`
 * (policy), 3 = `CMD_TRIGGER_RULE` (start now), 4 = `CMD_CANCEL_RULE` (stop, keep enabled).
 */
private fun ruleMaskCommandPayload(commandId: Int, ruleMask: Int): ByteArray {
    return byteArrayOf(
        (commandId shr 8).toByte(),   // Register 1000: command id (high byte)
        (commandId and 0xFF).toByte(),// Register 1000: command id (low byte)
        0x00, 0x00,                   // Register 1001: mask high word
        (ruleMask shr 8).toByte(),    // Register 1002: mask high byte
        (ruleMask and 0xFF).toByte()  // Register 1002: mask low byte
    )
}

/** `CMD_SET_RULES_MASK` (1): set the whole enabled-rules policy. */
fun Iterable<RuleType>.toWaterTankPayload(): ByteArray =
    ruleMaskCommandPayload(CMD_SET_RULES_MASK, this.toMask())

/** `CMD_TRIGGER_RULE` (3): start the rules in the mask now (enabling them if needed). */
fun Iterable<RuleType>.toTriggerRulesPayload(): ByteArray =
    ruleMaskCommandPayload(CMD_TRIGGER_RULE, this.toMask())

/** `CMD_CANCEL_RULE` (4): stop the rules in the mask but keep them enabled (`Idle`). */
fun Iterable<RuleType>.toCancelRulesPayload(): ByteArray =
    ruleMaskCommandPayload(CMD_CANCEL_RULE, this.toMask())

fun Int.toClearConfigPayload(): ByteArray {
    return byteArrayOf(
        0x00, 0x02,                   // Register 1000: command id 2 (CMD_CLEAR_CONFIG)
        0x00, 0x00,                   // Register 1001: mask high word
        (this shr 8).toByte(),        // Register 1002: mask high byte
        (this and 0xFF).toByte()      // Register 1002: mask low byte
    )
}

fun Int.toEnergyBalancePayload(): ByteArray {
    return byteArrayOf(
        0x00, 0x66,                   // Register 1000: command id 102 (CMD_NOTIFY_ENERGY_BALANCE)
        (this shr 24).toByte(),       // Register 1001: 32-bit signed balance (high word)
        (this shr 16).toByte(),
        (this shr 8).toByte(),        // Register 1002: 32-bit signed balance (low word)
        (this and 0xFF).toByte()
    )
}
