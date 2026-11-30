package com.gcs.gRPCModbusAdapter.functions

import com.gcs.gRPCModbusAdapter.functions.args.ReadHoldingRegisterFunctionArgs
import com.gcs.gRPCModbusAdapter.functions.args.RegisterId
import com.gcs.gRPCModbusAdapter.functions.utils.MessageCRCServiceImpl
import com.gcs.gRPCModbusAdapter.functions.utils.NOPCommunicationLogger
import com.gcs.gRPCModbusAdapter.functions.watertank.HighProdConfig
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

internal class ReadHighProdConfigFunctionTest {

    @Test
    fun `function returns expected name`() {
        val victim = ReadHighProdConfigFunction(mockk<MessageCRCServiceImpl>(), Schedulers.immediate())
        victim.payloadLogger = NOPCommunicationLogger()

        assertThat(victim.functionName).isEqualTo("ReadHighProdConfig")
    }

    @Test
    fun `valid response returns all six fields including negative pv threshold`() {
        val driverMock = mockk<SerialPortDriver>(relaxed = true)
        val crcService = mockk<MessageCRCServiceImpl>(relaxed = true)
        every { crcService.checkCrc(any()) } returns true
        every { driverMock.communicateAsync(any()) } returns Flux.just(
            0x4D, 0x03, 0x0C,
            0x00, 0x3A,
            0x00, 0x1E,
            0x00, 0x05,
            0x00, 0x03,
            0xFD.toByte(), 0x44,
            0x03, 0xE8.toByte(),
            0x00, 0x00)
        val victim = ReadHighProdConfigFunction(crcService, Schedulers.parallel())
        victim.payloadLogger = NOPCommunicationLogger()

        val result = victim.execute(ReadHoldingRegisterFunctionArgs(driverMock, 77, RegisterId.HIGH_PROD_MAX_TANK_TEMP, 6)).block()!!
        val decoded = Json.decodeFromString<HighProdConfig>(result)

        assertThat(decoded).isEqualTo(
            HighProdConfig(
                maxTankTemp = 58,
                minRunTime = 30,
                confirmationTime = 5,
                watchdogTimeout = 3,
                pvThreshold = -700,
                importLimit = 1000
            )
        )
        verify { crcService.calculateCRC(any()) }
        verify { crcService.checkCrc(any()) }
        verify { driverMock.communicateAsync(any()) }
        confirmVerified(crcService, driverMock)
    }

    @Test
    fun `pv threshold is decoded as a signed 16 bit number`() {
        val driverMock = mockk<SerialPortDriver>(relaxed = true)
        val crcService = mockk<MessageCRCServiceImpl>(relaxed = true)
        every { crcService.checkCrc(any()) } returns true
        every { driverMock.communicateAsync(any()) } returns Flux.just(
            0x4D, 0x03, 0x0C,
            0x00, 0x3A, 0x00, 0x1E, 0x00, 0x05, 0x00, 0x03,
            0x80.toByte(), 0x00,
            0x03, 0xE8.toByte(), 0x00, 0x00)
        val victim = ReadHighProdConfigFunction(crcService, Schedulers.parallel())
        victim.payloadLogger = NOPCommunicationLogger()

        val result = victim.execute(ReadHoldingRegisterFunctionArgs(driverMock, 77, RegisterId.HIGH_PROD_MAX_TANK_TEMP, 6)).block()!!
        val decoded = Json.decodeFromString<HighProdConfig>(result)

        assertThat(decoded.pvThreshold).isEqualTo(-32768)
    }

    @Test
    fun `response message which failed CRC check will throw CRC check exception`() {
        val driverMock = mockk<SerialPortDriver>(relaxed = true)
        val crcService = mockk<MessageCRCServiceImpl>(relaxed = true)
        every { crcService.checkCrc(any()) } returns false
        every { driverMock.communicateAsync(any()) } returns Flux.just(
            0x4D, 0x03, 0x0C,
            0x00, 0x3A, 0x00, 0x1E, 0x00, 0x05, 0x00, 0x03,
            0xFD.toByte(), 0x44, 0x03, 0xE8.toByte(), 0x00, 0x00)
        val victim = ReadHighProdConfigFunction(crcService, Schedulers.parallel())
        victim.payloadLogger = NOPCommunicationLogger()

        assertThrows(CrcCheckError::class.java) {
            try {
                victim.execute(ReadHoldingRegisterFunctionArgs(driverMock, 77, RegisterId.HIGH_PROD_MAX_TANK_TEMP, 6)).block()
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
