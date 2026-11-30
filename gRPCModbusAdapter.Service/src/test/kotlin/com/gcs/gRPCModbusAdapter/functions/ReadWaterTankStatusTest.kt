package com.gcs.gRPCModbusAdapter.functions

import com.gcs.gRPCModbusAdapter.functions.args.ReadWaterTankFunctionArgs
import com.gcs.gRPCModbusAdapter.functions.utils.MessageCRCServiceImpl
import com.gcs.gRPCModbusAdapter.functions.utils.NOPCommunicationLogger
import com.gcs.gRPCModbusAdapter.functions.watertank.TempStatus
import com.gcs.gRPCModbusAdapter.functions.watertank.WaterTankStatus
import com.gcs.gRPCModbusAdapter.serialPort.SerialPortDriver
import io.mockk.confirmVerified
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import reactor.core.publisher.Flux
import reactor.core.scheduler.Schedulers

internal class ReadWaterTankStatusTest {

    @Test
    fun `function returns expected name`() {
        val victim = ReadWaterTankStatus(mockk<MessageCRCServiceImpl>(), Schedulers.immediate())
        victim.payloadLogger = NOPCommunicationLogger()

        assertThat(victim.functionName).isEqualTo("ReadWaterTankStatus")
    }

    @Test
    fun `valid response for three registers returns status without rules`() {
        val driverMock = mockk<SerialPortDriver>(relaxed = true)
        val crcService = mockk<MessageCRCServiceImpl>(relaxed = true)
        every { crcService.checkCrc(any()) } returns true
        every { driverMock.communicateAsync(any()) } returns Flux.just(
            0x4D, 0x04, 0x06,
            0x76, 0xF8.toByte(),
            0x27, 0xF1.toByte(),
            0x29, 0x36,
            0x00, 0x00)
        val victim = ReadWaterTankStatus(crcService, Schedulers.parallel())
        victim.payloadLogger = NOPCommunicationLogger()

        val result = victim.execute(ReadWaterTankFunctionArgs(driverMock, 77)).block()!!
        val decoded = Json.decodeFromString<WaterTankStatus>(result)

        assertThat(decoded.top.temperature).isEqualTo(45.6)
        assertThat(decoded.top.status).isEqualTo(TempStatus.HIGH)
        assertThat(decoded.bottom.temperature).isEqualTo(22.5)
        assertThat(decoded.bottom.status).isEqualTo(TempStatus.LOW)
        assertThat(decoded.boiler.outputTemperature).isEqualTo(55.0)
        assertThat(decoded.boiler.isRelayOn).isTrue
        assertThat(result).doesNotContain("rules")
        verify { crcService.calculateCRC(any()) }
        verify { crcService.checkCrc(any()) }
        verify { driverMock.communicateAsync(any()) }
        confirmVerified(crcService, driverMock)
    }

    @Test
    fun `sensor error status is unpacked correctly`() {
        val driverMock = mockk<SerialPortDriver>(relaxed = true)
        val crcService = mockk<MessageCRCServiceImpl>(relaxed = true)
        every { crcService.checkCrc(any()) } returns true
        every { driverMock.communicateAsync(any()) } returns Flux.just(
            0x4D, 0x04, 0x06,
            0xC5.toByte(), 0x18,
            0x27, 0xF1.toByte(),
            0x02, 0x26,
            0x00, 0x00)
        val victim = ReadWaterTankStatus(crcService, Schedulers.parallel())
        victim.payloadLogger = NOPCommunicationLogger()

        val result = victim.execute(ReadWaterTankFunctionArgs(driverMock, 77)).block()!!
        val decoded = Json.decodeFromString<WaterTankStatus>(result)

        assertThat(decoded.top.status).isEqualTo(TempStatus.ERROR)
        assertThat(decoded.top.temperature).isEqualTo(45.6)
        assertThat(decoded.boiler.isRelayOn).isFalse
        assertThat(decoded.boiler.outputTemperature).isEqualTo(55.0)
    }

    @Test
    fun `medium and unknown status codes are unpacked correctly`() {
        val driverMock = mockk<SerialPortDriver>(relaxed = true)
        val crcService = mockk<MessageCRCServiceImpl>(relaxed = true)
        every { crcService.checkCrc(any()) } returns true
        every { driverMock.communicateAsync(any()) } returns Flux.just(
            0x4D, 0x04, 0x06,
            0x4F, 0x4C,
            0x01, 0xC8.toByte(),
            0x29, 0x36,
            0x00, 0x00)
        val victim = ReadWaterTankStatus(crcService, Schedulers.parallel())
        victim.payloadLogger = NOPCommunicationLogger()

        val result = victim.execute(ReadWaterTankFunctionArgs(driverMock, 77)).block()!!
        val decoded = Json.decodeFromString<WaterTankStatus>(result)

        assertThat(decoded.top.status).isEqualTo(TempStatus.MEDIUM)
        assertThat(decoded.top.temperature).isEqualTo(30.0)
        assertThat(decoded.bottom.status).isEqualTo(TempStatus.UNKNOWN)
        assertThat(decoded.bottom.temperature).isEqualTo(45.6)
    }

    @Test
    fun `response message which failed CRC check will throw CRC check exception`() {
        val driverMock = mockk<SerialPortDriver>(relaxed = true)
        val crcService = mockk<MessageCRCServiceImpl>(relaxed = true)
        every { crcService.checkCrc(any()) } returns false
        every { driverMock.communicateAsync(any()) } returns Flux.just(
            0x4D, 0x04, 0x06,
            0x76, 0xF8.toByte(), 0x27, 0xF1.toByte(), 0x29, 0x36, 0x00, 0x00)
        val victim = ReadWaterTankStatus(crcService, Schedulers.parallel())
        victim.payloadLogger = NOPCommunicationLogger()

        assertThrows(CrcCheckError::class.java) {
            try {
                victim.execute(ReadWaterTankFunctionArgs(driverMock, 77)).block()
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
