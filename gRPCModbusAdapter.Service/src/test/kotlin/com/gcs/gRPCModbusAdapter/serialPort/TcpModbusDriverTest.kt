package com.gcs.gRPCModbusAdapter.serialPort

import ch.qos.logback.classic.Level
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.slf4j.LoggerFactory
import org.springframework.boot.actuate.health.Status
import reactor.core.scheduler.Scheduler
import reactor.core.scheduler.Schedulers
import reactor.test.StepVerifier
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.ConnectException
import java.net.ServerSocket
import java.net.Socket
import java.time.Duration

/**
 * A [Socket] backed by in-memory streams, so the driver can be exercised without a real
 * TCP connection. Every method the driver touches is overridden, so the (unconnected)
 * super-constructor is never used.
 *
 * [closed] can be flipped by a test (or by [close]) to exercise the driver's
 * reconnect/health paths.
 */
private class FakeSocket(
    private val inStream: InputStream,
    private val outStream: OutputStream,
    private val failOnClose: Boolean = false,
) : Socket() {

    var closed = false

    /** Flipped by tests to simulate a socket that is no longer connected (but not closed). */
    var connected = true

    override fun getInputStream(): InputStream = inStream
    override fun getOutputStream(): OutputStream = outStream
    override fun isConnected(): Boolean = connected
    override fun isClosed(): Boolean = closed
    override fun close() {
        if (failOnClose) {
            throw IOException("simulated close failure")
        }
        closed = true
    }
    override fun setTcpNoDelay(on: Boolean) {}
    override fun setSoTimeout(timeout: Int) {}
}

internal class TcpModbusDriverTest {

    private val schedulers = mutableListOf<Scheduler>()
    private val drivers = mutableListOf<TcpModbusDriver>()

    @AfterEach
    fun tearDown() {
        drivers.forEach { it.dispose() }
        schedulers.forEach { it.dispose() }
    }

    /** Every driver gets its own daemon scheduler, so a failed link never blocks the JVM exit. */
    private fun newScheduler(): Scheduler =
        Schedulers.newSingle("tcp-driver-test", true).also { schedulers.add(it) }

    private fun bytes(vararg values: Int): List<Byte> = values.map { it.toByte() }

    private fun emptySocket() = FakeSocket(ByteArrayInputStream(ByteArray(0)), ByteArrayOutputStream())

    /** A socket that answers with fixed bytes and swallows everything written to it. */
    private fun socketAnswering(response: List<Byte>) =
        FakeSocket(ByteArrayInputStream(response.toByteArray()), ByteArrayOutputStream())

    /** A driver talking to an in-memory socket, so no real connection is opened. */
    private fun driverOn(socket: Socket, host: String = "127.0.0.1", port: Int = 502): TcpModbusDriver =
        TcpModbusDriver(
            name = "WaterTank",
            host = host,
            port = port,
            connectTimeoutMillis = 1_000,
            responseTimeoutMillis = 2_000,
            scheduler = newScheduler(),
            socketFactory = { _, _, _ -> socket })
            .also { drivers.add(it) }

    /** A driver whose link can never be established, so it stays out of service. */
    private fun disconnectedDriver(port: Int = 1): TcpModbusDriver =
        TcpModbusDriver(
            name = "WaterTank",
            host = "127.0.0.1",
            port = port,
            connectTimeoutMillis = 250,
            responseTimeoutMillis = 250,
            scheduler = newScheduler(),
            socketFactory = { _, _, _ -> throw ConnectException("connection refused (test)") })
            .also { drivers.add(it) }

    /** RTU request frame: slave 77, FC04, start 0, 6 registers, 2 (arbitrary) CRC bytes. */
    private val rtuRequest = bytes(0x4D, 0x04, 0x00, 0x00, 0x00, 0x06, 0x00, 0x00).toByteArray()

    /** An RTU FC16 write frame: slave 77, write 3 registers from 1000, 6 payload bytes, 2 CRC bytes. */
    private val rtuWrite = bytes(
        0x4D, 0x10, 0x03, 0xE8, 0x00, 0x03, 0x06,
        0x00, 0x01, 0x00, 0x00, 0x00, 0x73, 0x00, 0x00).toByteArray()

