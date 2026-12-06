package com.gcs.gRPCModbusAdapter.devices

import com.gcs.gRPCModbusAdapter.functions.*
import com.gcs.gRPCModbusAdapter.functions.args.*
import com.gcs.gRPCModbusAdapter.functions.watertank.RuleType
import com.gcs.gRPCModbusAdapter.functions.watertank.WaterTankParamRegistry
import reactor.core.publisher.Mono

enum class DeviceFunction(val functionName: String, val registerId: RegisterId, val unit: String, val functionServiceName: String) {
    TOTAL_POWER("totalPower", RegisterId.TOTAL_POWER, "kWh", ReadTotalPowerFunction.FunctionName),
    EXPORT_POWER("producedPower", RegisterId.EXPORT_POWER, "kWh", ReadTotalPowerFunction.FunctionName),
    IMPORT_POWER("consumedPower", RegisterId.IMPORT_POWER, "kWh", ReadTotalPowerFunction.FunctionName),
    CURRENT_POWER("currentPower", RegisterId.EXPORT_POWER, "W", ReadCurrentPowerFunction.FunctionName),
    DEVICE_ID("deviceId", RegisterId.DEVICE_ID, "N/A", CheckStateFunction.FunctionName),
    CURRENT_VOLTAGE_PHASE1("currentVoltagePhase1", RegisterId.CURRENT_VOLTAGE_PHASE1, "V", ReadCurrentVoltageFunction.FunctionName),
    CURRENT_VOLTAGE_PHASE2("currentVoltagePhase2", RegisterId.CURRENT_VOLTAGE_PHASE2, "V", ReadCurrentVoltageFunction.FunctionName),
    CURRENT_VOLTAGE_PHASE3("currentVoltagePhase3", RegisterId.CURRENT_VOLTAGE_PHASE3, "V", ReadCurrentVoltageFunction.FunctionName),
    CURRENT_AMPERAGE_PHASE1("currentAmperagePhase1", RegisterId.CURRENT_AMPERAGE_PHASE1, "A", ReadCurrentAmperageFunction.FunctionName),
    CURRENT_AMPERAGE_PHASE2("currentAmperagePhase2", RegisterId.CURRENT_AMPERAGE_PHASE2, "A", ReadCurrentAmperageFunction.FunctionName),
    CURRENT_AMPERAGE_PHASE3("currentAmperagePhase3", RegisterId.CURRENT_AMPERAGE_PHASE3, "A", ReadCurrentAmperageFunction.FunctionName),
    WATER_TANK_COMBINED_STATUS("waterTankStatus", RegisterId.WATER_TANK_AGGREGATED_STATUS, "JSON", ReadWaterTankStatus.FunctionName),
    WATER_TANK_ACTIVE_RULES("waterTankActiveRules", RegisterId.WATER_TANK_ACTIVE_RULES, "JSON", ReadActiveRulesFunction.FunctionName),
    WATER_TANK_ENABLED_RULES("waterTankEnabledRules", RegisterId.WATER_TANK_ENABLED_RULES, "JSON", ReadEnabledRulesFunction.FunctionName),
    WATER_TANK_MIN_TEMP_CFG("waterTankMinTempConfig", RegisterId.MIN_TEMP_TRIGGER, "JSON", ReadMinTempConfigFunction.FunctionName),
    WATER_TANK_HIGH_PROD_CFG("waterTankHighProdConfig", RegisterId.HIGH_PROD_MAX_TANK_TEMP, "JSON", ReadHighProdConfigFunction.FunctionName),
    WATER_TANK_HOT_WATER_BOOST_CFG("waterTankHotWaterBoostConfig", RegisterId.HOT_WATER_BOOST_TARGET, "JSON", ReadHotWaterBoostConfigFunction.FunctionName),
    WATER_TANK_LOW_TEMP_BOOST_CFG("waterTankLowTempBoostConfig", RegisterId.LOW_TEMP_BOOST_TRIGGER, "JSON", ReadLowTempBoostConfigFunction.FunctionName),
    WATER_TANK_DISPLAY_CFG("waterTankDisplayConfig", RegisterId.DISPLAY_TOP_COLD_MEDIUM, "JSON", ReadDisplayConfigFunction.FunctionName),
    WATER_TANK_BOILER_CFG("waterTankBoilerConfig", RegisterId.BOILER_SENSOR_TIMEOUT, "JSON", ReadBoilerControlConfigFunction.FunctionName),
    WATER_TANK_SYSTEM_CFG("waterTankSystemConfig", RegisterId.SYSTEM_TOP_SENSOR_OFFSET, "JSON", ReadSystemConfigFunction.FunctionName),
}

