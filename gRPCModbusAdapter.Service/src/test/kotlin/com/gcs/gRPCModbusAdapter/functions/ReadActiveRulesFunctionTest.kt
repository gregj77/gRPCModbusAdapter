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

internal class ReadActiveRulesFunctionTest {

    @Test
    fun `function returns expected name`() {
        val victim = ReadActiveRulesFunction(mockk<MessageCRCServiceImpl>(), Schedulers.immediate())
        victim.payloadLogger = NOPCommunicationLogger()

        assertThat(victim.functionName).isEqualTo("ReadActiveRules")
    }

    @Test
    fun `valid response with mask 0xC003 reports active rules and null enabled`() {
        val driverMock = mockk<SerialPortDriver>(relaxed = true)
        val crcService = mockk<MessageCRCServiceImpl>(relaxed = true)
        every { crcService.checkCrc(any()) } returns true
        every { driverMock.communicateAsync(any()) } returns Flux.just(
            0x4D, 0x04, 0x02, 0xC0.toByte(), 0x03, 0x00, 0x00)
        val victim = ReadActiveRulesFunction(crcService, Schedulers.parallel())
        victim.payloadLogger = NOPCommunicationLogger()

        val result = victim.execute(ReadInputRegisterFunctionArgs(driverMock, 77, RegisterId.WATER_TANK_ACTIVE_RULES, 1)).block()!!
        val decoded = Json.decodeFromString<List<RuleStatus>>(result)

        assertThat(decoded).containsExactly(
            RuleStatus(1, "MIN_TEMPERATURE", true, null),
            RuleStatus(2, "HIGH_PRODUCTION_YIELD", true, null),
            RuleStatus(4, "HOT_WATER_BOOST", false, null),
            RuleStatus(8, "LEGIONELLA", false, null),
            RuleStatus(16, "LOW_TEMPERATURE_BOOST", false, null),
            RuleStatus(0x4000, "HEAT_PUMP_CONTROL", true, null),
            RuleStatus(0x8000, "BOILER_CONTROL", true, null)
        )
        verify { crcService.calculateCRC(any()) }
        verify { crcService.checkCrc(any()) }
        verify { driverMock.communicateAsync(any()) }
        confirmVerified(crcService, driverMock)
    }

    @Test
    fun `valid response with zero mask reports all rules inactive`() {
        val driverMock = mockk<SerialPortDriver>(relaxed = true)
        val crcService = mockk<MessageCRCServiceImpl>(relaxed = true)
        every { crcService.checkCrc(any()) } returns true
        every { driverMock.communicateAsync(any()) } returns Flux.just(
            0x4D, 0x04, 0x02, 0x00, 0x00, 0x00, 0x00)
        val victim = ReadActiveRulesFunction(crcService, Schedulers.parallel())
        victim.payloadLogger = NOPCommunicationLogger()

        val result = victim.execute(ReadInputRegisterFunctionArgs(driverMock, 77, RegisterId.WATER_TANK_ACTIVE_RULES, 1)).block()!!
        val decoded = Json.decodeFromString<List<RuleStatus>>(result)

        assertThat(decoded).hasSize(7)
        assertThat(decoded).allMatch { it.isActive == false && it.isEnabled == null }
    }

    @Test
    fun `response message which failed CRC check will throw CRC check exception`() {
        val driverMock = mockk<SerialPortDriver>(relaxed = true)
        val crcService = mockk<MessageCRCServiceImpl>(relaxed = true)
        every { crcService.checkCrc(any()) } returns false
        every { driverMock.communicateAsync(any()) } returns Flux.just(
            0x4D, 0x04, 0x02, 0xC0.toByte(), 0x03, 0x00, 0x00)
        val victim = ReadActiveRulesFunction(crcService, Schedulers.parallel())
        victim.payloadLogger = NOPCommunicationLogger()

        assertThrows(CrcCheckError::class.java) {
            try {
                victim.execute(ReadInputRegisterFunctionArgs(driverMock, 77, RegisterId.WATER_TANK_ACTIVE_RULES, 1)).block()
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
