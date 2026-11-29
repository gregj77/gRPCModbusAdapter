package com.gcs.gRPCModbusAdapter.functions.watertank

import com.gcs.gRPCModbusAdapter.functions.args.RegisterId
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

internal class ParamRegistryTest {

    @Test
    fun `registry contains all sixteen parameters`() {
        assertThat(WaterTankParamRegistry.parameters).hasSize(16)
    }

    @Test
    fun `min temp parameters map to registers 200 and 201 as uint8`() {
        assertThat(WaterTankParamRegistry.lookup("minTempTrigger"))
            .isEqualTo(ParamDef(RegisterId.MIN_TEMP_TRIGGER, ParamWidth.UINT8))
        assertThat(WaterTankParamRegistry.lookup("minTempTarget"))
            .isEqualTo(ParamDef(RegisterId.MIN_TEMP_TARGET, ParamWidth.UINT8))
    }

    @Test
    fun `high prod pv threshold is a signed 16 bit parameter on register 212`() {
        assertThat(WaterTankParamRegistry.lookup("highProdPvThreshold"))
            .isEqualTo(ParamDef(RegisterId.HIGH_PROD_PV_THRESHOLD, ParamWidth.INT16))
    }

    @Test
    fun `high prod import limit is an unsigned 16 bit parameter on register 213`() {
        assertThat(WaterTankParamRegistry.lookup("highProdImportLimit"))
            .isEqualTo(ParamDef(RegisterId.HIGH_PROD_IMPORT_LIMIT, ParamWidth.UINT16))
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
    fun `encode keeps uint16 values as a full 16 bit word`() {
        val param = ParamDef(RegisterId.HIGH_PROD_IMPORT_LIMIT, ParamWidth.UINT16)

        assertThat(param.encode(1000)).isEqualTo(1000)
        assertThat(param.encode(65535)).isEqualTo(0xFFFF)
    }

    @Test
    fun `lookup of an unknown parameter throws`() {
        assertThrows<IllegalArgumentException> { WaterTankParamRegistry.lookup("doesNotExist") }
    }
}
