package com.gcs.gRPCModbusAdapter.functions.args

import com.gcs.gRPCModbusAdapter.serialPort.SerialPortDriver

class ReadHoldingRegisterFunctionArgs(
    driver: SerialPortDriver,
    deviceId: Byte,
    registerId: RegisterId,
    private val registerCount: Int
) : FunctionArgs(driver, deviceId, registerId, 8) {
    override fun onFormatMessage(request: ByteArray) {
        request[1] = Constants.READFUNCTION
        request[4] = (registerCount shr 8).toByte()
        request[5] = (registerCount and 0xff).toByte()
    }
}
