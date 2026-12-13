package com.gcs.gRPCModbusAdapter.functions.watertank

import com.gcs.gRPCModbusAdapter.functions.args.RegisterId
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

internal class ParamRegistryTest {

    @Test
    fun `registry contains all twenty three parameters`() {
        assertThat(WaterTankParamRegistry.parameters).hasSize(23)
    }

    @Test
    fun `debug override parameters map to registers 256 and 257 as uint8`() {
        assertThat(WaterTankParamRegistry.lookup("debugPotStep"))
            .isEqualTo(ParamDef(RegisterId.DEBUG_POT_STEP, ParamWidth.UINT8))
        assertThat(WaterTankParamRegistry.lookup("debugRelayState"))
            .isEqualTo(ParamDef(RegisterId.DEBUG_RELAY_STATE, ParamWidth.UINT8))
    }

    @Test
    fun `min temp parameters map to registers 200 and 201 as uint8`() {
        assertThat(WaterTankParamRegistry.lookup("minTempTrigger"))
            .isEqualTo(ParamDef(RegisterId.MIN_TEMP_TRIGGER, ParamWidth.UINT8))
        assertThat(WaterTankParamRegistry.lookup("minTempTarget"))
            .isEqualTo(ParamDef(RegisterId.MIN_TEMP_TARGET, ParamWidth.UINT8))
    }

    @Test
    fun `high prod pv threshold and import limit are signed 16 bit parameters`() {
        assertThat(WaterTankParamRegistry.lookup("highProdPvThreshold"))
            .isEqualTo(ParamDef(RegisterId.HIGH_PROD_PV_THRESHOLD, ParamWidth.INT16))
        assertThat(WaterTankParamRegistry.lookup("highProdImportLimit"))
            .isEqualTo(ParamDef(RegisterId.HIGH_PROD_IMPORT_LIMIT, ParamWidth.INT16))
    }

    @Test
    fun `hot water boost target maps to register 216`() {
        assertThat(WaterTankParamRegistry.lookup("hotWaterBoostTarget"))
            .isEqualTo(ParamDef(RegisterId.HOT_WATER_BOOST_TARGET, ParamWidth.UINT8))
    }

    @Test
    fun `boiler group maps to registers 248, 249 and 250`() {
        assertThat(WaterTankParamRegistry.lookup("boilerSensorTimeout"))
            .isEqualTo(ParamDef(RegisterId.BOILER_SENSOR_TIMEOUT, ParamWidth.UINT8))
        assertThat(WaterTankParamRegistry.lookup("boilerEfficiencyTimeout"))
            .isEqualTo(ParamDef(RegisterId.BOILER_EFFICIENCY_TIMEOUT, ParamWidth.UINT8))
        assertThat(WaterTankParamRegistry.lookup("boilerHeatOffset"))
            .isEqualTo(ParamDef(RegisterId.BOILER_HEAT_OFFSET, ParamWidth.UINT8))
    }

    @Test
    fun `display and system groups map to the system registers 328 to 334`() {
        assertThat(WaterTankParamRegistry.lookup("displayTopColdMedium"))
            .isEqualTo(ParamDef(RegisterId.DISPLAY_TOP_COLD_MEDIUM, ParamWidth.UINT8))
        assertThat(WaterTankParamRegistry.lookup("displayBottomMediumHigh"))
            .isEqualTo(ParamDef(RegisterId.DISPLAY_BOTTOM_MEDIUM_HIGH, ParamWidth.UINT8))
        assertThat(WaterTankParamRegistry.lookup("systemTopSensorOffset"))
            .isEqualTo(ParamDef(RegisterId.SYSTEM_TOP_SENSOR_OFFSET, ParamWidth.INT16))
        assertThat(WaterTankParamRegistry.lookup("systemBottomSensorOffset"))
            .isEqualTo(ParamDef(RegisterId.SYSTEM_BOTTOM_SENSOR_OFFSET, ParamWidth.INT16))
        assertThat(WaterTankParamRegistry.lookup("systemLogLevel"))
            .isEqualTo(ParamDef(RegisterId.SYSTEM_LOG_LEVEL, ParamWidth.UINT8))
    }

    @Test
    fun `encode masks uint8 values to the low byte`() {
        val param = ParamDef(RegisterId.MIN_TEMP_TRIGGER, ParamWidth.UINT8)

        assertThat(param.encode(35)).isEqualTo(35)
        assertThat(param.encode(255)).isEqualTo(0xFF)
        assertThat(param.encode(300)).isEqualTo(0x2C)
    }

    @Test
    fun `encode converts negative int16 values to their twos complement`() {
        val param = ParamDef(RegisterId.HIGH_PROD_PV_THRESHOLD, ParamWidth.INT16)

        assertThat(param.encode(-700)).isEqualTo(0xFD44)
        assertThat(param.encode(-1)).isEqualTo(0xFFFF)
        assertThat(param.encode(-32768)).isEqualTo(0x8000)
    }

    @Test
    fun `lookup of an unknown parameter throws`() {
        assertThrows<IllegalArgumentException> { WaterTankParamRegistry.lookup("doesNotExist") }
    }
}
