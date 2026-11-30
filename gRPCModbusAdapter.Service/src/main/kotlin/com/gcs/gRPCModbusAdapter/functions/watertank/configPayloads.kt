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
    val efficiencyTimeoutMin: Int
)
