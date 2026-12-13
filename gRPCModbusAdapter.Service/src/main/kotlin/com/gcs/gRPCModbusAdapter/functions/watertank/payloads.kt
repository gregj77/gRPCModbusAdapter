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

/** Decodes a packed temperature register: `status * 10000 + temp * 10` (see §1.1). */
fun unpackTankReading(registerValue: Int): TankReading {
    val statusCode = registerValue / 10000
    val rawTemp = (registerValue % 10000) and 0x03FF
    val status = when (statusCode) {
        1 -> TempStatus.LOW
        2 -> TempStatus.MEDIUM
        3 -> TempStatus.HIGH
        5 -> TempStatus.ERROR
        else -> TempStatus.UNKNOWN
    }
    return TankReading(temperature = rawTemp / 10.0, status = status)
}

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
 * Heat pump state: input register 2 is the physical relay (`0`/`1`) and register 5 the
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
    BOILER_CONTROL(0x40),

    /**
     * Manual debug override (DebugRule, bit 7). Not an automation rule: writing a rule
     * mask that contains only this bit takes exclusive control of the hardware (every
     * other rule is disabled) and drives the pot (register 256) and relay (register 257)
     * directly. Set its values with WRITE_WATER_TANK_CFG (`debugPotStep`, `debugRelayState`).
     */
    DEBUG_OVERRIDE(0x80);

    companion object {
        /**
         * Decodes the two adjacent rule masks (input registers 6 = running, 7 = enabled)
         * into one entry per rule that carries both facts.
         */
        fun fromMasks(runningMask: Int, enabledMask: Int): List<RuleStatus> {
            return RuleType.values().map { rule ->
                RuleStatus(
                    id = rule.bit,
                    name = rule.toString(),
                    isActive = (runningMask and rule.bit) != 0,
                    isEnabled = (enabledMask and rule.bit) != 0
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

/** Per-rule lifecycle state, reported in input register `8 + rule bit`. */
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

/**
 * Core status decoded from input registers 0..5: the two probe readings, the heat-pump
 * relay + request count, the gas-boiler state and the boiler heating progress.
 */
@Serializable
data class WaterTankCoreStatus(
    val top: TankReading,
    val bottom: TankReading,
    val heatPump: HeatPumpStatus,
    val boiler: BoilerStatus,
    /** Heating progress 0..100, or -1 when the last cycle ended in a safety stop (`0xFFFF`). */
    val heatingProgress: Int
)

/**
 * Rule detail decoded from input registers 6..23: the running/enabled masks and the
 * per-rule lifecycle state.
 */
@Serializable
data class WaterTankRuleState(
    val runningRulesMask: Int,
    val enabledRulesMask: Int,
    val ruleStates: List<RuleState>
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
