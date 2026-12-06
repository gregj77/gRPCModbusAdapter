package com.gcs.gRPCModbusAdapter.functions

import com.gcs.gRPCModbusAdapter.functions.args.WriteTriggerRulesArgs
import com.gcs.gRPCModbusAdapter.functions.utils.MessageCRCServiceImpl
import com.gcs.gRPCModbusAdapter.functions.utils.NOPCommunicationLogger
import com.gcs.gRPCModbusAdapter.functions.watertank.RuleType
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

internal class TriggerWaterTankRulesFunctionTest {

    @Test
    fun `function returns expected name`() {
        val victim = TriggerWaterTankRulesFunction(mockk<MessageCRCServiceImpl>(), Schedulers.immediate())
        victim.payloadLogger = NOPCommunicationLogger()

        assertThat(victim.functionName).isEqualTo("TriggerWaterTankRules")
    }

    @Test
    fun `valid write response returns true and sends the trigger rule command block`() {
        val driverMock = mockk<SerialPortDriver>(relaxed = true)
        val crcService = mockk<MessageCRCServiceImpl>(relaxed = true)
        val requestSlot = slot<ByteArray>()
        every { crcService.checkCrc(any()) } returns true
        every { driverMock.communicateAsync(capture(requestSlot)) } returns Flux.just(
            0x4D, 0x10, 0x03, 0xE8.toByte(), 0x00, 0x03, 0x00, 0x00)
        val victim = TriggerWaterTankRulesFunction(crcService, Schedulers.parallel())
        victim.payloadLogger = NOPCommunicationLogger()

        val result = victim.execute(WriteTriggerRulesArgs(driverMock, 77, listOf(RuleType.LEGIONELLA))).block()

        assertThat(result).isTrue
        assertThat(requestSlot.captured.copyOfRange(0, 13)).containsExactly(
            0x4D.toByte(), 0x10.toByte(), 0x03.toByte(), 0xE8.toByte(), 0x00.toByte(), 0x03.toByte(), 0x06.toByte(),
            0x00.toByte(), 0x03.toByte(), 0x00.toByte(), 0x00.toByte(), 0x00.toByte(), 0x08.toByte())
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
            0x4D, 0x10, 0x03, 0xE8.toByte(), 0x00, 0x03, 0x00, 0x00)
        val victim = TriggerWaterTankRulesFunction(crcService, Schedulers.parallel())
        victim.payloadLogger = NOPCommunicationLogger()

        assertThrows(CrcCheckError::class.java) {
            try {
                victim.execute(WriteTriggerRulesArgs(driverMock, 77, listOf(RuleType.LEGIONELLA))).block()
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