    /** Server reply for "read input registers 0..5": MBAP (unit 77) + FC04 + 12 data bytes. */
    private fun readResponseFor(transaction: Int) = bytes(
        (transaction shr 8) and 0xFF, transaction and 0xFF, 0x00, 0x00, 0x00, 0x0F, 0x4D,
        0x04, 0x0C, 0x76, 0xF8, 0x27, 0xF1, 0x00, 0x01, 0x5A, 0x5A, 0x00, 0x32, 0x00, 0x02)

    // ── framing ───────────────────────────────────────────────────────────

    @Test
    fun `an rtu request is bridged to a modbus tcp frame and the response back to rtu`() {
        val out = ByteArrayOutputStream()
        val socket = FakeSocket(ByteArrayInputStream(readResponseFor(1).toByteArray()), out)

        val victim = driverOn(socket)
        assertThat(victim.isRunning).isTrue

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
    }

    @Test
    fun `a write request is bridged to a modbus tcp write frame`() {
        // Server reply for an FC16 write echoes the header and the addressed range.
        val out = ByteArrayOutputStream()
        val socket = FakeSocket(
            ByteArrayInputStream(bytes(
                0x00, 0x01, 0x00, 0x00, 0x00, 0x06, 0x4D,
                0x10, 0x03, 0xE8, 0x00, 0x03).toByteArray()),
            out)

        val victim = driverOn(socket)
        val response = victim.communicateAsync(rtuWrite).collectList().block(Duration.ofSeconds(5))!!

        // MBAP length = 13 (unit + 12-byte PDU); the whole FC16 PDU is carried through unchanged.
        assertThat(out.toByteArray().toList()).isEqualTo(bytes(
            0x00, 0x01, 0x00, 0x00, 0x00, 0x0D, 0x4D,
            0x10, 0x03, 0xE8, 0x00, 0x03, 0x06, 0x00, 0x01, 0x00, 0x00, 0x00, 0x73))

        assertThat(response).isEqualTo(bytes(0x4D, 0x10, 0x03, 0xE8, 0x00, 0x03, 0x00, 0x00))
    }

    @Test
    fun `a modbus exception response surfaces as an error`() {
        // MBAP + FC (0x10 | 0x80) + exception code 0x02.
        val socket = FakeSocket(
            ByteArrayInputStream(bytes(
                0x00, 0x01, 0x00, 0x00, 0x00, 0x03, 0x4D,
                0x90, 0x02).toByteArray()),
            ByteArrayOutputStream())

        val victim = driverOn(socket)

        StepVerifier.create(victim.communicateAsync(rtuWrite))
            .expectErrorMatches { it is ModbusTcpException && it.message!!.contains("code 0x02") }
            .verify(Duration.ofSeconds(5))
    }

    @Test
    fun `an exception response without an exception code is reported with code 0`() {
        // MBAP + a single PDU byte (FC 0x90) - no room for an exception code.
        val socket = FakeSocket(
            ByteArrayInputStream(bytes(
                0x00, 0x01, 0x00, 0x00, 0x00, 0x02, 0x4D,
                0x90).toByteArray()),
            ByteArrayOutputStream())

        val victim = driverOn(socket)

        StepVerifier.create(victim.communicateAsync(rtuWrite))
            .expectErrorMatches { it is ModbusTcpException && it.message!!.contains("code 0x00") }
            .verify(Duration.ofSeconds(5))
    }

    // ── MBAP validation ───────────────────────────────────────────────────

    @Test
    fun `a non-modbus mbap protocol id is rejected`() {
        val victim = driverOn(socketAnswering(bytes(
            0x00, 0x01, 0x00, 0x01, 0x00, 0x06, 0x4D)))

        StepVerifier.create(victim.communicateAsync(rtuRequest))
            .expectErrorMatches { it is IOException && it.message!!.contains("invalid MBAP protocol id 1") }
            .verify(Duration.ofSeconds(5))
    }

    @Test
    fun `a transaction id that does not match the request is rejected`() {
        val victim = driverOn(socketAnswering(bytes(
            0x00, 0x09, 0x00, 0x00, 0x00, 0x06, 0x4D)))

        StepVerifier.create(victim.communicateAsync(rtuRequest))
            .expectErrorMatches { it is IOException && it.message!!.contains("transaction id mismatch: expected 1, got 9") }
            .verify(Duration.ofSeconds(5))
    }

