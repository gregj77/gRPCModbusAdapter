package com.gcs.gRPCModbusAdapter.config

import com.gcs.gRPCModbusAdapter.devices.DeviceCommand
import com.gcs.gRPCModbusAdapter.devices.DeviceFunction
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.springframework.boot.context.properties.bind.Bindable
import org.springframework.boot.context.properties.bind.Binder
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource

internal class TcpDeviceConfigTest {

    private val victim = TcpDeviceConfig(
        id = 77,
        name = "WaterTank",
        host = "192.168.0.182",
        port = 502,
        connectTimeoutMillis = 2_000,
        responseWaitTimeMillis = 2_000,
        deviceFunctions = setOf(DeviceFunction.DEVICE_ID, DeviceFunction.WATER_TANK_STATUS),
        deviceCommands = setOf(DeviceCommand.TRIGGER_WATER_TANK_RULES))

    @Test
    fun `binding defaults the port and the timeouts that are not set`() {
        val source = MapConfigurationPropertySource(
            mapOf(
                "tcp-devices.entries[0].id" to "77",
                "tcp-devices.entries[0].name" to "WaterTank",
                "tcp-devices.entries[0].host" to "watertank.local",
                "tcp-devices.entries[0].deviceFunctions" to "WATER_TANK_STATUS",
                "tcp-devices.entries[0].deviceCommands" to "TRIGGER_WATER_TANK_RULES"))

        val bound = Binder(source).bind("tcp-devices", Bindable.of(TcpDevices::class.java)).get()
        val device = bound.entries.single()

        assertThat(device.id.toInt()).isEqualTo(77)
        assertThat(device.name).isEqualTo("WaterTank")
        assertThat(device.host).isEqualTo("watertank.local")
        assertThat(device.port).isEqualTo(502)
        assertThat(device.connectTimeoutMillis).isEqualTo(2_000)
        assertThat(device.responseWaitTimeMillis).isEqualTo(2_000)
        assertThat(device.deviceFunctions).containsExactly(DeviceFunction.WATER_TANK_STATUS)
        assertThat(device.deviceCommands).containsExactly(DeviceCommand.TRIGGER_WATER_TANK_RULES)
    }

    @Test
    fun `binding keeps every explicitly configured endpoint field`() {
        val source = MapConfigurationPropertySource(
            mapOf(
                "tcp-devices.entries[0].id" to "77",
                "tcp-devices.entries[0].name" to "WaterTank",
                "tcp-devices.entries[0].host" to "192.168.0.182",
                "tcp-devices.entries[0].port" to "5020",
                "tcp-devices.entries[0].connectTimeoutMillis" to "3000",
                "tcp-devices.entries[0].responseWaitTimeMillis" to "4000",
                "tcp-devices.entries[0].deviceFunctions" to "WATER_TANK_STATUS,DEVICE_ID",
                "tcp-devices.entries[0].deviceCommands" to "TRIGGER_WATER_TANK_RULES"))

        val device = Binder(source).bind("tcp-devices", Bindable.of(TcpDevices::class.java)).get().entries.single()

        assertThat(device.port).isEqualTo(5_020)
        assertThat(device.connectTimeoutMillis).isEqualTo(3_000)
        assertThat(device.responseWaitTimeMillis).isEqualTo(4_000)
        assertThat(device.deviceFunctions).containsExactlyInAnyOrder(DeviceFunction.DEVICE_ID, DeviceFunction.WATER_TANK_STATUS)
    }

    @Test
    fun `the config is a value object holding every tcp endpoint field`() {
        val copy = victim.copy()

        assertThat(copy).isEqualTo(victim)
        assertThat(copy.hashCode()).isEqualTo(victim.hashCode())
        assertThat(victim.toString()).contains("WaterTank").contains("192.168.0.182").contains("502")

        val (id, name, host, port, connectTimeoutMillis, responseWaitTimeMillis, functions, commands) = victim
        assertThat(id.toInt()).isEqualTo(77)
        assertThat(name).isEqualTo("WaterTank")
        assertThat(host).isEqualTo("192.168.0.182")
        assertThat(port).isEqualTo(502)
        assertThat(connectTimeoutMillis).isEqualTo(2_000)
        assertThat(responseWaitTimeMillis).isEqualTo(2_000)
        assertThat(functions).containsExactlyInAnyOrder(DeviceFunction.DEVICE_ID, DeviceFunction.WATER_TANK_STATUS)
        assertThat(commands).containsExactly(DeviceCommand.TRIGGER_WATER_TANK_RULES)

        val devices = TcpDevices(listOf(victim))
        assertThat(devices.entries).containsExactly(victim)
        assertThat(devices).isEqualTo(TcpDevices(listOf(victim)))
        assertThat(devices.hashCode()).isEqualTo(TcpDevices(listOf(victim)).hashCode())
        assertThat(devices.toString()).contains("WaterTank")
    }
}