enum class DeviceCommand(val commandName: String, val registerId: RegisterId, val functionServiceName: String) {
    UPDATE_WATER_TANK_RULES("updateWaterTankRules", RegisterId.WATER_TANK_CMD_CONTROL, UpdateWaterTankRulesFunction.FunctionName),
    NOTIFY_WATER_TANK_WITH_ENERGY_BALANCE("notifyWaterTankWithEnergyBalance", RegisterId.WATER_TANK_CMD_CONTROL, NotifyWaterTankWithEnergyBalanceFunction.FunctionName),
    WRITE_WATER_TANK_CFG("writeWaterTankConfig", RegisterId.MIN_TEMP_TRIGGER, WriteWaterTankConfigFunction.FunctionName),
    RESET_WATER_TANK_CFG("resetWaterTankConfig", RegisterId.WATER_TANK_CMD_CONTROL, ResetWaterTankConfigFunction.FunctionName),
    TRIGGER_WATER_TANK_RULES("triggerWaterTankRules", RegisterId.WATER_TANK_CMD_CONTROL, TriggerWaterTankRulesFunction.FunctionName),
    CANCEL_WATER_TANK_RULES("cancelWaterTankRules", RegisterId.WATER_TANK_CMD_CONTROL, CancelWaterTankRulesFunction.FunctionName),
}

private fun queryTotalPower(sender: ModbusDeviceImpl) : Mono<DeviceResponse> {
    val function = sender.functionServices[ReadTotalPowerFunction.FunctionName] as ReadTotalPowerFunction
    return function
        .execute(ReadTotalPowerFunctionArgs(sender.port, sender.deviceId, RegisterId.TOTAL_POWER))
        .map { DeviceResponse(sender.name, DeviceFunction.TOTAL_POWER, it.toString(), it.javaClass.name, DeviceFunction.TOTAL_POWER.unit) }
}

private fun queryExportedPower(sender: ModbusDeviceImpl) : Mono<DeviceResponse> {
    val function = sender.functionServices[ReadTotalPowerFunction.FunctionName] as ReadTotalPowerFunction
    return function
        .execute(ReadTotalPowerFunctionArgs(sender.port, sender.deviceId, RegisterId.EXPORT_POWER))
        .map { DeviceResponse(sender.name, DeviceFunction.EXPORT_POWER, it.toString(), it.javaClass.name, DeviceFunction.EXPORT_POWER.unit) }
}

private fun queryImportedPower(sender: ModbusDeviceImpl) : Mono<DeviceResponse> {
    val function = sender.functionServices[ReadTotalPowerFunction.FunctionName] as ReadTotalPowerFunction
    return function
        .execute(ReadTotalPowerFunctionArgs(sender.port, sender.deviceId, RegisterId.IMPORT_POWER))
        .map { DeviceResponse(sender.name, DeviceFunction.IMPORT_POWER, it.toString(), it.javaClass.name, DeviceFunction.IMPORT_POWER.unit) }
}

private fun queryCurrentPower(sender: ModbusDeviceImpl) : Mono<DeviceResponse> {
    val function = sender.functionServices[ReadCurrentPowerFunction.FunctionName] as ReadCurrentPowerFunction
    return function
        .execute(ReadCurrentPowerFunctionArgs(sender.port, sender.deviceId))
        .map { DeviceResponse(sender.name, DeviceFunction.CURRENT_POWER, it.toString(), it.javaClass.name, DeviceFunction.CURRENT_POWER.unit) }
}

private fun queryCurrentVoltage(sender: ModbusDeviceImpl, registerId: RegisterId, deviceFunction: DeviceFunction): Mono<DeviceResponse> {
    val function = sender.functionServices[ReadCurrentVoltageFunction.FunctionName] as ReadCurrentVoltageFunction
    return function
        .execute(ReadCurrentVoltageFunctionArgs(sender.port, sender.deviceId, registerId))
        .map { DeviceResponse(sender.name, deviceFunction, it.toString(), it.javaClass.name, deviceFunction.unit) }
}

