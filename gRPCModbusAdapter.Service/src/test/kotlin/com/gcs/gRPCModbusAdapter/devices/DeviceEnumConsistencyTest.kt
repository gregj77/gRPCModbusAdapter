package com.gcs.gRPCModbusAdapter.devices

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

internal class DeviceEnumConsistencyTest {

    @Test
    fun `every queryable device function exists in the grpc proto enum`() {
        val protoNames = com.gcs.gRPCModbusAdapter.service.DeviceFunction.values().map { it.name }

        NativeFunctionQuery.keys.forEach { function ->
            assertThat(protoNames)
                .withFailMessage("internal function ${function.name} has no matching proto enum constant")
                .contains(function.name)
        }
    }

    @Test
    fun `every handled device command exists in the grpc proto enum`() {
        val protoNames = com.gcs.gRPCModbusAdapter.service.DeviceCommand.values().map { it.name }

        NativeCommands.keys.forEach { command ->
            assertThat(protoNames)
                .withFailMessage("internal command ${command.name} has no matching proto enum constant")
                .contains(command.name)
        }
    }

    @Test
    fun `every device command has a native handler mapping`() {
        DeviceCommand.values().forEach { command ->
            assertThat(NativeCommands).containsKey(command)
        }
    }
}
