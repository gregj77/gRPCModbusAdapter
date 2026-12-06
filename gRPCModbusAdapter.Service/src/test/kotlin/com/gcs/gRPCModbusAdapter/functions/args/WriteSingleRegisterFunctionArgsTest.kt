package com.gcs.gRPCModbusAdapter.functions.args

import com.gcs.gRPCModbusAdapter.serialPort.SerialPortDriver
import io.mockk.mockk
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

internal class WriteSingleRegisterFunctionArgsTest {

    @Test
    fun `frame encodes function code 06, register address and value`() {
        val victim = WriteSingleRegisterFunctionArgs(mockk<SerialPortDriver>(), 77, RegisterId.MIN_TEMP_TRIGGER, 38)

        val message = victim.toMessage()

        assertThat(message).containsExactly(
            0x4D.toByte(), 0x06.toByte(), 0x00.toByte(), 0xC8.toByte(), 0x00.toByte(), 0x26.toByte(), 0x00.toByte(), 0x00.toByte())
    }

    @Test
    fun `frame allows a register value of 0xffff`() {
        val victim = WriteSingleRegisterFunctionArgs(mockk<SerialPortDriver>(), 77, RegisterId.BOILER_SENSOR_TIMEOUT, 0xFFFF)

        val message = victim.toMessage()

        assertThat(message.copyOfRange(0, 6)).containsExactly(
            0x4D.toByte(), 0x06.toByte(), 0x00.toByte(), 0xF8.toByte(), 0xFF.toByte(), 0xFF.toByte())
    }

    @Test
    fun `frame transmits a negative encoded value as its 16 bit word`() {
        val victim = WriteSingleRegisterFunctionArgs(mockk<SerialPortDriver>(), 77, RegisterId.HIGH_PROD_PV_THRESHOLD, 0xFD44)

        val message = victim.toMessage()

        assertThat(message.copyOfRange(0, 6)).containsExactly(
            0x4D.toByte(), 0x06.toByte(), 0x00.toByte(), 0xD4.toByte(), 0xFD.toByte(), 0x44.toByte())
    }
}
