package com.gcs.gRPCModbusAdapter.functions

import com.gcs.gRPCModbusAdapter.functions.args.RegisterId
import com.gcs.gRPCModbusAdapter.functions.args.WriteSingleRegisterFunctionArgs
import com.gcs.gRPCModbusAdapter.functions.utils.MessageCRCServiceImpl
import com.gcs.gRPCModbusAdapter.functions.utils.NOPCommunicationLogger
import com.gcs.gRPCModbusAdapter.serialPort.SerialPortDriver
import io.mockk.confirmVerified
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import reactor.core.publisher.Flux
import reactor.core.scheduler.Schedulers

internal class WriteWaterTankConfigFunctionTest {

    @Test
    fun `function returns expected name`() {
        val victim = WriteWaterTankConfigFunction(mockk<MessageCRCServiceImpl>(), Schedulers.immediate())
        victim.payloadLogger = NOPCommunicationLogger()

        assertThat(victim.functionName).isEqualTo("WriteWaterTankConfig")
    }

    @Test
    fun `writing a uint8 parameter sends a function code 06 frame`() {
        val driverMock = mockk<SerialPortDriver>(relaxed = true)
        val crcService = mockk<MessageCRCServiceImpl>(relaxed = true)
        val requestSlot = slot<ByteArray>()
        every { crcService.checkCrc(any()) } returns true
        every { driverMock.communicateAsync(capture(requestSlot)) } returns Flux.just(
            0x4D, 0x06, 0x00, 0xC8.toByte(), 0x00, 0x26, 0x00, 0x00)
        val victim = WriteWaterTankConfigFunction(crcService, Schedulers.parallel())
        victim.payloadLogger = NOPCommunicationLogger()

        val result = victim.execute(WriteSingleRegisterFunctionArgs(driverMock, 77, RegisterId.MIN_TEMP_TRIGGER, 38)).block()

        assertThat(result).isTrue
        assertThat(requestSlot.captured.copyOfRange(0, 6)).containsExactly(
            0x4D.toByte(), 0x06.toByte(), 0x00.toByte(), 0xC8.toByte(), 0x00.toByte(), 0x26.toByte())
        verify { crcService.calculateCRC(any()) }
        verify { crcService.checkCrc(any()) }
        verify { driverMock.communicateAsync(any()) }
        confirmVerified(crcService, driverMock)
    }

    @Test
    fun `writing an int16 parameter transmits its twos complement word`() {
        val driverMock = mockk<SerialPortDriver>(relaxed = true)
        val crcService = mockk<MessageCRCServiceImpl>(relaxed = true)
        val requestSlot = slot<ByteArray>()
        every { crcService.checkCrc(any()) } returns true
        every { driverMock.communicateAsync(capture(requestSlot)) } returns Flux.just(
            0x4D, 0x06, 0x00, 0xD4.toByte(), 0xFD.toByte(), 0x44, 0x00, 0x00)
        val victim = WriteWaterTankConfigFunction(crcService, Schedulers.parallel())
        victim.payloadLogger = NOPCommunicationLogger()

        val result = victim.execute(WriteSingleRegisterFunctionArgs(driverMock, 77, RegisterId.HIGH_PROD_PV_THRESHOLD, 0xFD44)).block()

        assertThat(result).isTrue
        assertThat(requestSlot.captured.copyOfRange(0, 6)).containsExactly(
            0x4D.toByte(), 0x06.toByte(), 0x00.toByte(), 0xD4.toByte(), 0xFD.toByte(), 0x44.toByte())
    }

    @Test
    fun `writing a register value of 0xffff is allowed`() {
        val driverMock = mockk<SerialPortDriver>(relaxed = true)
        val crcService = mockk<MessageCRCServiceImpl>(relaxed = true)
        val requestSlot = slot<ByteArray>()
        every { crcService.checkCrc(any()) } returns true
        every { driverMock.communicateAsync(capture(requestSlot)) } returns Flux.just(
            0x4D, 0x06, 0x00, 0xF8.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0x00, 0x00)
        val victim = WriteWaterTankConfigFunction(crcService, Schedulers.parallel())
        victim.payloadLogger = NOPCommunicationLogger()

        val result = victim.execute(WriteSingleRegisterFunctionArgs(driverMock, 77, RegisterId.BOILER_SENSOR_TIMEOUT, 0xFFFF)).block()

        assertThat(result).isTrue
        assertThat(requestSlot.captured.copyOfRange(0, 6)).containsExactly(
            0x4D.toByte(), 0x06.toByte(), 0x00.toByte(), 0xF8.toByte(), 0xFF.toByte(), 0xFF.toByte())
    }

    @Test
    fun `response message which failed CRC check will throw CRC check exception`() {
        val driverMock = mockk<SerialPortDriver>(relaxed = true)
        val crcService = mockk<MessageCRCServiceImpl>(relaxed = true)
        every { crcService.checkCrc(any()) } returns false
        every { driverMock.communicateAsync(any()) } returns Flux.just(
            0x4D, 0x06, 0x00, 0xC8.toByte(), 0x00, 0x26, 0x00, 0x00)
        val victim = WriteWaterTankConfigFunction(crcService, Schedulers.parallel())
        victim.payloadLogger = NOPCommunicationLogger()

        assertThrows(CrcCheckError::class.java) {
            try {
                victim.execute(WriteSingleRegisterFunctionArgs(driverMock, 77, RegisterId.MIN_TEMP_TRIGGER, 38)).block()
            } catch (err: Exception) {
                throw err.cause!!
            }
        }
        verify { crcService.calculateCRC(any()) }
        verify { crcService.checkCrc(any()) }
        verify { driverMock.communicateAsync(any()) }
        confirmVerified(crcService, driverMock)
    }
}
