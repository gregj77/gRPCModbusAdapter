package com.gcs.gRPCModbusAdapter.functions.args

import com.gcs.gRPCModbusAdapter.serialPort.CrcFreeTransport
import com.gcs.gRPCModbusAdapter.serialPort.SerialPortDriver

abstract class FunctionArgs(val driver: SerialPortDriver, val deviceId: Byte, val registerId: RegisterId, private val requestMessageSize: Int) {

    fun toMessage( onBufferReady: ((buffer: ByteArray) -> Unit)? = null ): ByteArray {
        require( requestMessageSize >= 8)

        val request = ByteArray(requestMessageSize)
        request[0] = deviceId
        request[1] = 0xff.toByte() // to be filled by subclass - operation type - either read or write
        request[2] = (registerId.value shr 8).toByte() //register first byte
        request[3] = (registerId.value and 0xff).toByte() //register second byte
        request[4] = 0xff.toByte() // request data size high-byte - to be set by subclass
        request[5] = 0xff.toByte() // request data size low-byte - to be set by subclass

        onFormatMessage(request)
        onBufferReady?.invoke(request)

        validateMessage(request)

        return request
    }

    protected open fun validateMessage(request: ByteArray) {
        require(request[1] != 0xff.toByte()) { "Operation type not configured! "}
        require(request[4] != 0xff.toByte()) { "Request data size high-byte not configured! "}
        require(request[5] != 0xff.toByte()) { "Request data size low-byte not configured! "}
    }

    /**
     * True when the response must pass the RTU CRC check. False for transports that
     * already guarantee integrity (see [CrcFreeTransport]), so a Modbus TCP response -
     * which carries no CRC - is not rejected by the check.
     */
    val requiresCrcValidation: Boolean get() = driver !is CrcFreeTransport

    protected abstract fun onFormatMessage(request: ByteArray)

    /**
     * Optional human-readable summary of what this request asks for (e.g. the requested
     * boiler setpoint or relay state). Used only for logging; empty for plain register
     * reads that carry no additional payload to describe.
     */
    open val requestDescription: String get() = ""

    fun responseDeviceMatchesRequest(response: ByteArray): Boolean {
        return response.size > 1 && deviceId == response[0]
    }
}