package com.gcs.gRPCModbusAdapter.devices

import com.gcs.gRPCModbusAdapter.functions.CancelWaterTankRulesFunction
import com.gcs.gRPCModbusAdapter.functions.ModbusFunction
import com.gcs.gRPCModbusAdapter.functions.NotifyWaterTankWithEnergyBalanceFunction
import com.gcs.gRPCModbusAdapter.functions.ReadActiveRulesFunction
import com.gcs.gRPCModbusAdapter.functions.ReadBoilerControlConfigFunction
import com.gcs.gRPCModbusAdapter.functions.ReadCurrentAmperageFunction
import com.gcs.gRPCModbusAdapter.functions.ReadCurrentPowerFunction
import com.gcs.gRPCModbusAdapter.functions.ReadCurrentVoltageFunction
import com.gcs.gRPCModbusAdapter.functions.ReadDisplayConfigFunction
import com.gcs.gRPCModbusAdapter.functions.ReadEnabledRulesFunction
import com.gcs.gRPCModbusAdapter.functions.ReadHighProdConfigFunction
import com.gcs.gRPCModbusAdapter.functions.ReadHotWaterBoostConfigFunction
import com.gcs.gRPCModbusAdapter.functions.ReadLowTempBoostConfigFunction
import com.gcs.gRPCModbusAdapter.functions.ReadSystemConfigFunction
import com.gcs.gRPCModbusAdapter.functions.ReadMinTempConfigFunction
import com.gcs.gRPCModbusAdapter.functions.ReadTotalPowerFunction
import com.gcs.gRPCModbusAdapter.functions.ReadWaterTankStatus
import com.gcs.gRPCModbusAdapter.functions.ResetWaterTankConfigFunction
import com.gcs.gRPCModbusAdapter.functions.TriggerWaterTankRulesFunction
import com.gcs.gRPCModbusAdapter.functions.UpdateWaterTankRulesFunction
import com.gcs.gRPCModbusAdapter.functions.WriteWaterTankConfigFunction
import com.gcs.gRPCModbusAdapter.functions.args.FunctionArgs
import com.gcs.gRPCModbusAdapter.functions.args.ReadCurrentAmperageFunctionArgs
import com.gcs.gRPCModbusAdapter.functions.args.ReadCurrentPowerFunctionArgs
import com.gcs.gRPCModbusAdapter.functions.args.ReadCurrentVoltageFunctionArgs
import com.gcs.gRPCModbusAdapter.functions.args.ReadHoldingRegisterFunctionArgs
import com.gcs.gRPCModbusAdapter.functions.args.ReadInputRegisterFunctionArgs
import com.gcs.gRPCModbusAdapter.functions.args.ReadTotalPowerFunctionArgs
import com.gcs.gRPCModbusAdapter.functions.args.ReadWaterTankFunctionArgs
import com.gcs.gRPCModbusAdapter.functions.args.WriteCancelRulesArgs
import com.gcs.gRPCModbusAdapter.functions.args.WriteClearConfigRuleArgs
import com.gcs.gRPCModbusAdapter.functions.args.WriteEnergyBalanceRuleArgs
import com.gcs.gRPCModbusAdapter.functions.args.WriteSingleRegisterFunctionArgs
import com.gcs.gRPCModbusAdapter.functions.args.WriteTriggerRulesArgs
import com.gcs.gRPCModbusAdapter.functions.args.WriteWaterTankRulesArgs
import io.mockk.Matcher
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import reactor.core.publisher.Mono

internal class DeviceFunctionsTest {

    var modbusDevice: ModbusDeviceImpl? = null
    var function: ModbusFunction? = null

    @BeforeEach
    fun setup() {
        modbusDevice = mockk<ModbusDeviceImpl>()

        every { modbusDevice!!.deviceId } returns 77
        every { modbusDevice!!.port } returns mockk()
        every { modbusDevice!!.name } returns "mockDevice"
    }