private fun queryCurrentAmperage(sender: ModbusDeviceImpl, registerId: RegisterId, deviceFunction: DeviceFunction): Mono<DeviceResponse> {
    val function = sender.functionServices[ReadCurrentAmperageFunction.FunctionName] as ReadCurrentAmperageFunction
    return function
        .execute(ReadCurrentAmperageFunctionArgs(sender.port, sender.deviceId, registerId))
        .map { DeviceResponse(sender.name, deviceFunction, it.toString(), it.javaClass.name, deviceFunction.unit) }
}

private fun queryWaterTankStatus(sender: ModbusDeviceImpl): Mono<DeviceResponse> {
    val function = sender.functionServices[ReadWaterTankStatus.FunctionName] as ReadWaterTankStatus
    return function
        .execute(ReadWaterTankFunctionArgs(sender.port, sender.deviceId))
        .map { DeviceResponse(sender.name, DeviceFunction.WATER_TANK_COMBINED_STATUS, it.toString(), it.javaClass.name, DeviceFunction.WATER_TANK_COMBINED_STATUS.unit) }
}

private fun queryWaterTankActiveRules(sender: ModbusDeviceImpl): Mono<DeviceResponse> {
    val function = sender.functionServices[ReadActiveRulesFunction.FunctionName] as ReadActiveRulesFunction
    return function
        .execute(ReadInputRegisterFunctionArgs(sender.port, sender.deviceId, RegisterId.WATER_TANK_ACTIVE_RULES, 1))
        .map { waterTankJsonResponse(sender, DeviceFunction.WATER_TANK_ACTIVE_RULES, it) }
}

private fun queryWaterTankEnabledRules(sender: ModbusDeviceImpl): Mono<DeviceResponse> {
    val function = sender.functionServices[ReadEnabledRulesFunction.FunctionName] as ReadEnabledRulesFunction
    return function
        .execute(ReadInputRegisterFunctionArgs(sender.port, sender.deviceId, RegisterId.WATER_TANK_ENABLED_RULES, 1))
        .map { waterTankJsonResponse(sender, DeviceFunction.WATER_TANK_ENABLED_RULES, it) }
}

private fun queryWaterTankMinTempConfig(sender: ModbusDeviceImpl): Mono<DeviceResponse> {
    val function = sender.functionServices[ReadMinTempConfigFunction.FunctionName] as ReadMinTempConfigFunction
    return function
        .execute(ReadHoldingRegisterFunctionArgs(sender.port, sender.deviceId, RegisterId.MIN_TEMP_TRIGGER, 2))
        .map { waterTankJsonResponse(sender, DeviceFunction.WATER_TANK_MIN_TEMP_CFG, it) }
}

private fun queryWaterTankHighProdConfig(sender: ModbusDeviceImpl): Mono<DeviceResponse> {
    val function = sender.functionServices[ReadHighProdConfigFunction.FunctionName] as ReadHighProdConfigFunction
    return function
        .execute(ReadHoldingRegisterFunctionArgs(sender.port, sender.deviceId, RegisterId.HIGH_PROD_MAX_TANK_TEMP, 6))
        .map { waterTankJsonResponse(sender, DeviceFunction.WATER_TANK_HIGH_PROD_CFG, it) }
}

private fun queryWaterTankHotWaterBoostConfig(sender: ModbusDeviceImpl): Mono<DeviceResponse> {
    val function = sender.functionServices[ReadHotWaterBoostConfigFunction.FunctionName] as ReadHotWaterBoostConfigFunction
    return function
        .execute(ReadHoldingRegisterFunctionArgs(sender.port, sender.deviceId, RegisterId.HOT_WATER_BOOST_TARGET, 1))
        .map { waterTankJsonResponse(sender, DeviceFunction.WATER_TANK_HOT_WATER_BOOST_CFG, it) }
}

private fun queryWaterTankLowTempBoostConfig(sender: ModbusDeviceImpl): Mono<DeviceResponse> {
    val function = sender.functionServices[ReadLowTempBoostConfigFunction.FunctionName] as ReadLowTempBoostConfigFunction
    return function
        .execute(ReadHoldingRegisterFunctionArgs(sender.port, sender.deviceId, RegisterId.LOW_TEMP_BOOST_TRIGGER, 2))
        .map { waterTankJsonResponse(sender, DeviceFunction.WATER_TANK_LOW_TEMP_BOOST_CFG, it) }
}

