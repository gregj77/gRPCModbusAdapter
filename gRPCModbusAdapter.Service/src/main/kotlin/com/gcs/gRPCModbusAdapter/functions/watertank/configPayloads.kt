package com.gcs.gRPCModbusAdapter.functions.watertank

import kotlinx.serialization.Serializable

@Serializable
data class MinTempConfig(
    val trigger: Int,
    val target: Int
)

@Serializable
data class HighProdConfig(
    val maxTankTemp: Int,
    val minRunTime: Int,
    val confirmationTime: Int,
    val watchdogTimeout: Int,
    val pvThreshold: Int,
    val importLimit: Int
)

@Serializable
data class HotWaterBoostConfig(
    val target: Int
)

@Serializable
data class LowTempBoostConfig(
    val trigger: Int,
    val target: Int
)

@Serializable
data class DisplayThresholds(
    val coldMedium: Int,
    val mediumHigh: Int
)

@Serializable
data class DisplayConfig(
    val top: DisplayThresholds,
    val bottom: DisplayThresholds
)

@Serializable
data class BoilerControlConfig(
    val sensorTimeoutMin: Int,
    val efficiencyTimeoutMin: Int,
    /** Emulated NTC value fed to the boiler = top probe - this offset (register 250). */
    val heatOffset: Int
)

@Serializable
data class SystemConfig(
    /** Top probe calibration offset in 0.1 C (register 332, signed). */
    val topSensorOffset: Int,
    /** Bottom probe calibration offset in 0.1 C (register 333, signed). */
    val bottomSensorOffset: Int,
    /** ArduinoLog verbosity on the debug console (register 334, 0..6). */
    val logLevel: Int
)
