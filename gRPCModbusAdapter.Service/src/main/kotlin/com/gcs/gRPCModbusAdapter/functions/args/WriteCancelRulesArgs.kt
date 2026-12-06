package com.gcs.gRPCModbusAdapter.functions.args

import com.gcs.gRPCModbusAdapter.functions.watertank.RuleType
import com.gcs.gRPCModbusAdapter.functions.watertank.toCancelRulesPayload
import com.gcs.gRPCModbusAdapter.serialPort.SerialPortDriver

class WriteCancelRulesArgs(driver: SerialPortDriver, deviceId: Byte, rules: Iterable<RuleType>):
    WriteFunctionArgs(driver, deviceId, RegisterId.WATER_TANK_CMD_CONTROL, rules.toCancelRulesPayload())
