package com.gcs.gRPCModbusAdapter.config

import com.gcs.gRPCModbusAdapter.devices.DeviceFunction
import com.gcs.gRPCModbusAdapter.devices.ModbusDevice
import com.gcs.gRPCModbusAdapter.functions.ModbusFunction
import com.gcs.gRPCModbusAdapter.serialPort.TcpModbusDriver
import io.micrometer.core.instrument.MeterRegistry
import io.micrometer.core.instrument.Tag
import io.micrometer.core.instrument.simple.SimpleMeterRegistry
import io.mockk.every
import io.mockk.mockk
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.springframework.web.context.support.GenericWebApplicationContext
import reactor.core.scheduler.Scheduler
import reactor.core.scheduler.Schedulers
import java.net.ServerSocket
import jakarta.validation.ValidationException

/**
 * Test double for the function layer: [TcpDeviceManagementConfig] only needs the service
 * names to build the per-device lookup map.
 */
private class FakeFunction(override val functionName: String) : ModbusFunction

internal class TcpDeviceManagementConfigTest {

    /** Keeps a real (never accepted) listener so a driver's connect() succeeds. */
    private val server = ServerSocket(0)

    private val registry = SimpleMeterRegistry()
    private val scheduler: Scheduler = Schedulers.newSingle("tcp-config-test", true)
    private val appCtx = GenericWebApplicationContext()

    private val serviceFunctions = arrayOf<ModbusFunction>(
        FakeFunction(DeviceFunction.DEVICE_ID.functionServiceName),
        FakeFunction(DeviceFunction.WATER_TANK_STATUS.functionServiceName))

    private val created = mutableListOf<TcpDeviceManagementConfig>()

    @AfterEach
    fun tearDown() {
        created.forEach { it.cleanupResources() }
        scheduler.dispose()
        server.close()
    }

    private fun tcpDevice(name: String, id: Int, port: Int = server.localPort) = TcpDeviceConfig(
        id = id.toByte(),
        name = name,
        host = "127.0.0.1",
        port = port,
        connectTimeoutMillis = 1_000,
        responseWaitTimeMillis = 1_000,
        deviceFunctions = setOf(DeviceFunction.WATER_TANK_STATUS),
        deviceCommands = emptySet())

    private fun newConfig(entries: List<TcpDeviceConfig>): TcpDeviceManagementConfig =
        TcpDeviceManagementConfig(appCtx, TcpDevices(entries), serviceFunctions, registry, scheduler)
            .also { created.add(it) }

    private fun isUpGauge(): Double = registry.find("modbus_tcp_device_is_up").gauge()!!.value()

    @Suppress("UNCHECKED_CAST")
    private fun driversOf(config: TcpDeviceManagementConfig): List<TcpModbusDriver> {
        val field = TcpDeviceManagementConfig::class.java.getDeclaredField("drivers")
        field.isAccessible = true
        return field.get(config) as List<TcpModbusDriver>
    }

    @Test
    fun `a configured device is registered in the context and exposed as a health contributor`() {
        val victim = newConfig(listOf(tcpDevice("WaterTank", 77)))

        assertThat(appCtx.containsBeanDefinition("WaterTank")).isTrue
        val registered = appCtx.beanFactory.getBean("WaterTank") as ModbusDevice
        assertThat(registered.name).isEqualTo("WaterTank")

        val contributors = victim.healthContributors()
        assertThat(contributors.keys).containsExactly("WaterTank")
        assertThat(contributors["WaterTank"]).isSameAs(registered)
    }

    @Test
    fun `no configured devices means no health contributors`() {
        val victim = newConfig(emptyList())

        assertThat(victim.healthContributors()).isEmpty()
        assertThat(driversOf(victim)).isEmpty()
    }

    @Test
    fun `duplicate device names are rejected`() {
        val entry = tcpDevice("WaterTank", 77)

        val err = assertThrows<ValidationException> { newConfig(listOf(entry, entry)) }

        assertThat(err.message).contains("Device names must be unique").contains("WaterTank")
    }

    @Test
    fun `two devices sharing a slave id are rejected`() {
        val err = assertThrows<ValidationException> {
            newConfig(listOf(tcpDevice("WaterTank", 77), tcpDevice("Boiler", 77)))
        }

        assertThat(err.message).contains("same DeviceId").contains("77")
    }

    @Test
    fun `cleanup disposes every driver`() {
        val victim = newConfig(listOf(tcpDevice("WaterTank", 77)))

        victim.cleanupResources()

        val drivers = driversOf(victim)
        assertThat(drivers).hasSize(1)
        assertThat(drivers.map { it.isDisposed }).containsExactly(true)
    }

    @Test
    fun `the is-up gauge reflects a device with a live link`() {
        newConfig(listOf(tcpDevice("WaterTank", 77)))

        assertThat(isUpGauge()).isEqualTo(1.0)
    }

    @Test
    fun `the is-up gauge reflects a device whose link cannot be opened`() {
        // Nothing listens on this port, so the driver never gets past connecting.
        val unusedPort = ServerSocket(0).use { it.localPort }

        newConfig(listOf(tcpDevice("WaterTank", 77, unusedPort)))

        assertThat(isUpGauge()).isEqualTo(0.0)
    }

    @Test
    fun `a failure while building a device is wrapped into a configuration error`() {
        val failingRegistry = mockk<MeterRegistry>()
        every { failingRegistry.counter("modbus_device_function_calls", any<Iterable<Tag>>()) } throws
            NoSuchElementException("boom")

        val err = assertThrows<ValidationException> {
            TcpDeviceManagementConfig(
                appCtx, TcpDevices(listOf(tcpDevice("WaterTank", 77))), serviceFunctions, failingRegistry, scheduler)
        }

        assertThat(err.message).contains("Invalid configuration of tcp device")
        assertThat(err.message).contains("WaterTank")
    }
}