    @Test
    fun queryTotalPowerFunctionIsConfiguredProperly() {
        function = mockk<ReadTotalPowerFunction>()
        every { modbusDevice!!.functionServices } returns mapOf(ReadTotalPowerFunction.FunctionName to function!! )
        every { (function!! as ReadTotalPowerFunction).execute(match(argsMatcher(ReadTotalPowerFunctionArgs::class.java))) } returns Mono.just(123.45f)

        val response = NativeFunctionQuery[DeviceFunction.TOTAL_POWER]!!.invoke(modbusDevice!!).block()!!

        assertThat(response.function).isEqualTo(DeviceFunction.TOTAL_POWER)
        assertThat(response.deviceName).isEqualTo("mockDevice")
        assertThat(response.dataType).isEqualTo("java.lang.Float")
        assertThat(response.unit).isEqualTo("kWh")
        assertThat(response.data).isEqualTo("123.45")
    }

    @Test
    fun queryExportedPowerFunctionIsConfiguredProperly() {
        function = mockk<ReadTotalPowerFunction>()
        every { modbusDevice!!.functionServices } returns mapOf(ReadTotalPowerFunction.FunctionName to function!! )
        every { (function!! as ReadTotalPowerFunction).execute(match(argsMatcher(ReadTotalPowerFunctionArgs::class.java))) } returns Mono.just(123.45f)

        val response = NativeFunctionQuery[DeviceFunction.EXPORT_POWER]!!.invoke(modbusDevice!!).block()!!

        assertThat(response.function).isEqualTo(DeviceFunction.EXPORT_POWER)
        assertThat(response.deviceName).isEqualTo("mockDevice")
        assertThat(response.dataType).isEqualTo("java.lang.Float")
        assertThat(response.unit).isEqualTo("kWh")
        assertThat(response.data).isEqualTo("123.45")
    }

    @Test
    fun queryImportedPowerFunctionIsConfiguredProperly() {
        function = mockk<ReadTotalPowerFunction>()
        every { modbusDevice!!.functionServices } returns mapOf(ReadTotalPowerFunction.FunctionName to function!! )
        every { (function!! as ReadTotalPowerFunction).execute(match(argsMatcher(ReadTotalPowerFunctionArgs::class.java))) } returns Mono.just(123.45f)

        val response = NativeFunctionQuery[DeviceFunction.IMPORT_POWER]!!.invoke(modbusDevice!!).block()!!

        assertThat(response.function).isEqualTo(DeviceFunction.IMPORT_POWER)
        assertThat(response.deviceName).isEqualTo("mockDevice")
        assertThat(response.dataType).isEqualTo("java.lang.Float")
        assertThat(response.unit).isEqualTo("kWh")
        assertThat(response.data).isEqualTo("123.45")
    }

    @Test
    fun queryCurrentPowerFunctionIsConfiguredProperly() {
        function = mockk<ReadCurrentPowerFunction>()
        every { modbusDevice!!.functionServices } returns mapOf(ReadCurrentPowerFunction.FunctionName to function!! )
        every { (function!! as ReadCurrentPowerFunction).execute(match(argsMatcher(ReadCurrentPowerFunctionArgs::class.java))) } returns Mono.just(123.45f)

        val response = NativeFunctionQuery[DeviceFunction.CURRENT_POWER]!!.invoke(modbusDevice!!).block()!!

        assertThat(response.function).isEqualTo(DeviceFunction.CURRENT_POWER)
        assertThat(response.deviceName).isEqualTo("mockDevice")
        assertThat(response.dataType).isEqualTo("java.lang.Float")
        assertThat(response.unit).isEqualTo("W")
        assertThat(response.data).isEqualTo("123.45")
    }

