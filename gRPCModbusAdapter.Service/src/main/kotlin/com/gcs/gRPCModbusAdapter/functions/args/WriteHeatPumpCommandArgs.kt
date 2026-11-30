package com.gcs.gRPCModbusAdapter.functions.args

import com.gcs.gRPCModbusAdapter.functions.watertank.toHeatPumpCommandPayload
import com.gcs.gRPCModbusAdapter.serialPort.SerialPortDriver

class WriteHeatPumpCommandArgs(driver: SerialPortDriver, deviceId: Byte, enabled: Boolean) :
    WriteFunctionArgs(driver, deviceId, RegisterId.WATER_TANK_CMD_CONTROL, enabled.toHeatPumpCommandPayload())
