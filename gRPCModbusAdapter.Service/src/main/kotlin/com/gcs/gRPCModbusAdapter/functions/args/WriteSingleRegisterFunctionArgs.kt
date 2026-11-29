package com.gcs.gRPCModbusAdapter.functions.args

import com.gcs.gRPCModbusAdapter.serialPort.SerialPortDriver

class WriteSingleRegisterFunctionArgs(
    driver: SerialPortDriver,
    deviceId: Byte,
    registerId: RegisterId,
    private val value: Int
) : FunctionArgs(driver, deviceId, registerId, 8) {
    override fun onFormatMessage(request: ByteArray) {
        request[1] = Constants.WRITE_SINGLE_REGISTER
        request[4] = (value shr 8).toByte()
        request[5] = (value and 0xff).toByte()
    }

    override fun validateMessage(request: ByteArray) {
        require(request[1] != 0xff.toByte()) { "Operation type not configured! "}
    }
}