private fun queryWaterTankDisplayConfig(sender: ModbusDeviceImpl): Mono<DeviceResponse> {
    val function = sender.functionServices[ReadDisplayConfigFunction.FunctionName] as ReadDisplayConfigFunction
    return function
        .execute(ReadHoldingRegisterFunctionArgs(sender.port, sender.deviceId, RegisterId.DISPLAY_TOP_COLD_MEDIUM, 4))
        .map { waterTankJsonResponse(sender, DeviceFunction.WATER_TANK_DISPLAY_CFG, it) }
}

private fun queryWaterTankBoilerConfig(sender: ModbusDeviceImpl): Mono<DeviceResponse> {
    val function = sender.functionServices[ReadBoilerControlConfigFunction.FunctionName] as ReadBoilerControlConfigFunction
    return function
        .execute(ReadHoldingRegisterFunctionArgs(sender.port, sender.deviceId, RegisterId.BOILER_SENSOR_TIMEOUT, 3))
        .map { waterTankJsonResponse(sender, DeviceFunction.WATER_TANK_BOILER_CFG, it) }
}

private fun queryWaterTankSystemConfig(sender: ModbusDeviceImpl): Mono<DeviceResponse> {
    val function = sender.functionServices[ReadSystemConfigFunction.FunctionName] as ReadSystemConfigFunction
    return function
        .execute(ReadHoldingRegisterFunctionArgs(sender.port, sender.deviceId, RegisterId.SYSTEM_TOP_SENSOR_OFFSET, 3))
        .map { waterTankJsonResponse(sender, DeviceFunction.WATER_TANK_SYSTEM_CFG, it) }
}

private fun waterTankJsonResponse(sender: ModbusDeviceImpl, function: DeviceFunction, data: String): DeviceResponse =
    DeviceResponse(sender.name, function, data, data.javaClass.name, function.unit)

internal val NativeFunctionQuery = mapOf<DeviceFunction, (ModbusDeviceImpl) -> Mono<DeviceResponse>>(
    DeviceFunction.TOTAL_POWER to ::queryTotalPower,
    DeviceFunction.EXPORT_POWER to ::queryExportedPower,
    DeviceFunction.IMPORT_POWER to ::queryImportedPower,
    DeviceFunction.CURRENT_POWER to ::queryCurrentPower,
    DeviceFunction.CURRENT_VOLTAGE_PHASE1 to { queryCurrentVoltage(it, RegisterId.CURRENT_VOLTAGE_PHASE1, DeviceFunction.CURRENT_VOLTAGE_PHASE1) },
    DeviceFunction.CURRENT_VOLTAGE_PHASE2 to { queryCurrentVoltage(it, RegisterId.CURRENT_VOLTAGE_PHASE2, DeviceFunction.CURRENT_VOLTAGE_PHASE2) },
    DeviceFunction.CURRENT_VOLTAGE_PHASE3 to { queryCurrentVoltage(it, RegisterId.CURRENT_VOLTAGE_PHASE3, DeviceFunction.CURRENT_VOLTAGE_PHASE3) },
    DeviceFunction.CURRENT_AMPERAGE_PHASE1 to { queryCurrentAmperage(it, RegisterId.CURRENT_AMPERAGE_PHASE1, DeviceFunction.CURRENT_AMPERAGE_PHASE1) },
    DeviceFunction.CURRENT_AMPERAGE_PHASE2 to { queryCurrentAmperage(it, RegisterId.CURRENT_AMPERAGE_PHASE2, DeviceFunction.CURRENT_AMPERAGE_PHASE2) },
    DeviceFunction.CURRENT_AMPERAGE_PHASE3 to { queryCurrentAmperage(it, RegisterId.CURRENT_AMPERAGE_PHASE3, DeviceFunction.CURRENT_AMPERAGE_PHASE3) },
    DeviceFunction.WATER_TANK_COMBINED_STATUS to ::queryWaterTankStatus,
    DeviceFunction.WATER_TANK_ACTIVE_RULES to ::queryWaterTankActiveRules,
    DeviceFunction.WATER_TANK_ENABLED_RULES to ::queryWaterTankEnabledRules,
    DeviceFunction.WATER_TANK_MIN_TEMP_CFG to ::queryWaterTankMinTempConfig,
    DeviceFunction.WATER_TANK_HIGH_PROD_CFG to ::queryWaterTankHighProdConfig,
    DeviceFunction.WATER_TANK_HOT_WATER_BOOST_CFG to ::queryWaterTankHotWaterBoostConfig,
    DeviceFunction.WATER_TANK_LOW_TEMP_BOOST_CFG to ::queryWaterTankLowTempBoostConfig,
    DeviceFunction.WATER_TANK_DISPLAY_CFG to ::queryWaterTankDisplayConfig,
    DeviceFunction.WATER_TANK_BOILER_CFG to ::queryWaterTankBoilerConfig,
    DeviceFunction.WATER_TANK_SYSTEM_CFG to ::queryWaterTankSystemConfig,
)


