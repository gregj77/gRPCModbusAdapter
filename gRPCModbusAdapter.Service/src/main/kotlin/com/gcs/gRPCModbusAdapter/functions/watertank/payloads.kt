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

@Serializable
data class BoilerOutput(
    val outputTemperature: Double
)

@Serializable
data class HeatPumpStatus(
    val relayOn: Boolean
)

@Serializable
enum class RuleType(val bit: Int) {
    MIN_TEMPERATURE(1),
    HIGH_PRODUCTION_YIELD(2),
    HOT_WATER_BOOST(4),
    LEGIONELLA(8),
    LOW_TEMPERATURE_BOOST(16),
    HEAT_PUMP_CONTROL(0x4000),
    BOILER_CONTROL(0x8000);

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

@Serializable
data class WaterTankStatus(
    val top: TankReading,
    val bottom: TankReading,
    val boiler: BoilerOutput,
    val heatPump: HeatPumpStatus
)

fun Iterable<RuleType>.toMask(): Int {
    return this.fold(0) { acc, rule -> acc or rule.bit }
}

fun Iterable<RuleType>.toWaterTankPayload(): ByteArray {
    val ruleMask = this.toMask()
    return byteArrayOf(
        0x00, 0x01,                   // Rejestr 1000: Wartość 1
        0x00, 0x00,                   // Rejestr 1001: Wartość 0
        (ruleMask shr 8).toByte(),    // Rejestr 1002: Maska (High Byte)
        (ruleMask and 0xFF).toByte()  // Rejestr 1002: Maska (Low Byte)
    )
}

fun Int.toClearConfigPayload(): ByteArray {
    return byteArrayOf(
        0x00, 0x02,                   // Rejestr 1000: Wartość 2 (CMD_CLEAR_CONFIG)
        0x00, 0x00,                   // Rejestr 1001: Wartość 0
        (this shr 8).toByte(),        // Rejestr 1002: Maska (High Byte)
        (this and 0xFF).toByte()      // Rejestr 1002: Maska (Low Byte)
    )
}

fun Int.toEnergyBalancePayload(): ByteArray {
    return byteArrayOf(
        0x00, 0x66, // Rejestr 1000: wartosc 102
        (this shr 24).toByte(),
        (this shr 16).toByte(),
        (this shr 8).toByte(),
        (this and 0xFF).toByte()
    )
}

/**
 * Requester id used by external Modbus/gRPC masters. It must not collide with the
 * built-in rule ids (1, 2, 4, 8, 16, 1<<14, 1<<15), so an id well above that range
 * is used. Every request built here is keyed by this id.
 */
const val EXTERNAL_REQUESTER_ID = 100

private const val CMD_RELAY_CTRL_ON = 10
private const val CMD_RELAY_CTRL_OFF = 11

/**
 * Boiler output temperature setpoints accepted by the controller. The temperature is
 * encoded in the command id itself (see the controller README, "Recipe 2"). [SWITCH_OFF]
 * uses the off sentinel (90) which cancels the request keyed by the requester id.
 */
enum class BoilerSetpoint(val commandId: Int) {
    REQUEST_25_CELSIUS(25),
    REQUEST_35_CELSIUS(35),
    REQUEST_45_CELSIUS(45),
    REQUEST_55_CELSIUS(55),
    REQUEST_65_CELSIUS(65),
    REQUEST_75_CELSIUS(75),
    SWITCH_OFF(90)
}

/**
 * Builds the 3-register command block (registers 1000-1002) that requests a boiler
 * temperature: register 1000 = command id, registers 1001-1002 = 32-bit requester id.
 */
fun BoilerSetpoint.toBoilerCommandPayload(requesterId: Int = EXTERNAL_REQUESTER_ID): ByteArray {
    return commandBlock(commandId, requesterId)
}

/**
 * Builds the 3-register command block (registers 1000-1002) that directly controls the
 * heat-pump relay: true requests the relay on (command 10), false requests it off
 * (command 11); registers 1001-1002 carry the 32-bit requester id.
 */
fun Boolean.toHeatPumpCommandPayload(requesterId: Int = EXTERNAL_REQUESTER_ID): ByteArray {
    return commandBlock(if (this) CMD_RELAY_CTRL_ON else CMD_RELAY_CTRL_OFF, requesterId)
}

private fun commandBlock(commandId: Int, requesterId: Int): ByteArray {
    return byteArrayOf(
        (commandId shr 8).toByte(),    // Register 1000: command id (high byte)
        (commandId and 0xFF).toByte(), // Register 1000: command id (low byte)
        (requesterId shr 24).toByte(), // Register 1001: requester id (high word)
        (requesterId shr 16).toByte(),
        (requesterId shr 8).toByte(),  // Register 1002: requester id (low word)
        (requesterId and 0xFF).toByte()
    )
}