    @Test
    fun queryCurrentVoltagePhase1FunctionIsConfiguredProperly() {
        function = mockk<ReadCurrentVoltageFunction>()
        every { modbusDevice!!.functionServices } returns mapOf(ReadCurrentVoltageFunction.FunctionName to function!! )
        every { (function!! as ReadCurrentVoltageFunction).execute(match(argsMatcher(ReadCurrentVoltageFunctionArgs::class.java))) } returns Mono.just(230.1f)

        val response = NativeFunctionQuery[DeviceFunction.CURRENT_VOLTAGE_PHASE1]!!.invoke(modbusDevice!!).block()!!

        assertThat(response.function).isEqualTo(DeviceFunction.CURRENT_VOLTAGE_PHASE1)
        assertThat(response.deviceName).isEqualTo("mockDevice")
        assertThat(response.dataType).isEqualTo("java.lang.Float")
        assertThat(response.unit).isEqualTo("V")
        assertThat(response.data).isEqualTo("230.1")
    }

    @Test
    fun queryCurrentVoltagePhase2FunctionIsConfiguredProperly() {
        function = mockk<ReadCurrentVoltageFunction>()
        every { modbusDevice!!.functionServices } returns mapOf(ReadCurrentVoltageFunction.FunctionName to function!! )
        every { (function!! as ReadCurrentVoltageFunction).execute(match(argsMatcher(ReadCurrentVoltageFunctionArgs::class.java))) } returns Mono.just(230.2f)

        val response = NativeFunctionQuery[DeviceFunction.CURRENT_VOLTAGE_PHASE2]!!.invoke(modbusDevice!!).block()!!

        assertThat(response.function).isEqualTo(DeviceFunction.CURRENT_VOLTAGE_PHASE2)
        assertThat(response.deviceName).isEqualTo("mockDevice")
        assertThat(response.dataType).isEqualTo("java.lang.Float")
        assertThat(response.unit).isEqualTo("V")
        assertThat(response.data).isEqualTo("230.2")
    }

    @Test
    fun queryCurrentVoltagePhase3FunctionIsConfiguredProperly() {
        function = mockk<ReadCurrentVoltageFunction>()
        every { modbusDevice!!.functionServices } returns mapOf(ReadCurrentVoltageFunction.FunctionName to function!! )
        every { (function!! as ReadCurrentVoltageFunction).execute(match(argsMatcher(ReadCurrentVoltageFunctionArgs::class.java))) } returns Mono.just(230.3f)

        val response = NativeFunctionQuery[DeviceFunction.CURRENT_VOLTAGE_PHASE3]!!.invoke(modbusDevice!!).block()!!

        assertThat(response.function).isEqualTo(DeviceFunction.CURRENT_VOLTAGE_PHASE3)
        assertThat(response.deviceName).isEqualTo("mockDevice")
        assertThat(response.dataType).isEqualTo("java.lang.Float")
        assertThat(response.unit).isEqualTo("V")
        assertThat(response.data).isEqualTo("230.3")
    }

    @Test
    fun queryWaterTankActiveRulesFunctionIsConfiguredProperly() {
        function = mockk<ReadActiveRulesFunction>()
        every { modbusDevice!!.functionServices } returns mapOf(ReadActiveRulesFunction.FunctionName to function!!)
        every { (function!! as ReadActiveRulesFunction).execute(match(argsMatcher(ReadInputRegisterFunctionArgs::class.java))) } returns Mono.just("[]")

        val response = NativeFunctionQuery[DeviceFunction.WATER_TANK_ACTIVE_RULES]!!.invoke(modbusDevice!!).block()!!

        assertThat(response.function).isEqualTo(DeviceFunction.WATER_TANK_ACTIVE_RULES)
        assertThat(response.deviceName).isEqualTo("mockDevice")
        assertThat(response.unit).isEqualTo("JSON")
        assertThat(response.data).isEqualTo("[]")
    }

    @Test
    fun queryWaterTankEnabledRulesFunctionIsConfiguredProperly() {
        function = mockk<ReadEnabledRulesFunction>()
        every { modbusDevice!!.functionServices } returns mapOf(ReadEnabledRulesFunction.FunctionName to function!!)
        every { (function!! as ReadEnabledRulesFunction).execute(match(argsMatcher(ReadInputRegisterFunctionArgs::class.java))) } returns Mono.just("[]")

        val response = NativeFunctionQuery[DeviceFunction.WATER_TANK_ENABLED_RULES]!!.invoke(modbusDevice!!).block()!!

        assertThat(response.function).isEqualTo(DeviceFunction.WATER_TANK_ENABLED_RULES)
        assertThat(response.unit).isEqualTo("JSON")
    }

