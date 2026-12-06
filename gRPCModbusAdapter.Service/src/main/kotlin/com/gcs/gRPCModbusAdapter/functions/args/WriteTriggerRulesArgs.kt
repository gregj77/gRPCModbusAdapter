package com.gcs.gRPCModbusAdapter.functions.args

import com.gcs.gRPCModbusAdapter.functions.watertank.RuleType
import com.gcs.gRPCModbusAdapter.functions.watertank.toTriggerRulesPayload
import com.gcs.gRPCModbusAdapter.serialPort.SerialPortDriver

class WriteTriggerRulesArgs(driver: SerialPortDriver, deviceId: Byte, rules: Iterable<RuleType>):
    WriteFunctionArgs(driver, deviceId, RegisterId.WATER_TANK_CMD_CONTROL, rules.toTriggerRulesPayload())
