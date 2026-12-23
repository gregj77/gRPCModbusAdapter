package com.gcs.gRPCModbusAdapter.config

import com.gcs.gRPCModbusAdapter.devices.ModbusDevice
import com.gcs.gRPCModbusAdapter.devices.ModbusDeviceImpl
import com.gcs.gRPCModbusAdapter.functions.ModbusFunction
import com.gcs.gRPCModbusAdapter.serialPort.TcpModbusDriver
import io.micrometer.core.instrument.MeterRegistry
import io.micrometer.core.instrument.Tags
import org.springframework.boot.actuate.health.ReactiveHealthContributor
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.web.context.support.GenericWebApplicationContext
import reactor.core.scheduler.Scheduler
import java.util.function.Supplier
import jakarta.annotation.PreDestroy
import jakarta.validation.ValidationException

/**
 * The Modbus TCP twin of [DeviceManagementConfig]: it turns every `tcp-devices` entry
 * into a [TcpModbusDriver] + [ModbusDeviceImpl] pair, reusing the exact same device and
 * function layer the RS485 device uses. A TCP device owns its endpoint (host/port), so
 * no serial port is involved.
 */
@Configuration
class TcpDeviceManagementConfig(
    appCtx: GenericWebApplicationContext,
    tcpDevices: TcpDevices,
    serviceFunctions: Array<ModbusFunction>,
    registry: MeterRegistry,
    scheduler: Scheduler) {

    private val configuredDevices: Map<String, ModbusDeviceImpl>
    private val drivers: List<TcpModbusDriver>

    init {
        var currentEntry: String? = null

        val serviceFunctionsByName = serviceFunctions.associateBy { it.functionName }
        val createdDrivers = mutableListOf<TcpModbusDriver>()

        val modbusDevices = try {
            tcpDevices
                .entries
                .groupBy { it.name }
                .map {
                    if (it.value.size > 1) throw ValidationException("Device names must be unique - found ${it.value.size} entries for ${it.key}")
                    it.value.first()
                }
                .map { dc ->
                    currentEntry = "tcp device: ${dc.name} -> ${dc.host}:${dc.port}"
                    val tags = Tags.of(
                        "name", dc.name,
                        "endpoint", "${dc.host}:${dc.port}"
                    )
                    val callCounter = registry.counter("modbus_device_function_calls", tags)
                    val driver = TcpModbusDriver(
                        name = dc.name,
                        host = dc.host,
                        port = dc.port,
                        connectTimeoutMillis = dc.connectTimeoutMillis,
                        responseTimeoutMillis = dc.responseWaitTimeMillis,
                        scheduler = scheduler)
                    registry.gauge("modbus_tcp_device_is_up", tags, driver) { d -> if (d.isRunning) 1.0 else 0.0 }
                    createdDrivers.add(driver)
                    ModbusDeviceImpl(dc.id, driver, dc.name, dc.deviceFunctions, dc.deviceCommands, serviceFunctionsByName, callCounter)
                }
                .toList()
        } catch (err: NoSuchElementException) {
            throw ValidationException("Invalid configuration of tcp device $currentEntry", err)
        }

        drivers = createdDrivers

        configuredDevices = modbusDevices
            .groupBy { it.deviceId }
            .map {
                if (it.value.size > 1) throw ValidationException("Can't configure ${it.value.size} tcp devices with the same DeviceId: ${it.key}")
                it.value.first()
            }
            .associateBy { it.name }

        configuredDevices
            .values
            .forEach { device ->
                appCtx.registerBean(device.name, ModbusDevice::class.java, Supplier { device })
            }
    }

    @PreDestroy
    fun cleanupResources() {
        drivers.forEach { it.dispose() }
    }

    @Bean(TcpDeviceHealthContributor)
    fun healthContributors(): Map<String, ReactiveHealthContributor> = configuredDevices

    companion object {
        const val TcpDeviceHealthContributor = "ModbusTcpDeviceHealth"
    }
}
