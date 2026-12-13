package com.gcs.gRPCModbusAdapter.functions.args

enum class RegisterId(val value: Int) {
    TOTAL_POWER(0x00),
    EXPORT_POWER(0x08),
    IMPORT_POWER(0x0A),
    CURRENT_POWER(0x86),
    DEVICE_ID(0x15),
    CURRENT_VOLTAGE_PHASE1(0x80),
    CURRENT_VOLTAGE_PHASE2(0x81),
    CURRENT_VOLTAGE_PHASE3(0x82),
    CURRENT_AMPERAGE_PHASE1(0x83),
    CURRENT_AMPERAGE_PHASE2(0x84),
    CURRENT_AMPERAGE_PHASE3(0x85),
    // Water tank input registers (FC 04). Any sub-range is read in a single frame; the
    // core status uses 0..5 and the rule block 6..23 (see communication_interface.md §1).
    WATER_TANK_AGGREGATED_STATUS(0x00),
    WATER_TANK_RULE_MASKS(0x06),
    WATER_TANK_CMD_CONTROL(0x3e8),

    // Water tank configuration holding registers (FC 03 / 06 / 16). The block is sparse,
    // so one group is read per request (see communication_interface.md §4).
    MIN_TEMP_TRIGGER(200),
    MIN_TEMP_TARGET(201),
    HIGH_PROD_MAX_TANK_TEMP(208),
    HIGH_PROD_MIN_RUN_TIME(209),
    HIGH_PROD_CONFIRMATION_TIME(210),
    HIGH_PROD_WATCHDOG_TIMEOUT(211),
    HIGH_PROD_PV_THRESHOLD(212),
    HIGH_PROD_IMPORT_LIMIT(213),
    HOT_WATER_BOOST_TARGET(216),
    LOW_TEMP_BOOST_TRIGGER(232),
    LOW_TEMP_BOOST_TARGET(233),
    BOILER_SENSOR_TIMEOUT(248),
    BOILER_EFFICIENCY_TIMEOUT(249),
    BOILER_HEAT_OFFSET(250),
    DISPLAY_TOP_COLD_MEDIUM(328),
    DISPLAY_TOP_MEDIUM_HIGH(329),
    DISPLAY_BOTTOM_COLD_MEDIUM(330),
    DISPLAY_BOTTOM_MEDIUM_HIGH(331),
    SYSTEM_TOP_SENSOR_OFFSET(332),
    SYSTEM_BOTTOM_SENSOR_OFFSET(333),
    SYSTEM_LOG_LEVEL(334),

    // DebugRule manual override (bit 7). Applied only while DebugRule owns the
    // hardware (rule name "DEBUG_OVERRIDE" in the rules mask); see the water tank
    // communication_interface.md. 256 = raw MCP41010 pot step 0..255, 257 = relay 0/1.
    DEBUG_POT_STEP(256),
    DEBUG_RELAY_STATE(257);
}