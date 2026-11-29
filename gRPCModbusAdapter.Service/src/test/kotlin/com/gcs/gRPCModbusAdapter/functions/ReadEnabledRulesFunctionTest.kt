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

internal class ReadEnabledRulesFunctionTest {

    @Test
    fun `function returns expected name`() {
        val victim = ReadEnabledRulesFunction(mockk<MessageCRCServiceImpl>(), Schedulers.immediate())
        victim.payloadLogger = NOPCommunicationLogger()

        assertThat(victim.functionName).isEqualTo("ReadEnabledRules")
    }

    @Test
    fun `valid response with mask 0x0003 reports enabled rules and null active`() {
        val driverMock = mockk<SerialPortDriver>(relaxed = true)
        val crcService = mockk<MessageCRCServiceImpl>(relaxed = true)
        every { crcService.checkCrc(any()) } returns true
        every { driverMock.communicateAsync(any()) } returns Flux.just(
            0x4D, 0x04, 0x02, 0x00, 0x03, 0x00, 0x00)
        val victim = ReadEnabledRulesFunction(crcService, Schedulers.parallel())
        victim.payloadLogger = NOPCommunicationLogger()

        val result = victim.execute(ReadInputRegisterFunctionArgs(driverMock, 77, RegisterId.WATER_TANK_ENABLED_RULES, 1)).block()!!
        val decoded = Json.decodeFromString<List<RuleStatus>>(result)

        assertThat(decoded).containsExactly(
            RuleStatus(1, "MIN_TEMPERATURE", null, true),
            RuleStatus(2, "HIGH_PRODUCTION_YIELD", null, true),
            RuleStatus(4, "HOT_WATER_BOOST", null, false),
            RuleStatus(8, "LEGIONELLA", null, false),
            RuleStatus(16, "LOW_TEMPERATURE_BOOST", null, false),
            RuleStatus(0x4000, "HEAT_PUMP_CONTROL", null, false),
            RuleStatus(0x8000, "BOILER_CONTROL", null, false)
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
            0x4D, 0x04, 0x02, 0x00, 0x03, 0x00, 0x00)
        val victim = ReadEnabledRulesFunction(crcService, Schedulers.parallel())
        victim.payloadLogger = NOPCommunicationLogger()

        assertThrows(CrcCheckError::class.java) {
            try {
                victim.execute(ReadInputRegisterFunctionArgs(driverMock, 77, RegisterId.WATER_TANK_ENABLED_RULES, 1)).block()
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
