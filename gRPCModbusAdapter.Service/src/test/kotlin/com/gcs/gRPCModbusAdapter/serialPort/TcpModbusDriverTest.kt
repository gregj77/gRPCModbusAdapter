package com.gcs.gRPCModbusAdapter.serialPort

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import reactor.core.scheduler.Schedulers
import reactor.test.StepVerifier
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.Socket
import java.time.Duration

/**
 * A [Socket] backed by in-memory streams, so the driver can be exercised without a real
 * TCP connection. Every method the driver touches is overridden, so the (unconnected)
 * super-constructor is never used.
 */
private class FakeSocket(private val inStream: InputStream, private val outStream: OutputStream) : Socket() {
    override fun getInputStream(): InputStream = inStream
    override fun getOutputStream(): OutputStream = outStream
    override fun isConnected(): Boolean = true
    override fun isClosed(): Boolean = false
    override fun close() {}
    override fun setTcpNoDelay(on: Boolean) {}
    override fun setSoTimeout(timeout: Int) {}
}

internal class TcpModbusDriverTest {

    private fun bytes(vararg values: Int): List<Byte> = values.map { it.toByte() }

    @Test
    fun `an rtu request is bridged to a modbus tcp frame and the response back to rtu`() {
        // Server reply for "read input registers 0..5": MBAP (unit 77) + FC04 + 12 data bytes.
        val serverResponse = ByteArrayInputStream(bytes(
            0x00, 0x01, 0x00, 0x00, 0x00, 0x0F, 0x4D,        // MBAP, length = 15 (unit + fc + byte count + 12)
            0x04, 0x0C,                                      // fc 04, 12 data bytes
            0x76, 0xF8, 0x27, 0xF1, 0x00, 0x01, 0x5A, 0x5A, 0x00, 0x32, 0x00, 0x02).toByteArray())
        val out = ByteArrayOutputStream()
        val socket = FakeSocket(serverResponse, out)

        val victim = TcpModbusDriver(
            name = "WaterTank",
            host = "127.0.0.1",
            port = 502,
            connectTimeoutMillis = 1_000,
            responseTimeoutMillis = 2_000,
            scheduler = Schedulers.single(),
            socketFactory = { _, _, _ -> socket })

        assertThat(victim.isRunning).isTrue

        // RTU request frame: slave 77, FC04, start 0, 6 registers, 2 (arbitrary) CRC bytes.
        val rtuRequest = bytes(0x4D, 0x04, 0x00, 0x00, 0x00, 0x06, 0x00, 0x00).toByteArray()
        val response = victim.communicateAsync(rtuRequest).collectList().block(Duration.ofSeconds(5))!!

        // Sent frame: MBAP (transaction 1, protocol 0, length 6, unit 77) + the PDU.
        assertThat(out.toByteArray().toList()).isEqualTo(
            bytes(0x00, 0x01, 0x00, 0x00, 0x00, 0x06, 0x4D,
                  0x04, 0x00, 0x00, 0x00, 0x06))

        // Returned frame: unit id + PDU + 2 placeholder CRC bytes (no CRC to check over TCP).
        assertThat(response).isEqualTo(bytes(
            0x4D, 0x04, 0x0C,
            0x76, 0xF8, 0x27, 0xF1, 0x00, 0x01, 0x5A, 0x5A, 0x00, 0x32, 0x00, 0x02,
            0x00, 0x00))

        victim.dispose()
    }

    @Test
    fun `a write request is bridged to a modbus tcp write frame`() {
        // Server reply for an FC16 write echoes the header and the addressed range.
        val serverResponse = ByteArrayInputStream(bytes(
            0x00, 0x01, 0x00, 0x00, 0x00, 0x06, 0x4D,
            0x10, 0x03, 0xE8, 0x00, 0x03).toByteArray())
        val out = ByteArrayOutputStream()
        val socket = FakeSocket(serverResponse, out)

        val victim = TcpModbusDriver(
            name = "WaterTank",
            host = "127.0.0.1",
            port = 502,
            connectTimeoutMillis = 1_000,
            responseTimeoutMillis = 2_000,
            scheduler = Schedulers.single(),
            socketFactory = { _, _, _ -> socket })

        // RTU FC16: slave 77, write 3 registers from 1000, byte count 6, payload, 2 CRC bytes.
        val rtuRequest = bytes(
            0x4D, 0x10, 0x03, 0xE8, 0x00, 0x03, 0x06,
            0x00, 0x01, 0x00, 0x00, 0x00, 0x73, 0x00, 0x00).toByteArray()
        val response = victim.communicateAsync(rtuRequest).collectList().block(Duration.ofSeconds(5))!!

        // MBAP length = 13 (unit + 12-byte PDU); the whole FC16 PDU is carried through unchanged.
        assertThat(out.toByteArray().toList()).isEqualTo(bytes(
            0x00, 0x01, 0x00, 0x00, 0x00, 0x0D, 0x4D,
            0x10, 0x03, 0xE8, 0x00, 0x03, 0x06, 0x00, 0x01, 0x00, 0x00, 0x00, 0x73))

        assertThat(response).isEqualTo(bytes(0x4D, 0x10, 0x03, 0xE8, 0x00, 0x03, 0x00, 0x00))

        victim.dispose()
    }

    @Test
    fun `a modbus exception response surfaces as an error`() {
        // MBAP + FC (0x10 | 0x80) + exception code 0x02.
        val serverResponse = ByteArrayInputStream(bytes(
            0x00, 0x01, 0x00, 0x00, 0x00, 0x03, 0x4D,
            0x90, 0x02).toByteArray())
        val socket = FakeSocket(serverResponse, ByteArrayOutputStream())

        val victim = TcpModbusDriver(
            name = "WaterTank",
            host = "127.0.0.1",
            port = 502,
            connectTimeoutMillis = 1_000,
            responseTimeoutMillis = 2_000,
            scheduler = Schedulers.single(),
            socketFactory = { _, _, _ -> socket })

        val rtuRequest = bytes(
            0x4D, 0x10, 0x03, 0xE8, 0x00, 0x03, 0x06,
            0x00, 0x01, 0x00, 0x00, 0x00, 0x73, 0x00, 0x00).toByteArray()

        StepVerifier.create(victim.communicateAsync(rtuRequest))
            .expectError(ModbusTcpException::class.java)
            .verify(Duration.ofSeconds(5))

        victim.dispose()
    }
}

