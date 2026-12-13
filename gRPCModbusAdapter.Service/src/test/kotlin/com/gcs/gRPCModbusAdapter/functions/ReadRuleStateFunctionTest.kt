package com.gcs.gRPCModbusAdapter.functions

import com.gcs.gRPCModbusAdapter.functions.args.ReadInputRegisterFunctionArgs
import com.gcs.gRPCModbusAdapter.functions.args.RegisterId
import com.gcs.gRPCModbusAdapter.functions.utils.MessageCRCServiceImpl
import com.gcs.gRPCModbusAdapter.functions.utils.NOPCommunicationLogger
import com.gcs.gRPCModbusAdapter.functions.watertank.RuleStateValue
import com.gcs.gRPCModbusAdapter.functions.watertank.WaterTankRuleState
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

internal class ReadRuleStateFunctionTest {

    @Test
    fun `function returns expected name`() {
        val victim = ReadRuleStateFunction(mockk<MessageCRCServiceImpl>(), Schedulers.immediate())
        victim.payloadLogger = NOPCommunicationLogger()

        assertThat(victim.functionName).isEqualTo("ReadRuleState")
    }

    @Test
    fun `valid rule detail response is decoded`() {
        val driverMock = mockk<SerialPortDriver>(relaxed = true)
        val crcService = mockk<MessageCRCServiceImpl>(relaxed = true)
        every { crcService.checkCrc(any()) } returns true
        every { driverMock.communicateAsync(any()) } returns Flux.just(*ruleStateResponse())
        val victim = ReadRuleStateFunction(crcService, Schedulers.parallel())
        victim.payloadLogger = NOPCommunicationLogger()

        val result = victim.execute(ReadInputRegisterFunctionArgs(driverMock, 77, RegisterId.WATER_TANK_RULE_MASKS, 18)).block()!!
        val decoded = Json.decodeFromString<WaterTankRuleState>(result)

        assertThat(decoded.runningRulesMask).isEqualTo(0x0033)
        assertThat(decoded.enabledRulesMask).isEqualTo(0x0073)

        assertThat(decoded.ruleStates).hasSize(8)
        assertThat(decoded.ruleStates.first { it.name == "MIN_TEMPERATURE" }.state).isEqualTo(RuleStateValue.RUNNING)
        assertThat(decoded.ruleStates.first { it.name == "HOT_WATER_BOOST" }.state).isEqualTo(RuleStateValue.DISABLED)
        assertThat(decoded.ruleStates.first { it.name == "LEGIONELLA" }.state).isEqualTo(RuleStateValue.COMPLETED)
        assertThat(decoded.ruleStates.first { it.name == "LOW_TEMPERATURE_BOOST" }.state).isEqualTo(RuleStateValue.TRIPPED)
        assertThat(decoded.ruleStates.first { it.name == "BOILER_CONTROL" }.state).isEqualTo(RuleStateValue.RUNNING)
        assertThat(decoded.ruleStates.first { it.name == "DEBUG_OVERRIDE" }.state).isEqualTo(RuleStateValue.DISABLED)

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
        every { driverMock.communicateAsync(any()) } returns Flux.just(*ruleStateResponse())
        val victim = ReadRuleStateFunction(crcService, Schedulers.parallel())
        victim.payloadLogger = NOPCommunicationLogger()

        assertThrows(CrcCheckError::class.java) {
            try {
                victim.execute(ReadInputRegisterFunctionArgs(driverMock, 77, RegisterId.WATER_TANK_RULE_MASKS, 18)).block()
            } catch (err: Exception) {
                throw err.cause!!
            }
        }
        verify { crcService.calculateCRC(any()) }
        verify { crcService.checkCrc(any()) }
        verify { driverMock.communicateAsync(any()) }
        confirmVerified(crcService, driverMock)
    }

    /**
     * Builds the 41-byte FC 04 reply for input registers 6..23 (the rule API block).
     * reg6 running 0x0033, reg7 enabled 0x0073, regs 8..14 rule states
     * (RUNNING, RUNNING, DISABLED, COMPLETED, TRIPPED, RUNNING, RUNNING), regs 15..23 spare.
     */
    private fun ruleStateResponse(): Array<Byte> {
        val registers = intArrayOf(
            0x00, 0x33,                                   // reg6  running mask
            0x00, 0x73,                                   // reg7  enabled mask
            0x00, 0x02,                                   // reg8  MIN_TEMPERATURE       RUNNING
            0x00, 0x02,                                   // reg9  HIGH_PRODUCTION_YIELD
            0x00, 0x00,                                   // reg10 HOT_WATER_BOOST       DISABLED
            0x00, 0x03,                                   // reg11 LEGIONELLA            COMPLETED
            0x00, 0x04,                                   // reg12 LOW_TEMPERATURE_BOOST TRIPPED
            0x00, 0x02,                                   // reg13 HEAT_PUMP_CONTROL
            0x00, 0x02,                                   // reg14 BOILER_CONTROL        RUNNING
            0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, // reg15..19 spare
            0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00  // reg20..23 spare
        )
        return (byteArrayOf(0x4D, 0x04, 0x24) + registers.map { it.toByte() } + byteArrayOf(0x00, 0x00)).toTypedArray()
    }
}
