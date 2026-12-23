package com.gcs.gRPCModbusAdapter.serialPort

import org.springframework.boot.actuate.health.HealthIndicator
import reactor.core.Disposable
import reactor.core.publisher.Flux
interface SerialPortDriver : Disposable, HealthIndicator {
    val name: String
    val isRunning: Boolean
    fun communicateAsync(data: ByteArray) : Flux<Byte>
}

/**
 * Marker for transports that guarantee frame integrity themselves (e.g. Modbus TCP,
 * where the TCP checksum replaces the Modbus CRC). A response arriving over such a
 * transport carries no CRC, so [com.gcs.gRPCModbusAdapter.functions.ModbusFunctionBase]
 * must not reject it for a failed CRC check.
 *
 * Deliberately a separate marker interface rather than a property on [SerialPortDriver]:
 * the driver is heavily mocked in tests, and an extra property accessor would show up as
 * an unexpected invocation on those mocks.
 */
interface CrcFreeTransport

internal class RetryableException(msg: String) : Exception(msg)
