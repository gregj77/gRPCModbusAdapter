package com.gcs.gRPCModbusAdapter.functions.watertank

import com.gcs.gRPCModbusAdapter.functions.args.RegisterId

enum class ParamWidth {
    UINT8,
    INT16
}

data class ParamDef(val registerId: RegisterId, val width: ParamWidth) {
    fun encode(value: Int): Int = when (width) {
        ParamWidth.UINT8 -> value and 0xFF
        ParamWidth.INT16 -> value and 0xFFFF
    }
}

object WaterTankParamRegistry {
    val parameters: Map<String, ParamDef> = mapOf(
        "minTempTrigger" to ParamDef(RegisterId.MIN_TEMP_TRIGGER, ParamWidth.UINT8),
        "minTempTarget" to ParamDef(RegisterId.MIN_TEMP_TARGET, ParamWidth.UINT8),
        "highProdMaxTank" to ParamDef(RegisterId.HIGH_PROD_MAX_TANK_TEMP, ParamWidth.UINT8),
        "highProdMinRunTime" to ParamDef(RegisterId.HIGH_PROD_MIN_RUN_TIME, ParamWidth.UINT8),
        "highProdConfirmationTime" to ParamDef(RegisterId.HIGH_PROD_CONFIRMATION_TIME, ParamWidth.UINT8),
        "highProdWatchdogTimeout" to ParamDef(RegisterId.HIGH_PROD_WATCHDOG_TIMEOUT, ParamWidth.UINT8),
        "highProdPvThreshold" to ParamDef(RegisterId.HIGH_PROD_PV_THRESHOLD, ParamWidth.INT16),
        "highProdImportLimit" to ParamDef(RegisterId.HIGH_PROD_IMPORT_LIMIT, ParamWidth.INT16),
        "hotWaterBoostTarget" to ParamDef(RegisterId.HOT_WATER_BOOST_TARGET, ParamWidth.UINT8),
        "lowTempBoostTrigger" to ParamDef(RegisterId.LOW_TEMP_BOOST_TRIGGER, ParamWidth.UINT8),
        "lowTempBoostTarget" to ParamDef(RegisterId.LOW_TEMP_BOOST_TARGET, ParamWidth.UINT8),
        "displayTopColdMedium" to ParamDef(RegisterId.DISPLAY_TOP_COLD_MEDIUM, ParamWidth.UINT8),
        "displayTopMediumHigh" to ParamDef(RegisterId.DISPLAY_TOP_MEDIUM_HIGH, ParamWidth.UINT8),
        "displayBottomColdMedium" to ParamDef(RegisterId.DISPLAY_BOTTOM_COLD_MEDIUM, ParamWidth.UINT8),
        "displayBottomMediumHigh" to ParamDef(RegisterId.DISPLAY_BOTTOM_MEDIUM_HIGH, ParamWidth.UINT8),
        "boilerSensorTimeout" to ParamDef(RegisterId.BOILER_SENSOR_TIMEOUT, ParamWidth.UINT8),
        "boilerEfficiencyTimeout" to ParamDef(RegisterId.BOILER_EFFICIENCY_TIMEOUT, ParamWidth.UINT8),
        "boilerHeatOffset" to ParamDef(RegisterId.BOILER_HEAT_OFFSET, ParamWidth.UINT8),
        "systemTopSensorOffset" to ParamDef(RegisterId.SYSTEM_TOP_SENSOR_OFFSET, ParamWidth.INT16),
        "systemBottomSensorOffset" to ParamDef(RegisterId.SYSTEM_BOTTOM_SENSOR_OFFSET, ParamWidth.INT16),
        "systemLogLevel" to ParamDef(RegisterId.SYSTEM_LOG_LEVEL, ParamWidth.UINT8),
        // DebugRule manual override (bit 7), applied only while the DEBUG_OVERRIDE
        // rule owns the hardware: raw pot step 0..255 and relay state 0/1.
        "debugPotStep" to ParamDef(RegisterId.DEBUG_POT_STEP, ParamWidth.UINT8),
        "debugRelayState" to ParamDef(RegisterId.DEBUG_RELAY_STATE, ParamWidth.UINT8),
    )

    fun lookup(name: String): ParamDef =
        parameters[name] ?: throw IllegalArgumentException("unknown water tank configuration parameter '$name'")
}