    @Test
    fun queryWaterTankMinTempConfigFunctionIsConfiguredProperly() {
        function = mockk<ReadMinTempConfigFunction>()
        every { modbusDevice!!.functionServices } returns mapOf(ReadMinTempConfigFunction.FunctionName to function!!)
        every { (function!! as ReadMinTempConfigFunction).execute(match(argsMatcher(ReadHoldingRegisterFunctionArgs::class.java))) } returns Mono.just("{\"trigger\":35,\"target\":45}")

        val response = NativeFunctionQuery[DeviceFunction.WATER_TANK_MIN_TEMP_CFG]!!.invoke(modbusDevice!!).block()!!

        assertThat(response.function).isEqualTo(DeviceFunction.WATER_TANK_MIN_TEMP_CFG)
        assertThat(response.data).isEqualTo("{\"trigger\":35,\"target\":45}")
    }

    @Test
    fun queryWaterTankHighProdConfigFunctionIsConfiguredProperly() {
        function = mockk<ReadHighProdConfigFunction>()
        every { modbusDevice!!.functionServices } returns mapOf(ReadHighProdConfigFunction.FunctionName to function!!)
        every { (function!! as ReadHighProdConfigFunction).execute(match(argsMatcher(ReadHoldingRegisterFunctionArgs::class.java))) } returns Mono.just("{}")

        val response = NativeFunctionQuery[DeviceFunction.WATER_TANK_HIGH_PROD_CFG]!!.invoke(modbusDevice!!).block()!!

        assertThat(response.function).isEqualTo(DeviceFunction.WATER_TANK_HIGH_PROD_CFG)
    }

    @Test
    fun queryWaterTankLowTempBoostConfigFunctionIsConfiguredProperly() {
        function = mockk<ReadLowTempBoostConfigFunction>()
        every { modbusDevice!!.functionServices } returns mapOf(ReadLowTempBoostConfigFunction.FunctionName to function!!)
        every { (function!! as ReadLowTempBoostConfigFunction).execute(match(argsMatcher(ReadHoldingRegisterFunctionArgs::class.java))) } returns Mono.just("{}")

        val response = NativeFunctionQuery[DeviceFunction.WATER_TANK_LOW_TEMP_BOOST_CFG]!!.invoke(modbusDevice!!).block()!!

        assertThat(response.function).isEqualTo(DeviceFunction.WATER_TANK_LOW_TEMP_BOOST_CFG)
    }

    @Test
    fun queryWaterTankDisplayConfigFunctionIsConfiguredProperly() {
        function = mockk<ReadDisplayConfigFunction>()
        every { modbusDevice!!.functionServices } returns mapOf(ReadDisplayConfigFunction.FunctionName to function!!)
        every { (function!! as ReadDisplayConfigFunction).execute(match(argsMatcher(ReadHoldingRegisterFunctionArgs::class.java))) } returns Mono.just("{}")

        val response = NativeFunctionQuery[DeviceFunction.WATER_TANK_DISPLAY_CFG]!!.invoke(modbusDevice!!).block()!!

        assertThat(response.function).isEqualTo(DeviceFunction.WATER_TANK_DISPLAY_CFG)
    }

    @Test
    fun queryWaterTankBoilerConfigFunctionIsConfiguredProperly() {
        function = mockk<ReadBoilerControlConfigFunction>()
        every { modbusDevice!!.functionServices } returns mapOf(ReadBoilerControlConfigFunction.FunctionName to function!!)
        every { (function!! as ReadBoilerControlConfigFunction).execute(match(argsMatcher(ReadHoldingRegisterFunctionArgs::class.java))) } returns Mono.just("{}")

        val response = NativeFunctionQuery[DeviceFunction.WATER_TANK_BOILER_CFG]!!.invoke(modbusDevice!!).block()!!

        assertThat(response.function).isEqualTo(DeviceFunction.WATER_TANK_BOILER_CFG)
    }

