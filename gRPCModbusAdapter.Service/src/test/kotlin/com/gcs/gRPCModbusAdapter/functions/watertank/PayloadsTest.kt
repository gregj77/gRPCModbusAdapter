package com.gcs.gRPCModbusAdapter.functions.watertank

import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

internal class PayloadsTest {

    @Test
    fun `RuleStatus with active only serialises an explicit null enabled`() {
        val json = Json.encodeToString(RuleStatus(1, "MIN_TEMPERATURE", isActive = true, isEnabled = null))

        assertThat(json).isEqualTo("""{"id":1,"name":"MIN_TEMPERATURE","isActive":true,"isEnabled":null}""")
    }

    @Test
    fun `RuleStatus with enabled only serialises an explicit null active`() {
        val json = Json.encodeToString(RuleStatus(8, "LEGIONELLA", isActive = null, isEnabled = false))

        assertThat(json).isEqualTo("""{"id":8,"name":"LEGIONELLA","isActive":null,"isEnabled":false}""")
    }

    @Test
    fun `fromActiveMask populates only the isActive field`() {
        val rules = RuleType.fromActiveMask(0x0003)

        assertThat(rules).hasSize(7)
        assertThat(rules.first { it.name == "MIN_TEMPERATURE" }).isEqualTo(RuleStatus(1, "MIN_TEMPERATURE", true, null))
        assertThat(rules.first { it.name == "LEGIONELLA" }).isEqualTo(RuleStatus(8, "LEGIONELLA", false, null))
    }

    @Test
    fun `fromEnabledMask populates only the isEnabled field`() {
        val rules = RuleType.fromEnabledMask(0x0008)

        assertThat(rules.first { it.name == "LEGIONELLA" }).isEqualTo(RuleStatus(8, "LEGIONELLA", null, true))
        assertThat(rules.first { it.name == "MIN_TEMPERATURE" }).isEqualTo(RuleStatus(1, "MIN_TEMPERATURE", null, false))
    }

    @Test
    fun `WaterTankStatus does not serialise a rules field`() {
        val status = WaterTankStatus(
            top = TankReading(45.6, TempStatus.HIGH),
            bottom = TankReading(22.5, TempStatus.LOW),
            boiler = BoilerOutput(55.0),
            heatPump = HeatPumpStatus(true)
        )

        val json = Json.encodeToString(status)

        assertThat(json).doesNotContain("rules")
        assertThat(json).contains("\"status\":\"HIGH\"")
        assertThat(json).contains("\"relayOn\":true")
    }

    @Test
    fun `toClearConfigPayload encodes clear config command and full mask`() {
        val payload = 0xFFFF.toClearConfigPayload()

        assertThat(payload).containsExactly(
            0x00.toByte(), 0x02.toByte(), 0x00.toByte(), 0x00.toByte(), 0xFF.toByte(), 0xFF.toByte())
    }

    @Test
    fun `toClearConfigPayload encodes a selective mask`() {
        val payload = 0x0003.toClearConfigPayload()

        assertThat(payload).containsExactly(
            0x00.toByte(), 0x02.toByte(), 0x00.toByte(), 0x00.toByte(), 0x00.toByte(), 0x03.toByte())
    }

    @Test
    fun `toWaterTankPayload encodes the set rules command`() {
        val payload = listOf(RuleType.MIN_TEMPERATURE, RuleType.HIGH_PRODUCTION_YIELD).toWaterTankPayload()

        assertThat(payload).containsExactly(
            0x00.toByte(), 0x01.toByte(), 0x00.toByte(), 0x00.toByte(), 0x00.toByte(), 0x03.toByte())
    }

    @Test
    fun `toMask combines the rule bits`() {
        val mask = listOf(RuleType.MIN_TEMPERATURE, RuleType.LEGIONELLA, RuleType.BOILER_CONTROL).toMask()

        assertThat(mask).isEqualTo(0x8009)
    }

    @Test
    fun `config payloads round trip through json`() {
        val minTemp = MinTempConfig(35, 45)
        assertThat(Json.decodeFromString<MinTempConfig>(Json.encodeToString(minTemp))).isEqualTo(minTemp)

        val highProd = HighProdConfig(58, 30, 5, 3, -700, 1000)
        assertThat(Json.decodeFromString<HighProdConfig>(Json.encodeToString(highProd))).isEqualTo(highProd)

        val lowBoost = LowTempBoostConfig(30, 36)
        assertThat(Json.decodeFromString<LowTempBoostConfig>(Json.encodeToString(lowBoost))).isEqualTo(lowBoost)

        val display = DisplayConfig(DisplayThresholds(35, 55), DisplayThresholds(25, 35))
        assertThat(Json.decodeFromString<DisplayConfig>(Json.encodeToString(display))).isEqualTo(display)

        val boiler = BoilerControlConfig(15, 30)
        assertThat(Json.decodeFromString<BoilerControlConfig>(Json.encodeToString(boiler))).isEqualTo(boiler)
    }

