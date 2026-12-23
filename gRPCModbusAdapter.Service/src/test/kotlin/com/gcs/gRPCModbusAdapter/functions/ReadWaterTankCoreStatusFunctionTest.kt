package com.gcs.gRPCModbusAdapter.functions

import com.gcs.gRPCModbusAdapter.functions.args.ReadInputRegisterFunctionArgs
import com.gcs.gRPCModbusAdapter.functions.args.RegisterId
import com.gcs.gRPCModbusAdapter.functions.utils.MessageCRCServiceImpl
import com.gcs.gRPCModbusAdapter.functions.utils.NOPCommunicationLogger
import com.gcs.gRPCModbusAdapter.functions.watertank.TempStatus
import com.gcs.gRPCModbusAdapter.functions.watertank.WaterTankCoreStatus
import com.gcs.gRPCModbusAdapter.serialPort.FakeCrcFreeDriver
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

internal class ReadWaterTankCoreStatusFunctionTest {

    @Test
    fun `function returns expected name`() {
        val victim = ReadWaterTankCoreStatusFunction(mockk<MessageCRCServiceImpl>(), Schedulers.immediate())
        victim.payloadLogger = NOPCommunicationLogger()

        assertThat(victim.functionName).isEqualTo("ReadWaterTankCoreStatus")
    }

    @Test
    fun `valid core response is decoded`() {
        val driverMock = mockk<SerialPortDriver>(relaxed = true)
        val crcService = mockk<MessageCRCServiceImpl>(relaxed = true)
        every { crcService.checkCrc(any()) } returns true
        every { driverMock.communicateAsync(any()) } returns Flux.just(*coreResponse())
        val victim = ReadWaterTankCoreStatusFunction(crcService, Schedulers.parallel())
        victim.payloadLogger = NOPCommunicationLogger()

        val result = victim.execute(ReadInputRegisterFunctionArgs(driverMock, 77, RegisterId.WATER_TANK_AGGREGATED_STATUS, 6)).block()!!
        val decoded = Json.decodeFromString<WaterTankCoreStatus>(result)

        assertThat(decoded.top.temperature).isEqualTo(21.3)
        assertThat(decoded.top.status).isEqualTo(TempStatus.LOW)
        assertThat(decoded.bottom.temperature).isEqualTo(19.8)
        assertThat(decoded.bottom.status).isEqualTo(TempStatus.LOW)
        assertThat(decoded.heatPump.relayOn).isTrue
        assertThat(decoded.heatPump.requestCount).isEqualTo(2)
        assertThat(decoded.boiler.setpoint).isEqualTo(90)
        assertThat(decoded.boiler.givenToBoiler).isEqualTo(90)
        assertThat(decoded.heatingProgress).isEqualTo(45)
        verify { crcService.calculateCRC(any()) }
        verify { crcService.checkCrc(any()) }
        verify { driverMock.communicateAsync(any()) }
        confirmVerified(crcService, driverMock)
    }

    @Test
    fun `safety stop progress is decoded as minus one`() {
        val driverMock = mockk<SerialPortDriver>(relaxed = true)
        val crcService = mockk<MessageCRCServiceImpl>(relaxed = true)
        every { crcService.checkCrc(any()) } returns true
        every { driverMock.communicateAsync(any()) } returns Flux.just(*coreResponse(progress = 0xFFFF))
        val victim = ReadWaterTankCoreStatusFunction(crcService, Schedulers.parallel())
        victim.payloadLogger = NOPCommunicationLogger()

        val result = victim.execute(ReadInputRegisterFunctionArgs(driverMock, 77, RegisterId.WATER_TANK_AGGREGATED_STATUS, 6)).block()!!
        val decoded = Json.decodeFromString<WaterTankCoreStatus>(result)

        assertThat(decoded.heatingProgress).isEqualTo(-1)
    }

    @Test
    fun `response message which failed CRC check will throw CRC check exception`() {
        val driverMock = mockk<SerialPortDriver>(relaxed = true)
        val crcService = mockk<MessageCRCServiceImpl>(relaxed = true)
        every { crcService.checkCrc(any()) } returns false
        every { driverMock.communicateAsync(any()) } returns Flux.just(*coreResponse())
        val victim = ReadWaterTankCoreStatusFunction(crcService, Schedulers.parallel())
        victim.payloadLogger = NOPCommunicationLogger()

        assertThrows(CrcCheckError::class.java) {
            try {
                victim.execute(ReadInputRegisterFunctionArgs(driverMock, 77, RegisterId.WATER_TANK_AGGREGATED_STATUS, 6)).block()
            } catch (err: Exception) {
                throw err.cause!!
            }
        }
        verify { crcService.calculateCRC(any()) }
        verify { crcService.checkCrc(any()) }
        verify { driverMock.communicateAsync(any()) }
        confirmVerified(crcService, driverMock)
    }

    @Test
    fun `response from a crc-free transport is accepted without a crc check`() {
        // A CrcFreeTransport (Modbus TCP) response carries no CRC; the CRC check must not
        // even be consulted, so a crcService that would fail the check must not matter.
        val driver = FakeCrcFreeDriver(coreResponse().toList())
        val crcService = mockk<MessageCRCServiceImpl>(relaxed = true)
        every { crcService.checkCrc(any()) } returns false
        val victim = ReadWaterTankCoreStatusFunction(crcService, Schedulers.parallel())
        victim.payloadLogger = NOPCommunicationLogger()

        val result = victim.execute(ReadInputRegisterFunctionArgs(driver, 77, RegisterId.WATER_TANK_AGGREGATED_STATUS, 6)).block()!!
        val decoded = Json.decodeFromString<WaterTankCoreStatus>(result)

        assertThat(decoded.top.temperature).isEqualTo(21.3)
        assertThat(decoded.heatPump.relayOn).isTrue

        verify { crcService.calculateCRC(any()) }
        verify(exactly = 0) { crcService.checkCrc(any()) }
    }

    /**
     * Builds the 17-byte FC 04 reply for input registers 0..5.
     * reg0 top (21.3 LOW), reg1 bottom (19.8 LOW), reg2 relay ON, reg3 boiler 90/90,
     * reg4 heating progress, reg5 heat-pump request count 2.
     */
    private fun coreResponse(progress: Int = 0x002D): Array<Byte> {
        val registers = intArrayOf(
            0x27, 0xE5,                                   // reg0 top
            0x27, 0xD6,                                   // reg1 bottom
            0x00, 0x01,                                   // reg2 relay ON
            0x5A, 0x5A,                                   // reg3 boiler setpoint 90 / given 90
            (progress shr 8) and 0xFF, progress and 0xFF, // reg4 heating progress
            0x00, 0x02                                    // reg5 heat-pump request count
        )
        return (byteArrayOf(0x4D, 0x04, 0x0C) + registers.map { it.toByte() } + byteArrayOf(0x00, 0x00)).toTypedArray()
    }
}