    @Test
    fun queryWaterTankHotWaterBoostConfigFunctionIsConfiguredProperly() {
        function = mockk<ReadHotWaterBoostConfigFunction>()
        every { modbusDevice!!.functionServices } returns mapOf(ReadHotWaterBoostConfigFunction.FunctionName to function!!)
        every { (function!! as ReadHotWaterBoostConfigFunction).execute(match(argsMatcher(ReadHoldingRegisterFunctionArgs::class.java))) } returns Mono.just("{}")

        val response = NativeFunctionQuery[DeviceFunction.WATER_TANK_HOT_WATER_BOOST_CFG]!!.invoke(modbusDevice!!).block()!!

        assertThat(response.function).isEqualTo(DeviceFunction.WATER_TANK_HOT_WATER_BOOST_CFG)
        assertThat(response.unit).isEqualTo("JSON")
    }

    @Test
    fun queryWaterTankSystemConfigFunctionIsConfiguredProperly() {
        function = mockk<ReadSystemConfigFunction>()
        every { modbusDevice!!.functionServices } returns mapOf(ReadSystemConfigFunction.FunctionName to function!!)
        every { (function!! as ReadSystemConfigFunction).execute(match(argsMatcher(ReadHoldingRegisterFunctionArgs::class.java))) } returns Mono.just("{}")

        val response = NativeFunctionQuery[DeviceFunction.WATER_TANK_SYSTEM_CFG]!!.invoke(modbusDevice!!).block()!!

        assertThat(response.function).isEqualTo(DeviceFunction.WATER_TANK_SYSTEM_CFG)
        assertThat(response.unit).isEqualTo("JSON")
    }

    @Test
    fun commandWriteWaterTankConfigMapsParameterNameToRegisterAndEncodesValue() {
        val writeFunction = mockk<WriteWaterTankConfigFunction>()
        every { modbusDevice!!.functionServices } returns mapOf(WriteWaterTankConfigFunction.FunctionName to writeFunction)
        val argsSlot = slot<WriteSingleRegisterFunctionArgs>()
        every { writeFunction.execute(capture(argsSlot)) } returns Mono.just(true)

        val result = NativeCommands[DeviceCommand.WRITE_WATER_TANK_CFG]!!.invoke(modbusDevice!!, ConfigWriteRequest("highProdPvThreshold", -700)).block()

        assertThat(result).isTrue
        assertThat(argsSlot.captured.toMessage().copyOfRange(0, 6)).containsExactly(
            0x4D.toByte(), 0x06.toByte(), 0x00.toByte(), 0xD4.toByte(), 0xFD.toByte(), 0x44.toByte())
    }

    @Test
    fun commandResetWaterTankConfigWritesClearConfigCommandBlock() {
        val resetFunction = mockk<ResetWaterTankConfigFunction>()
        every { modbusDevice!!.functionServices } returns mapOf(ResetWaterTankConfigFunction.FunctionName to resetFunction)
        val argsSlot = slot<WriteClearConfigRuleArgs>()
        every { resetFunction.execute(capture(argsSlot)) } returns Mono.just(true)

        val result = NativeCommands[DeviceCommand.RESET_WATER_TANK_CFG]!!.invoke(modbusDevice!!, 0xFFFF).block()

        assertThat(result).isTrue
        assertThat(argsSlot.captured.toMessage().copyOfRange(0, 13)).containsExactly(
            0x4D.toByte(), 0x10.toByte(), 0x03.toByte(), 0xE8.toByte(), 0x00.toByte(), 0x03.toByte(), 0x06.toByte(),
            0x00.toByte(), 0x02.toByte(), 0x00.toByte(), 0x00.toByte(), 0xFF.toByte(), 0xFF.toByte())
    }