    @Test
    fun `an mbap length shorter than the unit id is rejected`() {
        val victim = driverOn(socketAnswering(bytes(
            0x00, 0x01, 0x00, 0x00, 0x00, 0x01, 0x4D)))

        StepVerifier.create(victim.communicateAsync(rtuRequest))
            .expectErrorMatches { it is IOException && it.message!!.contains("invalid MBAP length 1") }
            .verify(Duration.ofSeconds(5))
    }

    @Test
    fun `a response stream closed before the mbap header is complete is rejected`() {
        val victim = driverOn(emptySocket())

        StepVerifier.create(victim.communicateAsync(rtuRequest))
            .expectErrorMatches { it is IOException && it.message!!.contains("connection closed after 0 of 7 bytes") }
            .verify(Duration.ofSeconds(5))

        // The failed exchange dropped the socket, so the driver reports itself out of service.
        val health = victim.health()
        assertThat(health.status).isEqualTo(Status.OUT_OF_SERVICE)
        assertThat(health.details["status"]).isEqualTo("socket not open")

        // The next attempt opens the link from scratch (the socket was null).
        StepVerifier.create(victim.communicateAsync(rtuRequest))
            .expectErrorMatches { it is IOException && it.message!!.contains("connection closed") }
            .verify(Duration.ofSeconds(5))
        assertThat(victim.isRunning).isTrue
    }

    @Test
    fun `a frame too short to carry a pdu is rejected`() {
        val victim = driverOn(emptySocket())

        StepVerifier.create(victim.communicateAsync(bytes(0x4D, 0x04, 0x00).toByteArray()))
            .expectErrorMatches { it is IOException && it.message!!.contains("frame too short") }
            .verify(Duration.ofSeconds(5))
    }

    // ── link lifecycle ────────────────────────────────────────────────────

    @Test
    fun `a request reconnects when the socket is no longer connected`() {
        val sockets = listOf(
            FakeSocket(ByteArrayInputStream(readResponseFor(1).toByteArray()), ByteArrayOutputStream()),
            FakeSocket(ByteArrayInputStream(readResponseFor(2).toByteArray()), ByteArrayOutputStream()))
        var created = 0
        val victim = TcpModbusDriver(
            name = "WaterTank",
            host = "127.0.0.1",
            port = 502,
            connectTimeoutMillis = 1_000,
            responseTimeoutMillis = 2_000,
            scheduler = newScheduler(),
            socketFactory = { _, _, _ -> sockets[created++] })
            .also { drivers.add(it) }

        assertThat(victim.communicateAsync(rtuRequest).collectList().block(Duration.ofSeconds(5))).isNotNull

        // Still open, but the socket lost its connection: the driver must open a fresh one.
        sockets[0].connected = false
        assertThat(victim.communicateAsync(rtuRequest).collectList().block(Duration.ofSeconds(5))).isNotNull

        assertThat(created).isEqualTo(2)
    }

    @Test
    fun `the driver logs the traffic when debug and trace are enabled`() {
        val logger = LoggerFactory.getLogger(TcpModbusDriver::class.java) as ch.qos.logback.classic.Logger
        val originalLevel = logger.level
        val sockets = mutableListOf<FakeSocket>()
        val victim = TcpModbusDriver(
            name = "WaterTank",
            host = "127.0.0.1",
            port = 502,
            connectTimeoutMillis = 1_000,
            responseTimeoutMillis = 2_000,
            scheduler = newScheduler(),
            socketFactory = { _, _, _ ->
                FakeSocket(ByteArrayInputStream(readResponseFor(sockets.size + 1).toByteArray()), ByteArrayOutputStream())
                    .also { sockets.add(it) }
            })
            .also { drivers.add(it) }

        logger.level = Level.TRACE
        try {
            assertThat(victim.communicateAsync(rtuRequest).collectList().block(Duration.ofSeconds(5))).isNotNull

            // Force the reconnect branch so the "reconnecting" debug entry is exercised too.
            sockets[0].closed = true
            assertThat(victim.communicateAsync(rtuRequest).collectList().block(Duration.ofSeconds(5))).isNotNull
        } finally {
            logger.level = originalLevel
        }

        assertThat(sockets).hasSize(2)
    }

