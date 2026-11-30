package com.gcs.gRPCModbusAdapter.functions.args

import com.gcs.gRPCModbusAdapter.functions.watertank.BoilerSetpoint
import com.gcs.gRPCModbusAdapter.functions.watertank.toBoilerCommandPayload
import com.gcs.gRPCModbusAdapter.serialPort.SerialPortDriver

class WriteBoilerCommandArgs(driver: SerialPortDriver, deviceId: Byte, setpoint: BoilerSetpoint) :
    WriteFunctionArgs(driver, deviceId, RegisterId.WATER_TANK_CMD_CONTROL, setpoint.toBoilerCommandPayload())