    @Test
    fun `toEnergyBalancePayload encodes command 102 and positive watts`() {
        val payload = 1500.toEnergyBalancePayload()

        assertThat(payload).containsExactly(
            0x00.toByte(), 0x66.toByte(), 0x00.toByte(), 0x00.toByte(), 0x05.toByte(), 0xDC.toByte())
    }

    @Test
    fun `toEnergyBalancePayload encodes negative watts as twos complement`() {
        val payload = (-1500).toEnergyBalancePayload()

        assertThat(payload).containsExactly(
            0x00.toByte(), 0x66.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0xFA.toByte(), 0x24.toByte())
    }

    @Test
    fun `toBoilerCommandPayload encodes every boiler setpoint`() {
        assertThat(BoilerSetpoint.REQUEST_25_CELSIUS.toBoilerCommandPayload(100)).containsExactly(
            0x00.toByte(), 0x19.toByte(), 0x00.toByte(), 0x00.toByte(), 0x00.toByte(), 0x64.toByte())
        assertThat(BoilerSetpoint.REQUEST_35_CELSIUS.toBoilerCommandPayload(100)).containsExactly(
            0x00.toByte(), 0x23.toByte(), 0x00.toByte(), 0x00.toByte(), 0x00.toByte(), 0x64.toByte())
        assertThat(BoilerSetpoint.REQUEST_45_CELSIUS.toBoilerCommandPayload(100)).containsExactly(
            0x00.toByte(), 0x2D.toByte(), 0x00.toByte(), 0x00.toByte(), 0x00.toByte(), 0x64.toByte())
        assertThat(BoilerSetpoint.REQUEST_55_CELSIUS.toBoilerCommandPayload(100)).containsExactly(
            0x00.toByte(), 0x37.toByte(), 0x00.toByte(), 0x00.toByte(), 0x00.toByte(), 0x64.toByte())
        assertThat(BoilerSetpoint.REQUEST_65_CELSIUS.toBoilerCommandPayload(100)).containsExactly(
            0x00.toByte(), 0x41.toByte(), 0x00.toByte(), 0x00.toByte(), 0x00.toByte(), 0x64.toByte())
        assertThat(BoilerSetpoint.REQUEST_75_CELSIUS.toBoilerCommandPayload(100)).containsExactly(
            0x00.toByte(), 0x4B.toByte(), 0x00.toByte(), 0x00.toByte(), 0x00.toByte(), 0x64.toByte())
    }

    @Test
    fun `toBoilerCommandPayload encodes switch off as the off sentinel`() {
        val payload = BoilerSetpoint.SWITCH_OFF.toBoilerCommandPayload(100)

        assertThat(payload).containsExactly(
            0x00.toByte(), 0x5A.toByte(), 0x00.toByte(), 0x00.toByte(), 0x00.toByte(), 0x64.toByte())
    }

    @Test
    fun `toBoilerCommandPayload uses the external requester id by default`() {
        val payload = BoilerSetpoint.REQUEST_55_CELSIUS.toBoilerCommandPayload()

        assertThat(payload.copyOfRange(2, 6)).containsExactly(
            0x00.toByte(), 0x00.toByte(), 0x00.toByte(), 0x64.toByte())
    }

    @Test
    fun `toBoilerCommandPayload encodes a custom requester id`() {
        val payload = BoilerSetpoint.REQUEST_55_CELSIUS.toBoilerCommandPayload(200)

        assertThat(payload.copyOfRange(2, 6)).containsExactly(
            0x00.toByte(), 0x00.toByte(), 0x00.toByte(), 0xC8.toByte())
    }

    @Test
    fun `toHeatPumpCommandPayload encodes the relay on command`() {
        val payload = true.toHeatPumpCommandPayload(100)

        assertThat(payload).containsExactly(
            0x00.toByte(), 0x0A.toByte(), 0x00.toByte(), 0x00.toByte(), 0x00.toByte(), 0x64.toByte())
    }

    @Test
    fun `toHeatPumpCommandPayload encodes the relay off command`() {
        val payload = false.toHeatPumpCommandPayload(100)

        assertThat(payload).containsExactly(
            0x00.toByte(), 0x0B.toByte(), 0x00.toByte(), 0x00.toByte(), 0x00.toByte(), 0x64.toByte())
    }

    @Test
    fun `toHeatPumpCommandPayload uses the external requester id by default`() {
        val payload = true.toHeatPumpCommandPayload()

        assertThat(payload.copyOfRange(2, 6)).containsExactly(
            0x00.toByte(), 0x00.toByte(), 0x00.toByte(), 0x64.toByte())
    }
}
