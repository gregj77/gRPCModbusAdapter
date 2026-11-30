package com.gcs.gRPCModbusAdapter.functions

import com.gcs.gRPCModbusAdapter.functions.args.ReadHoldingRegisterFunctionArgs
import com.gcs.gRPCModbusAdapter.functions.args.RegisterId
import com.gcs.gRPCModbusAdapter.functions.utils.MessageCRCServiceImpl
import com.gcs.gRPCModbusAdapter.functions.utils.NOPCommunicationLogger
import com.gcs.gRPCModbusAdapter.functions.watertank.DisplayConfig
import com.gcs.gRPCModbusAdapter.functions.watertank.DisplayThresholds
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

internal class ReadDisplayConfigFunctionTest {

    @Test
    fun `function returns expected name`() {
        val victim = ReadDisplayConfigFunction(mockk<MessageCRCServiceImpl>(), Schedulers.immediate())
        victim.payloadLogger = NOPCommunicationLogger()

        assertThat(victim.functionName).isEqualTo("ReadDisplayConfig")
    }

    @Test
    fun `valid response returns DisplayConfig with top and bottom thresholds`() {
        val driverMock = mockk<SerialPortDriver>(relaxed = true)
        val crcService = mockk<MessageCRCServiceImpl>(relaxed = true)
        every { crcService.checkCrc(any()) } returns true
        every { driverMock.communicateAsync(any()) } returns Flux.just(
            0x4D, 0x03, 0x08,
            0x00, 0x23,
            0x00, 0x37,
            0x00, 0x19,
            0x00, 0x23,
            0x00, 0x00)
        val victim = ReadDisplayConfigFunction(crcService, Schedulers.parallel())
        victim.payloadLogger = NOPCommunicationLogger()

        val result = victim.execute(ReadHoldingRegisterFunctionArgs(driverMock, 77, RegisterId.DISPLAY_TOP_COLD_MEDIUM, 4)).block()!!
        val decoded = Json.decodeFromString<DisplayConfig>(result)

        assertThat(decoded).isEqualTo(
            DisplayConfig(
                top = DisplayThresholds(coldMedium = 35, mediumHigh = 55),
                bottom = DisplayThresholds(coldMedium = 25, mediumHigh = 35)
            )
        )
        verify { crcService.calculateCRC(any()) }
        verify { crcService.checkCrc(any()) }
        verify { driverMock.communicateAsync(any()) }
        confirmVerified(crcService, driverMock)
    }

    @Test
    fun `response message which failed CRC check will throw CRC check exception`() {
        val driverMock = mockk<SerialPortDriver>(relaxed = true)
        val crcService = mockk<MessageCRCServiceImpl>(relaxed = true)
        every { crcService.checkCrc(any()) } returns false
        every { driverMock.communicateAsync(any()) } returns Flux.just(
            0x4D, 0x03, 0x08,
            0x00, 0x23, 0x00, 0x37, 0x00, 0x19, 0x00, 0x23, 0x00, 0x00)
        val victim = ReadDisplayConfigFunction(crcService, Schedulers.parallel())
        victim.payloadLogger = NOPCommunicationLogger()

        assertThrows(CrcCheckError::class.java) {
            try {
                victim.execute(ReadHoldingRegisterFunctionArgs(driverMock, 77, RegisterId.DISPLAY_TOP_COLD_MEDIUM, 4)).block()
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