    @Test
    fun commandUpdateWaterTankRulesMapsRuleNamesAndBuildsCommandBlock() {
        val rulesFunction = mockk<UpdateWaterTankRulesFunction>()
        every { modbusDevice!!.functionServices } returns mapOf(UpdateWaterTankRulesFunction.FunctionName to rulesFunction)
        val argsSlot = slot<WriteWaterTankRulesArgs>()
        every { rulesFunction.execute(capture(argsSlot)) } returns Mono.just(true)

        val result = NativeCommands[DeviceCommand.UPDATE_WATER_TANK_RULES]!!.invoke(modbusDevice!!, listOf("MIN_TEMPERATURE", "LEGIONELLA")).block()

        assertThat(result).isTrue
        assertThat(argsSlot.captured.toMessage().copyOfRange(0, 13)).containsExactly(
            0x4D.toByte(), 0x10.toByte(), 0x03.toByte(), 0xE8.toByte(), 0x00.toByte(), 0x03.toByte(), 0x06.toByte(),
            0x00.toByte(), 0x01.toByte(), 0x00.toByte(), 0x00.toByte(), 0x00.toByte(), 0x09.toByte())
    }

    @Test
    fun commandTriggerWaterTankRulesMapsRuleNamesAndBuildsCommandBlock() {
        val rulesFunction = mockk<TriggerWaterTankRulesFunction>()
        every { modbusDevice!!.functionServices } returns mapOf(TriggerWaterTankRulesFunction.FunctionName to rulesFunction)
        val argsSlot = slot<WriteTriggerRulesArgs>()
        every { rulesFunction.execute(capture(argsSlot)) } returns Mono.just(true)

        val result = NativeCommands[DeviceCommand.TRIGGER_WATER_TANK_RULES]!!.invoke(modbusDevice!!, listOf("LEGIONELLA")).block()

        assertThat(result).isTrue
        assertThat(argsSlot.captured.toMessage().copyOfRange(0, 13)).containsExactly(
            0x4D.toByte(), 0x10.toByte(), 0x03.toByte(), 0xE8.toByte(), 0x00.toByte(), 0x03.toByte(), 0x06.toByte(),
            0x00.toByte(), 0x03.toByte(), 0x00.toByte(), 0x00.toByte(), 0x00.toByte(), 0x08.toByte())
    }

    @Test
    fun commandCancelWaterTankRulesMapsRuleNamesAndBuildsCommandBlock() {
        val rulesFunction = mockk<CancelWaterTankRulesFunction>()
        every { modbusDevice!!.functionServices } returns mapOf(CancelWaterTankRulesFunction.FunctionName to rulesFunction)
        val argsSlot = slot<WriteCancelRulesArgs>()
        every { rulesFunction.execute(capture(argsSlot)) } returns Mono.just(true)

        val result = NativeCommands[DeviceCommand.CANCEL_WATER_TANK_RULES]!!.invoke(modbusDevice!!, listOf("LEGIONELLA")).block()

        assertThat(result).isTrue
        assertThat(argsSlot.captured.toMessage().copyOfRange(0, 13)).containsExactly(
            0x4D.toByte(), 0x10.toByte(), 0x03.toByte(), 0xE8.toByte(), 0x00.toByte(), 0x03.toByte(), 0x06.toByte(),
            0x00.toByte(), 0x04.toByte(), 0x00.toByte(), 0x00.toByte(), 0x00.toByte(), 0x08.toByte())
    }

    @Test
    fun commandNotifyEnergyBalanceBuildsEnergyBalanceCommandBlock() {
        val balanceFunction = mockk<NotifyWaterTankWithEnergyBalanceFunction>()
        every { modbusDevice!!.functionServices } returns mapOf(NotifyWaterTankWithEnergyBalanceFunction.FunctionName to balanceFunction)
        val argsSlot = slot<WriteEnergyBalanceRuleArgs>()
        every { balanceFunction.execute(capture(argsSlot)) } returns Mono.just(true)

        val result = NativeCommands[DeviceCommand.NOTIFY_WATER_TANK_WITH_ENERGY_BALANCE]!!.invoke(modbusDevice!!, -1500).block()

        assertThat(result).isTrue
        assertThat(argsSlot.captured.toMessage().copyOfRange(0, 13)).containsExactly(
            0x4D.toByte(), 0x10.toByte(), 0x03.toByte(), 0xE8.toByte(), 0x00.toByte(), 0x03.toByte(), 0x06.toByte(),
            0x00.toByte(), 0x66.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0xFA.toByte(), 0x24.toByte())
    }

