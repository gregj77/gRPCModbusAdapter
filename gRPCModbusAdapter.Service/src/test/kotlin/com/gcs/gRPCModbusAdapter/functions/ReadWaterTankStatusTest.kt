package com.gcs.gRPCModbusAdapter.functions

import com.gcs.gRPCModbusAdapter.functions.args.ReadWaterTankFunctionArgs
import com.gcs.gRPCModbusAdapter.functions.utils.MessageCRCServiceImpl
import com.gcs.gRPCModbusAdapter.functions.utils.NOPCommunicationLogger
import com.gcs.gRPCModbusAdapter.functions.watertank.RuleStateValue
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
    fun `valid full input bank response is decoded`() {
        val driverMock = mockk<SerialPortDriver>(relaxed = true)
        val crcService = mockk<MessageCRCServiceImpl>(relaxed = true)
        every { crcService.checkCrc(any()) } returns true
        every { driverMock.communicateAsync(any()) } returns Flux.just(*statusResponse())
        val victim = ReadWaterTankStatus(crcService, Schedulers.parallel())
        victim.payloadLogger = NOPCommunicationLogger()

        val result = victim.execute(ReadWaterTankFunctionArgs(driverMock, 77)).block()!!
        val decoded = Json.decodeFromString<WaterTankStatus>(result)

        assertThat(decoded.top.temperature).isEqualTo(45.6)
        assertThat(decoded.top.status).isEqualTo(TempStatus.HIGH)
        assertThat(decoded.bottom.temperature).isEqualTo(22.5)
        assertThat(decoded.bottom.status).isEqualTo(TempStatus.LOW)

        assertThat(decoded.boiler.setpoint).isEqualTo(65)
        assertThat(decoded.boiler.givenToBoiler).isEqualTo(46)

        assertThat(decoded.heatPump.relayOn).isTrue
        assertThat(decoded.heatPump.requestCount).isEqualTo(1)

        assertThat(decoded.heatingProgress).isEqualTo(45)
        assertThat(decoded.runningRulesMask).isEqualTo(0x0003)
        assertThat(decoded.enabledRulesMask).isEqualTo(0x007B)
        assertThat(decoded.configOverrideMask).isEqualTo(0L)
        assertThat(decoded.configWriteAccepted).isTrue
        assertThat(decoded.rejectedCommandId).isEqualTo(0)

        assertThat(decoded.ruleStates).hasSize(7)
        assertThat(decoded.ruleStates.first { it.name == "MIN_TEMPERATURE" }.state).isEqualTo(RuleStateValue.RUNNING)
        assertThat(decoded.ruleStates.first { it.name == "HIGH_PRODUCTION_YIELD" }.state).isEqualTo(RuleStateValue.RUNNING)
        assertThat(decoded.ruleStates.first { it.name == "HOT_WATER_BOOST" }.state).isEqualTo(RuleStateValue.DISABLED)
        assertThat(decoded.ruleStates.first { it.name == "LEGIONELLA" }.state).isEqualTo(RuleStateValue.COMPLETED)
        assertThat(decoded.ruleStates.first { it.name == "LOW_TEMPERATURE_BOOST" }.state).isEqualTo(RuleStateValue.TRIPPED)
        assertThat(decoded.ruleStates.first { it.name == "HEAT_PUMP_CONTROL" }.state).isEqualTo(RuleStateValue.RUNNING)
        assertThat(decoded.ruleStates.first { it.name == "BOILER_CONTROL" }.state).isEqualTo(RuleStateValue.RUNNING)

        verify { crcService.calculateCRC(any()) }
        verify { crcService.checkCrc(any()) }
        verify { driverMock.communicateAsync(any()) }
        confirmVerified(crcService, driverMock)
    }

    @Test
    fun `sensor error and safety stop progress are decoded`() {
        val driverMock = mockk<SerialPortDriver>(relaxed = true)
        val crcService = mockk<MessageCRCServiceImpl>(relaxed = true)
        every { crcService.checkCrc(any()) } returns true
        every { driverMock.communicateAsync(any()) } returns Flux.just(*statusResponse(progress = 0xFFFF, topRegister = 0xC350))
        val victim = ReadWaterTankStatus(crcService, Schedulers.parallel())
        victim.payloadLogger = NOPCommunicationLogger()

        val result = victim.execute(ReadWaterTankFunctionArgs(driverMock, 77)).block()!!
        val decoded = Json.decodeFromString<WaterTankStatus>(result)

        assertThat(decoded.top.status).isEqualTo(TempStatus.ERROR)
        assertThat(decoded.top.temperature).isEqualTo(0.0)
        assertThat(decoded.heatingProgress).isEqualTo(-1)
    }

    @Test
    fun `response message which failed CRC check will throw CRC check exception`() {
        val driverMock = mockk<SerialPortDriver>(relaxed = true)
        val crcService = mockk<MessageCRCServiceImpl>(relaxed = true)
        every { crcService.checkCrc(any()) } returns false
        every { driverMock.communicateAsync(any()) } returns Flux.just(*statusResponse())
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

    /**
     * Builds the 61-byte FC 04 reply for input registers 0..27.
     * reg0 top (status 3 = HIGH, 45.6 C), reg1 bottom (status 1 = LOW, 22.5 C),
     * reg2 relay ON, reg3 boiler setpoint 65 / given 46, reg4 running 0x0003,
     * reg5 progress, reg6 request count 1, reg7 enabled 0x007B, regs 10..16 rule states.
     */
    private fun statusResponse(progress: Int = 0x002D, topRegister: Int = 0x76F8): Array<Byte> {
        val registers = intArrayOf(
            (topRegister shr 8) and 0xFF, topRegister and 0xFF,   // reg0 top
            0x27, 0xF1,                                           // reg1 bottom
            0x00, 0x01,                                           // reg2 relay ON
            0x41, 0x2E,                                           // reg3 boiler setpoint 65 / given 46
            0x00, 0x03,                                           // reg4 running mask
            (progress shr 8) and 0xFF, progress and 0xFF,         // reg5 progress
            0x00, 0x01,                                           // reg6 heat pump request count
            0x00, 0x7B,                                           // reg7 enabled mask
            0x00, 0x00,                                           // reg8 config override low
            0x00, 0x00,                                           // reg9 config write status (accepted)
            0x00, 0x02, 0x00, 0x02, 0x00, 0x00, 0x00, 0x03,       // reg10..13
            0x00, 0x04, 0x00, 0x02, 0x00, 0x02,                   // reg14..16
            0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, // reg17..21
            0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, // reg22..25
            0x00, 0x00,                                           // reg26 rejected command
            0x00, 0x00                                            // reg27 config override high
        )
        return (byteArrayOf(0x4D, 0x04, 0x38) + registers.map { it.toByte() } + byteArrayOf(0x00, 0x00)).toTypedArray()
    }
}
