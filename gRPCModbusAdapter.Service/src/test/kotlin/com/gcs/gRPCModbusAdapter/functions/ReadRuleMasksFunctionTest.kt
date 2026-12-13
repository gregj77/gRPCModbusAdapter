package com.gcs.gRPCModbusAdapter.functions

import com.gcs.gRPCModbusAdapter.functions.args.ReadInputRegisterFunctionArgs
import com.gcs.gRPCModbusAdapter.functions.args.RegisterId
import com.gcs.gRPCModbusAdapter.functions.utils.MessageCRCServiceImpl
import com.gcs.gRPCModbusAdapter.functions.utils.NOPCommunicationLogger
import com.gcs.gRPCModbusAdapter.functions.watertank.RuleStatus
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

internal class ReadRuleMasksFunctionTest {

    @Test
    fun `function returns expected name`() {
        val victim = ReadRuleMasksFunction(mockk<MessageCRCServiceImpl>(), Schedulers.immediate())
        victim.payloadLogger = NOPCommunicationLogger()

        assertThat(victim.functionName).isEqualTo("ReadRuleMasks")
    }

    @Test
    fun `valid response reports running and enabled for every rule`() {
        val driverMock = mockk<SerialPortDriver>(relaxed = true)
        val crcService = mockk<MessageCRCServiceImpl>(relaxed = true)
        every { crcService.checkCrc(any()) } returns true
        every { driverMock.communicateAsync(any()) } returns Flux.just(
            0x4D, 0x04, 0x04,             // addr, FC 04, 4 data bytes (registers 6..7)
            0x00, 0x63,                   // reg6 running mask 0x0063
            0x00, 0x73,                   // reg7 enabled mask 0x0073
            0x00, 0x00)                   // CRC (mocked)
        val victim = ReadRuleMasksFunction(crcService, Schedulers.parallel())
        victim.payloadLogger = NOPCommunicationLogger()

        val result = victim.execute(ReadInputRegisterFunctionArgs(driverMock, 77, RegisterId.WATER_TANK_RULE_MASKS, 2)).block()!!
        val decoded = Json.decodeFromString<List<RuleStatus>>(result)

        assertThat(decoded).containsExactly(
            RuleStatus(1, "MIN_TEMPERATURE", true, true),
            RuleStatus(2, "HIGH_PRODUCTION_YIELD", true, true),
            RuleStatus(4, "HOT_WATER_BOOST", false, false),
            RuleStatus(8, "LEGIONELLA", false, false),
            RuleStatus(16, "LOW_TEMPERATURE_BOOST", false, true),
            RuleStatus(0x20, "HEAT_PUMP_CONTROL", true, true),
            RuleStatus(0x40, "BOILER_CONTROL", true, true),
            RuleStatus(0x80, "DEBUG_OVERRIDE", false, false)
        )
        verify { crcService.calculateCRC(any()) }
        verify { crcService.checkCrc(any()) }
        verify { driverMock.communicateAsync(any()) }
        confirmVerified(crcService, driverMock)
    }

    @Test
    fun `valid response with zero masks reports every rule inactive and disabled`() {
        val driverMock = mockk<SerialPortDriver>(relaxed = true)
        val crcService = mockk<MessageCRCServiceImpl>(relaxed = true)
        every { crcService.checkCrc(any()) } returns true
        every { driverMock.communicateAsync(any()) } returns Flux.just(
            0x4D, 0x04, 0x04, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00)
        val victim = ReadRuleMasksFunction(crcService, Schedulers.parallel())
        victim.payloadLogger = NOPCommunicationLogger()

        val result = victim.execute(ReadInputRegisterFunctionArgs(driverMock, 77, RegisterId.WATER_TANK_RULE_MASKS, 2)).block()!!
        val decoded = Json.decodeFromString<List<RuleStatus>>(result)

        assertThat(decoded).hasSize(8)
        assertThat(decoded).allMatch { it.isActive == false && it.isEnabled == false }
    }

    @Test
    fun `response message which failed CRC check will throw CRC check exception`() {
        val driverMock = mockk<SerialPortDriver>(relaxed = true)
        val crcService = mockk<MessageCRCServiceImpl>(relaxed = true)
        every { crcService.checkCrc(any()) } returns false
        every { driverMock.communicateAsync(any()) } returns Flux.just(
            0x4D, 0x04, 0x04, 0x00, 0x63, 0x00, 0x73, 0x00, 0x00)
        val victim = ReadRuleMasksFunction(crcService, Schedulers.parallel())
        victim.payloadLogger = NOPCommunicationLogger()

        assertThrows(CrcCheckError::class.java) {
            try {
                victim.execute(ReadInputRegisterFunctionArgs(driverMock, 77, RegisterId.WATER_TANK_RULE_MASKS, 2)).block()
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