    @Test
    fun queryWaterTankStatusFunctionIsConfiguredProperly() {
        function = mockk<ReadWaterTankStatus>()
        every { modbusDevice!!.functionServices } returns mapOf(ReadWaterTankStatus.FunctionName to function!!)
        every { (function!! as ReadWaterTankStatus).execute(match(argsMatcher(ReadWaterTankFunctionArgs::class.java))) } returns Mono.just("{\"top\":{}}")

        val response = NativeFunctionQuery[DeviceFunction.WATER_TANK_COMBINED_STATUS]!!.invoke(modbusDevice!!).block()!!

        assertThat(response.function).isEqualTo(DeviceFunction.WATER_TANK_COMBINED_STATUS)
        assertThat(response.unit).isEqualTo("JSON")
        assertThat(response.data).isEqualTo("{\"top\":{}}")
    }

    @Test
    fun queryCurrentAmperagePhase1FunctionIsConfiguredProperly() {
        function = mockk<ReadCurrentAmperageFunction>()
        every { modbusDevice!!.functionServices } returns mapOf(ReadCurrentAmperageFunction.FunctionName to function!!)
        every { (function!! as ReadCurrentAmperageFunction).execute(match(argsMatcher(ReadCurrentAmperageFunctionArgs::class.java))) } returns Mono.just(1.5f)

        val response = NativeFunctionQuery[DeviceFunction.CURRENT_AMPERAGE_PHASE1]!!.invoke(modbusDevice!!).block()!!

        assertThat(response.function).isEqualTo(DeviceFunction.CURRENT_AMPERAGE_PHASE1)
        assertThat(response.unit).isEqualTo("A")
        assertThat(response.data).isEqualTo("1.5")
    }

    @Test
    fun queryCurrentAmperagePhase2FunctionIsConfiguredProperly() {
        function = mockk<ReadCurrentAmperageFunction>()
        every { modbusDevice!!.functionServices } returns mapOf(ReadCurrentAmperageFunction.FunctionName to function!!)
        every { (function!! as ReadCurrentAmperageFunction).execute(match(argsMatcher(ReadCurrentAmperageFunctionArgs::class.java))) } returns Mono.just(2.5f)

        val response = NativeFunctionQuery[DeviceFunction.CURRENT_AMPERAGE_PHASE2]!!.invoke(modbusDevice!!).block()!!

        assertThat(response.function).isEqualTo(DeviceFunction.CURRENT_AMPERAGE_PHASE2)
        assertThat(response.unit).isEqualTo("A")
    }

    @Test
    fun queryCurrentAmperagePhase3FunctionIsConfiguredProperly() {
        function = mockk<ReadCurrentAmperageFunction>()
        every { modbusDevice!!.functionServices } returns mapOf(ReadCurrentAmperageFunction.FunctionName to function!!)
        every { (function!! as ReadCurrentAmperageFunction).execute(match(argsMatcher(ReadCurrentAmperageFunctionArgs::class.java))) } returns Mono.just(3.5f)

        val response = NativeFunctionQuery[DeviceFunction.CURRENT_AMPERAGE_PHASE3]!!.invoke(modbusDevice!!).block()!!

        assertThat(response.function).isEqualTo(DeviceFunction.CURRENT_AMPERAGE_PHASE3)
        assertThat(response.unit).isEqualTo("A")
    }

    fun <T: FunctionArgs>argsMatcher(expectedType: Class<T>): Matcher<T> {
        return object: Matcher<T> {
            override fun match(arg: T?): Boolean {
                return arg!!.javaClass == expectedType
            }

        }
    }

}