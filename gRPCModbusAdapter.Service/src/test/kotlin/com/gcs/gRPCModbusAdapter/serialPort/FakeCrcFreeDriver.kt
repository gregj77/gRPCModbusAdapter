package com.gcs.gRPCModbusAdapter.serialPort

import org.springframework.boot.actuate.health.Health
import reactor.core.publisher.Flux

/**
 * Shared test double: a [SerialPortDriver] that also declares itself a [CrcFreeTransport]
 * (just like [TcpModbusDriver] does), so the "skip the RTU CRC" path can be exercised
 * without opening a socket. The bytes it answers with are fixed at construction.
 */
internal class FakeCrcFreeDriver(
    private val response: List<Byte> = emptyList(),
) : SerialPortDriver, CrcFreeTransport {
    override val name: String get() = "crc-free-test"
    override val isRunning: Boolean get() = true
    override fun communicateAsync(data: ByteArray): Flux<Byte> = Flux.fromIterable(response)
    override fun dispose() {}
    override fun isDisposed(): Boolean = false
    override fun health(): Health = Health.up().build()
}