internal val NativeCommands = mapOf<DeviceCommand, (ModbusDeviceImpl, Any) -> Mono<Boolean>>(
    DeviceCommand.UPDATE_WATER_TANK_RULES to { device, data -> executeCmdSetWaterTankRules(device, (data as List<*>).map { it.toString() }) } ,
    DeviceCommand.NOTIFY_WATER_TANK_WITH_ENERGY_BALANCE to { device, data -> executeCmdNotifyEnergyBalance(device, data as Int) },
    DeviceCommand.WRITE_WATER_TANK_CFG to { device, data -> executeCmdWriteWaterTankConfig(device, data as ConfigWriteRequest) },
    DeviceCommand.RESET_WATER_TANK_CFG to { device, data -> executeCmdResetWaterTankConfig(device, data as Int) },
    DeviceCommand.TRIGGER_WATER_TANK_RULES to { device, data -> executeCmdTriggerWaterTankRules(device, (data as List<*>).map { it.toString() }) },
    DeviceCommand.CANCEL_WATER_TANK_RULES to { device, data -> executeCmdCancelWaterTankRules(device, (data as List<*>).map { it.toString() }) },
)

private fun executeCmdNotifyEnergyBalance(sender: ModbusDeviceImpl, energyBalance: Int): Mono<Boolean> {
    val function = sender.functionServices[DeviceCommand.NOTIFY_WATER_TANK_WITH_ENERGY_BALANCE.functionServiceName] as NotifyWaterTankWithEnergyBalanceFunction
    return function.execute(WriteEnergyBalanceRuleArgs(sender.port, sender.deviceId, energyBalance))
}

private fun executeCmdSetWaterTankRules(sender: ModbusDeviceImpl, ruleNames: List<String>): Mono<Boolean> {
    val function = sender.functionServices[DeviceCommand.UPDATE_WATER_TANK_RULES.functionServiceName] as UpdateWaterTankRulesFunction
    val rules = ruleNames.map { RuleType.valueOf(it) }
    return function.execute(WriteWaterTankRulesArgs(sender.port, sender.deviceId, rules))
}

private fun executeCmdTriggerWaterTankRules(sender: ModbusDeviceImpl, ruleNames: List<String>): Mono<Boolean> {
    val function = sender.functionServices[DeviceCommand.TRIGGER_WATER_TANK_RULES.functionServiceName] as TriggerWaterTankRulesFunction
    val rules = ruleNames.map { RuleType.valueOf(it) }
    return function.execute(WriteTriggerRulesArgs(sender.port, sender.deviceId, rules))
}

private fun executeCmdCancelWaterTankRules(sender: ModbusDeviceImpl, ruleNames: List<String>): Mono<Boolean> {
    val function = sender.functionServices[DeviceCommand.CANCEL_WATER_TANK_RULES.functionServiceName] as CancelWaterTankRulesFunction
    val rules = ruleNames.map { RuleType.valueOf(it) }
    return function.execute(WriteCancelRulesArgs(sender.port, sender.deviceId, rules))
}

private fun executeCmdWriteWaterTankConfig(sender: ModbusDeviceImpl, request: ConfigWriteRequest): Mono<Boolean> {
    val function = sender.functionServices[DeviceCommand.WRITE_WATER_TANK_CFG.functionServiceName] as WriteWaterTankConfigFunction
    val paramDef = WaterTankParamRegistry.lookup(request.paramName)
    return function.execute(WriteSingleRegisterFunctionArgs(sender.port, sender.deviceId, paramDef.registerId, paramDef.encode(request.value)))
}

private fun executeCmdResetWaterTankConfig(sender: ModbusDeviceImpl, rulesMask: Int): Mono<Boolean> {
    val function = sender.functionServices[DeviceCommand.RESET_WATER_TANK_CFG.functionServiceName] as ResetWaterTankConfigFunction
    return function.execute(WriteClearConfigRuleArgs(sender.port, sender.deviceId, rulesMask))
}