    @Test
    fun `a command is rejected while the link is not initialized`() {
        val victim = disconnectedDriver()

        assertThat(victim.isRunning).isFalse
        StepVerifier.create(victim.communicateAsync(rtuRequest))
            .expectErrorMatches { it is IllegalStateException && it.message!!.contains("link not initialized") }
            .verify(Duration.ofSeconds(5))
    }

    @Test
    fun `a request reconnects on a fresh socket when the previous one was closed`() {
        val sockets = listOf(
            FakeSocket(ByteArrayInputStream(readResponseFor(1).toByteArray()), ByteArrayOutputStream()),
            FakeSocket(ByteArrayInputStream(readResponseFor(2).toByteArray()), ByteArrayOutputStream()))
        var created = 0
        val victim = TcpModbusDriver(
            name = "WaterTank",
            host = "127.0.0.1",
            port = 502,
            connectTimeoutMillis = 1_000,
            responseTimeoutMillis = 2_000,
            scheduler = newScheduler(),
            socketFactory = { _, _, _ -> sockets[created++] })
            .also { drivers.add(it) }

        assertThat(victim.isRunning).isTrue
        assertThat(victim.communicateAsync(rtuRequest).collectList().block(Duration.ofSeconds(5))).isNotNull

        sockets[0].closed = true
        assertThat(victim.communicateAsync(rtuRequest).collectList().block(Duration.ofSeconds(5))).isNotNull

        // The closed socket was dropped and a brand new one was opened for the second frame.
        assertThat(created).isEqualTo(2)
    }

    @Test
    fun `dispose closes the socket and marks the driver as disposed`() {
        val socket = emptySocket()
        val victim = driverOn(socket)

        assertThat(victim.isDisposed).isFalse
        victim.dispose()

        assertThat(victim.isRunning).isFalse
        assertThat(victim.isDisposed).isTrue
        assertThat(socket.closed).isTrue

        // No connection error was recorded before the shutdown, so health falls back to "not connected".
        val health = victim.health()
        assertThat(health.status).isEqualTo(Status.OUT_OF_SERVICE)
        assertThat(health.details["status"]).isEqualTo("not connected")
    }

    @Test
    fun `a socket that fails to close does not break dispose`() {
        val victim = driverOn(FakeSocket(ByteArrayInputStream(ByteArray(0)), ByteArrayOutputStream(), failOnClose = true))

        victim.dispose()

        assertThat(victim.isRunning).isFalse
        assertThat(victim.isDisposed).isTrue
    }

    @Test
    fun `the default socket factory opens a real socket`() {
        // Nothing listens on this port, so the built-in factory (a real Socket.connect) fails.
        val unusedPort = ServerSocket(0).use { it.localPort }
        val victim = TcpModbusDriver(
            name = "WaterTank",
            host = "127.0.0.1",
            port = unusedPort,
            connectTimeoutMillis = 250,
            responseTimeoutMillis = 250,
            scheduler = newScheduler())
            .also { drivers.add(it) }

        assertThat(victim.isRunning).isFalse
        assertThat(victim.health().status).isEqualTo(Status.OUT_OF_SERVICE)
    }

    // ── health ────────────────────────────────────────────────────────────

    @Test
    fun `health is up while the socket is open`() {
        val victim = driverOn(emptySocket())

        val health = victim.health()

        assertThat(health.status).isEqualTo(Status.UP)
        assertThat(health.details["endpoint"]).isEqualTo("127.0.0.1:502")
    }

    @Test
    fun `health is out of service when the socket is closed`() {
        val socket = emptySocket()
        val victim = driverOn(socket)
        socket.closed = true

        val health = victim.health()

        assertThat(health.status).isEqualTo(Status.OUT_OF_SERVICE)
        assertThat(health.details["status"]).isEqualTo("socket not open")
    }

    @Test
    fun `health reports the connection error while the link is down`() {
        val victim = disconnectedDriver()

        val health = victim.health()

        assertThat(health.status).isEqualTo(Status.OUT_OF_SERVICE)
        assertThat(health.details["status"].toString())
            .contains("cannot connect to 127.0.0.1:1")
            .contains("ConnectException")
    }
}

