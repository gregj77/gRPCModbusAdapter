package com.gcs.gRPCModbusAdapter.config

import com.gcs.gRPCModbusAdapter.devices.ModbusDevice
import com.gcs.gRPCModbusAdapter.devices.mock.MockModbusDevice
import org.springframework.boot.context.properties.ConfigurationProperties
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.context.annotation.Configuration
import org.springframework.context.annotation.Profile
import org.springframework.validation.annotation.Validated
import org.springframework.web.context.support.GenericWebApplicationContext
import jakarta.validation.ValidationException
import jakarta.validation.constraints.Min
import jakarta.validation.constraints.NotEmpty
import java.util.function.Supplier

@Validated
@Profile("mock")
@ConfigurationProperties(prefix = "test-devices")
data class TestDevices(val entries: List<TestDeviceConfig>)

@Validated
data class TestDeviceConfig(
    @Min(1)
    val id: Byte,

    @NotEmpty
    val name: String,

    @NotEmpty
    @Min(1)
    val logicSupport: Set<Class<*>>
)

@Configuration
@Profile("mock")
@EnableConfigurationProperties(TestDevices::class)
class TestDeviceManagementConfig(
    appCtx: GenericWebApplicationContext,
    testDevices: TestDevices,
) {

    private val configuredTestDevices: Map<String, ModbusDevice>

    init {
        configuredTestDevices = try {
            testDevices.entries
                .groupBy { it.name }
                .map {
                    if (it.value.size > 1) throw ValidationException("Test device names must be unique - found ${it.value.size} entries for ${it.key}")
                    it.value.first()
                }
                .associateBy { it.name }
                .mapValues { (_, dc) -> MockModbusDevice(dc.id, dc.name, dc.logicSupport) }
        } catch (err: Exception) {
            throw ValidationException("Invalid configuration of test devices - duplicate name found", err)
        }

        configuredTestDevices
            .values
            .forEach { device ->
                appCtx.registerBean(device.name, ModbusDevice::class.java, Supplier { device })
            }
    }
}
