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
    fun `fromMasks populates both the running and enabled fields`() {
        val rules = RuleType.fromMasks(runningMask = 0x0063, enabledMask = 0x0073)

        assertThat(rules).hasSize(8)
        assertThat(rules.first { it.name == "MIN_TEMPERATURE" }).isEqualTo(RuleStatus(1, "MIN_TEMPERATURE", true, true))
        assertThat(rules.first { it.name == "LOW_TEMPERATURE_BOOST" }).isEqualTo(RuleStatus(16, "LOW_TEMPERATURE_BOOST", false, true))
        assertThat(rules.first { it.name == "LEGIONELLA" }).isEqualTo(RuleStatus(8, "LEGIONELLA", false, false))
        assertThat(rules.first { it.name == "HEAT_PUMP_CONTROL" }).isEqualTo(RuleStatus(0x20, "HEAT_PUMP_CONTROL", true, true))
        assertThat(rules.first { it.name == "BOILER_CONTROL" }).isEqualTo(RuleStatus(0x40, "BOILER_CONTROL", true, true))
        assertThat(rules.first { it.name == "DEBUG_OVERRIDE" }).isEqualTo(RuleStatus(0x80, "DEBUG_OVERRIDE", false, false))
    }

    @Test
    fun `rule bits match the controller layout`() {
        assertThat(RuleType.MIN_TEMPERATURE.bit).isEqualTo(1)
        assertThat(RuleType.HIGH_PRODUCTION_YIELD.bit).isEqualTo(2)
        assertThat(RuleType.HOT_WATER_BOOST.bit).isEqualTo(4)
        assertThat(RuleType.LEGIONELLA.bit).isEqualTo(8)
        assertThat(RuleType.LOW_TEMPERATURE_BOOST.bit).isEqualTo(16)
        assertThat(RuleType.HEAT_PUMP_CONTROL.bit).isEqualTo(0x20)
        assertThat(RuleType.BOILER_CONTROL.bit).isEqualTo(0x40)
        assertThat(RuleType.DEBUG_OVERRIDE.bit).isEqualTo(0x80)
    }

    @Test
    fun `RuleStateValue maps register codes`() {
        assertThat(RuleStateValue.fromCode(0)).isEqualTo(RuleStateValue.DISABLED)
        assertThat(RuleStateValue.fromCode(1)).isEqualTo(RuleStateValue.IDLE)
        assertThat(RuleStateValue.fromCode(2)).isEqualTo(RuleStateValue.RUNNING)
        assertThat(RuleStateValue.fromCode(3)).isEqualTo(RuleStateValue.COMPLETED)
        assertThat(RuleStateValue.fromCode(4)).isEqualTo(RuleStateValue.TRIPPED)
        assertThat(RuleStateValue.fromCode(99)).isEqualTo(RuleStateValue.UNKNOWN)
    }

    @Test
    fun `WaterTankCoreStatus serialises the core snapshot`() {
        val status = WaterTankCoreStatus(
            top = TankReading(45.6, TempStatus.HIGH),
            bottom = TankReading(22.5, TempStatus.LOW),
            heatPump = HeatPumpStatus(relayOn = true, requestCount = 2),
            boiler = BoilerStatus(setpoint = 65, givenToBoiler = 46),
            heatingProgress = 45
        )

        val json = Json.encodeToString(status)

        assertThat(json).contains("\"status\":\"HIGH\"")
        assertThat(json).contains("\"relayOn\":true")
        assertThat(json).contains("\"requestCount\":2")
        assertThat(json).contains("\"setpoint\":65")
        assertThat(json).contains("\"givenToBoiler\":46")
        assertThat(json).contains("\"heatingProgress\":45")
    }

    @Test
    fun `WaterTankRuleState serialises the rule snapshot`() {
        val status = WaterTankRuleState(
            runningRulesMask = 0x0063,
            enabledRulesMask = 0x007B,
            ruleStates = listOf(RuleState(1, "MIN_TEMPERATURE", RuleStateValue.RUNNING))
        )

        val json = Json.encodeToString(status)

        assertThat(json).contains("\"runningRulesMask\":99")
        assertThat(json).contains("\"enabledRulesMask\":123")
        assertThat(json).contains("\"state\":\"RUNNING\"")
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
    fun `toTriggerRulesPayload encodes the trigger rule command`() {
        val payload = listOf(RuleType.LEGIONELLA).toTriggerRulesPayload()

        assertThat(payload).containsExactly(
            0x00.toByte(), 0x03.toByte(), 0x00.toByte(), 0x00.toByte(), 0x00.toByte(), 0x08.toByte())
    }

    @Test
    fun `toCancelRulesPayload encodes the cancel rule command`() {
        val payload = listOf(RuleType.LEGIONELLA).toCancelRulesPayload()

        assertThat(payload).containsExactly(
            0x00.toByte(), 0x04.toByte(), 0x00.toByte(), 0x00.toByte(), 0x00.toByte(), 0x08.toByte())
    }

    @Test
    fun `toMask combines the rule bits`() {
        val mask = listOf(RuleType.MIN_TEMPERATURE, RuleType.LEGIONELLA, RuleType.BOILER_CONTROL).toMask()

        assertThat(mask).isEqualTo(0x49)
    }

    @Test
    fun `config payloads round trip through json`() {
        val minTemp = MinTempConfig(35, 45)
        assertThat(Json.decodeFromString<MinTempConfig>(Json.encodeToString(minTemp))).isEqualTo(minTemp)

        val highProd = HighProdConfig(58, 30, 5, 3, -700, 1000)
        assertThat(Json.decodeFromString<HighProdConfig>(Json.encodeToString(highProd))).isEqualTo(highProd)

        val hotWaterBoost = HotWaterBoostConfig(65)
        assertThat(Json.decodeFromString<HotWaterBoostConfig>(Json.encodeToString(hotWaterBoost))).isEqualTo(hotWaterBoost)

        val lowBoost = LowTempBoostConfig(30, 36)
        assertThat(Json.decodeFromString<LowTempBoostConfig>(Json.encodeToString(lowBoost))).isEqualTo(lowBoost)

        val display = DisplayConfig(DisplayThresholds(35, 55), DisplayThresholds(25, 35))
        assertThat(Json.decodeFromString<DisplayConfig>(Json.encodeToString(display))).isEqualTo(display)

        val boiler = BoilerControlConfig(15, 30, 10)
        assertThat(Json.decodeFromString<BoilerControlConfig>(Json.encodeToString(boiler))).isEqualTo(boiler)

        val system = SystemConfig(-5, 5, 5)
        assertThat(Json.decodeFromString<SystemConfig>(Json.encodeToString(system))).isEqualTo(system)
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
}
