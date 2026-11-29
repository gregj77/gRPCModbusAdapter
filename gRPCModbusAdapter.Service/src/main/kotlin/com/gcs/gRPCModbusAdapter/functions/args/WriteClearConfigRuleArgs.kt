package com.gcs.gRPCModbusAdapter.functions.args

import com.gcs.gRPCModbusAdapter.functions.watertank.toClearConfigPayload
import com.gcs.gRPCModbusAdapter.serialPort.SerialPortDriver

class WriteClearConfigRuleArgs(driver: SerialPortDriver, deviceId: Byte, rulesMask: Int) :
    WriteFunctionArgs(driver, deviceId, RegisterId.WATER_TANK_CMD_CONTROL, rulesMask.toClearConfigPayload())
