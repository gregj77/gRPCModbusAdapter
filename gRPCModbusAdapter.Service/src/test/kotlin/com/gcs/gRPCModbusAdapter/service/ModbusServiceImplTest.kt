package com.gcs.gRPCModbusAdapter.service

import com.gcs.gRPCModbusAdapter.devices.ConfigWriteRequest
import com.gcs.gRPCModbusAdapter.devices.DeviceFunction
import com.gcs.gRPCModbusAdapter.devices.DeviceResponse
import com.gcs.gRPCModbusAdapter.devices.ModbusDevice
import io.grpc.stub.ServerCallStreamObserver
import io.grpc.stub.StreamObserver
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import reactor.core.publisher.Flux
import reactor.core.publisher.Mono
import reactor.core.scheduler.Schedulers

internal class ModbusServiceImplTest {

    val scheduler = Schedulers.immediate()


    @Test
    fun invalidInputParametersResultInError() {
        val device = mockk<ModbusDevice>()
        every { device.name } returns "dummy"
        every { device.supportsFunction(eq(DeviceFunction.TOTAL_POWER.name)) } returns true
        every { device.supportsFunction(eq(DeviceFunction.CURRENT_POWER.name)) } returns false
        val adapter = ModbusServiceAdapter(mapOf(device.name to device), scheduler)

        val victim = ModbusServiceImpl(adapter)

        var error: Throwable? = null
        val observer = object : StreamObserver<Response> {
            override fun onNext(p0: Response?) {
                throw IllegalStateException("not expected in this context!")
            }

            override fun onError(p0: Throwable?) {
                error = p0
            }

            override fun onCompleted() {
                throw IllegalStateException("not expected in this context!")
            }
        }

        victim.subscribeForDeviceData(request(), observer)

        assertThat(error).isNotNull.isInstanceOf(IllegalArgumentException::class.java)
    }

    @Test
    fun validConfigurationCreatesValidStreamAndMergesAllResponses() {
        val adapter = mockk<ModbusServiceAdapter>()

        every { adapter.subscribeForDeviceData(eq("dummy"), eq("TOTAL_POWER"), eq(0)) } returns
                Flux.just(response(DeviceFunction.TOTAL_POWER))

        every { adapter.subscribeForDeviceData(eq("dummy"), eq("CURRENT_POWER"), eq(1)) } returns
                Flux.just(response(DeviceFunction.CURRENT_POWER), response(DeviceFunction.CURRENT_POWER), response(DeviceFunction.CURRENT_POWER))


        val victim = ModbusServiceImpl(adapter)

        val items = mutableListOf<Response>()
        var completeCalled = false
        var onCancelHandler: Runnable? = null

        val observer = object : ServerCallStreamObserver<Response>() {
            override fun onNext(p0: Response?) {
                items.add(p0!!)
            }

            override fun onError(p0: Throwable?) {
                throw IllegalStateException("not expected in this context!")
            }

            override fun onCompleted() {
                completeCalled = true
            }

            override fun isReady(): Boolean {
                TODO("Not yet implemented")
            }

            override fun setOnReadyHandler(p0: Runnable?) {
                TODO("Not yet implemented")
            }

            override fun disableAutoInboundFlowControl() {
                TODO("Not yet implemented")
            }

            override fun request(p0: Int) {
                TODO("Not yet implemented")
            }

            override fun setMessageCompression(p0: Boolean) {
                TODO("Not yet implemented")
            }

            override fun isCancelled(): Boolean {
                TODO("Not yet implemented")
            }

            override fun setOnCancelHandler(p0: Runnable?) {
                onCancelHandler = p0
            }

            override fun setCompression(p0: String?) {
                TODO("Not yet implemented")
            }
        }

        victim.subscribeForDeviceData(request(), observer)

        assertThat(completeCalled).isTrue
        assertThat(items.size).isEqualTo(4)
        assertThat(items.count { it.functionName.name == "TOTAL_POWER" }).isEqualTo(1)
        assertThat(items.count { it.functionName.name == "CURRENT_POWER" }).isEqualTo(3)

        assertThat(onCancelHandler).isNotNull
        onCancelHandler?.run()
    }

    @Test
    fun writeDeviceCommandWithConfigWritePayloadForwardsConfigWriteRequest() {
        val adapter = mockk<ModbusServiceAdapter>()
        val payloadSlot = slot<Any>()
        every { adapter.writeDeviceCommand(eq("WaterTank"), eq("WRITE_WATER_TANK_CFG"), capture(payloadSlot)) } returns Mono.just(true)
        val victim = ModbusServiceImpl(adapter)
        val (responses, observer) = recordingObserver()

        victim.writeDeviceCommand(
            Command.newBuilder()
                .setDeviceName("WaterTank")
                .setCommand(com.gcs.gRPCModbusAdapter.service.DeviceCommand.WRITE_WATER_TANK_CFG)
                .setConfigWrite(ConfigWrite.newBuilder().setParamName("minTempTrigger").setValue(38).build())
                .build(),
            observer
        )

        assertThat(responses).hasSize(1)
        assertThat(responses[0].success).isTrue
        assertThat(payloadSlot.captured).isInstanceOf(ConfigWriteRequest::class.java)
        val payload = payloadSlot.captured as ConfigWriteRequest
        assertThat(payload.paramName).isEqualTo("minTempTrigger")
        assertThat(payload.value).isEqualTo(38)
    }

    @Test
    fun writeDeviceCommandWithIntPayloadForwardsIntValue() {
        val adapter = mockk<ModbusServiceAdapter>()
        val payloadSlot = slot<Any>()
        every { adapter.writeDeviceCommand(eq("WaterTank"), eq("NOTIFY_WATER_TANK_WITH_ENERGY_BALANCE"), capture(payloadSlot)) } returns Mono.just(true)
        val victim = ModbusServiceImpl(adapter)
        val (responses, observer) = recordingObserver()

        victim.writeDeviceCommand(
            Command.newBuilder()
                .setDeviceName("WaterTank")
                .setCommand(com.gcs.gRPCModbusAdapter.service.DeviceCommand.NOTIFY_WATER_TANK_WITH_ENERGY_BALANCE)
                .setIntPayload(-1500)
                .build(),
            observer
        )

        assertThat(responses[0].success).isTrue
        assertThat(payloadSlot.captured).isEqualTo(-1500)
    }

    @Test
    fun writeDeviceCommandWithItemsPayloadForwardsStringList() {
        val adapter = mockk<ModbusServiceAdapter>()
        val payloadSlot = slot<Any>()
        every { adapter.writeDeviceCommand(eq("WaterTank"), eq("UPDATE_WATER_TANK_RULES"), capture(payloadSlot)) } returns Mono.just(true)
        val victim = ModbusServiceImpl(adapter)
        val (responses, observer) = recordingObserver()

        victim.writeDeviceCommand(
            Command.newBuilder()
                .setDeviceName("WaterTank")
                .setCommand(com.gcs.gRPCModbusAdapter.service.DeviceCommand.UPDATE_WATER_TANK_RULES)
                .setItems(StringList.newBuilder().addItem("MIN_TEMPERATURE").addItem("LEGIONELLA").build())
                .build(),
            observer
        )

        assertThat(responses[0].success).isTrue
        assertThat(payloadSlot.captured).isEqualTo(listOf("MIN_TEMPERATURE", "LEGIONELLA"))
    }

    @Test
    fun writeDeviceCommandWithoutPayloadReportsFailure() {
        val adapter = mockk<ModbusServiceAdapter>()
        val victim = ModbusServiceImpl(adapter)
        val (responses, observer) = recordingObserver()

        victim.writeDeviceCommand(
            Command.newBuilder()
                .setDeviceName("WaterTank")
                .setCommand(com.gcs.gRPCModbusAdapter.service.DeviceCommand.UPDATE_WATER_TANK_RULES)
                .build(),
            observer
        )

        assertThat(responses).hasSize(1)
        assertThat(responses[0].success).isFalse
        assertThat(responses[0].message).contains("payload")
    }

    @Test
    fun writeDeviceCommandWhenAdapterErrorsReportsFailure() {
        val adapter = mockk<ModbusServiceAdapter>()
        every { adapter.writeDeviceCommand(any(), any(), any()) } returns Mono.error(IllegalStateException("boom"))
        val victim = ModbusServiceImpl(adapter)
        val (responses, observer) = recordingObserver()

        victim.writeDeviceCommand(
            Command.newBuilder()
                .setDeviceName("WaterTank")
                .setCommand(com.gcs.gRPCModbusAdapter.service.DeviceCommand.WRITE_WATER_TANK_CFG)
                .setConfigWrite(ConfigWrite.newBuilder().setParamName("minTempTrigger").setValue(1).build())
                .build(),
            observer
        )

        assertThat(responses).hasSize(1)
        assertThat(responses[0].success).isFalse
        assertThat(responses[0].message).contains("boom")
    }

    @Test
    fun writeDeviceCommandWithBoilerSetpointForwardsWaterTankSetpoint() {
        val adapter = mockk<ModbusServiceAdapter>()
        val payloadSlot = slot<Any>()
        every { adapter.writeDeviceCommand(eq("WaterTank"), eq("CONTROL_WATER_TEMPERATURE"), capture(payloadSlot)) } returns Mono.just(true)
        val victim = ModbusServiceImpl(adapter)
        val (responses, observer) = recordingObserver()

        victim.writeDeviceCommand(
            Command.newBuilder()
                .setDeviceName("WaterTank")
                .setCommand(com.gcs.gRPCModbusAdapter.service.DeviceCommand.CONTROL_WATER_TEMPERATURE)
                .setBoilerSetpoint(com.gcs.gRPCModbusAdapter.service.BoilerSetpoint.REQUEST_55_CELSIUS)
                .build(),
            observer
        )

        assertThat(responses).hasSize(1)
        assertThat(responses[0].success).isTrue
        assertThat(payloadSlot.captured).isEqualTo(com.gcs.gRPCModbusAdapter.functions.watertank.BoilerSetpoint.REQUEST_55_CELSIUS)
    }

    @Test
    fun writeDeviceCommandWithBoilerSwitchOffForwardsSwitchOffSetpoint() {
        val adapter = mockk<ModbusServiceAdapter>()
        val payloadSlot = slot<Any>()
        every { adapter.writeDeviceCommand(eq("WaterTank"), eq("CONTROL_WATER_TEMPERATURE"), capture(payloadSlot)) } returns Mono.just(true)
        val victim = ModbusServiceImpl(adapter)
        val (responses, observer) = recordingObserver()

        victim.writeDeviceCommand(
            Command.newBuilder()
                .setDeviceName("WaterTank")
                .setCommand(com.gcs.gRPCModbusAdapter.service.DeviceCommand.CONTROL_WATER_TEMPERATURE)
                .setBoilerSetpoint(com.gcs.gRPCModbusAdapter.service.BoilerSetpoint.SWITCH_OFF)
                .build(),
            observer
        )

        assertThat(responses[0].success).isTrue
        assertThat(payloadSlot.captured).isEqualTo(com.gcs.gRPCModbusAdapter.functions.watertank.BoilerSetpoint.SWITCH_OFF)
    }

    @Test
    fun writeDeviceCommandWithUnknownBoilerSetpointReportsFailure() {
        val adapter = mockk<ModbusServiceAdapter>()
        val victim = ModbusServiceImpl(adapter)
        val (responses, observer) = recordingObserver()

        victim.writeDeviceCommand(
            Command.newBuilder()
                .setDeviceName("WaterTank")
                .setCommand(com.gcs.gRPCModbusAdapter.service.DeviceCommand.CONTROL_WATER_TEMPERATURE)
                .setBoilerSetpoint(com.gcs.gRPCModbusAdapter.service.BoilerSetpoint.UNKNOWN_SETPOINT)
                .build(),
            observer
        )

        assertThat(responses).hasSize(1)
        assertThat(responses[0].success).isFalse
        assertThat(responses[0].message).contains("UNKNOWN_SETPOINT")
    }

    @Test
    fun writeDeviceCommandWithBoolPayloadForwardsBoolean() {
        val adapter = mockk<ModbusServiceAdapter>()
        val payloadSlot = slot<Any>()
        every { adapter.writeDeviceCommand(eq("WaterTank"), eq("HEAT_PUMP_OVERRIDE"), capture(payloadSlot)) } returns Mono.just(true)
        val victim = ModbusServiceImpl(adapter)
        val (responses, observer) = recordingObserver()

        victim.writeDeviceCommand(
            Command.newBuilder()
                .setDeviceName("WaterTank")
                .setCommand(com.gcs.gRPCModbusAdapter.service.DeviceCommand.HEAT_PUMP_OVERRIDE)
                .setBoolPayload(true)
                .build(),
            observer
        )

        assertThat(responses).hasSize(1)
        assertThat(responses[0].success).isTrue
        assertThat(payloadSlot.captured).isEqualTo(true)
    }

    private fun recordingObserver(): Pair<MutableList<CommandResponse>, StreamObserver<CommandResponse>> {
        val responses = mutableListOf<CommandResponse>()
        val observer = object : StreamObserver<CommandResponse> {
            override fun onNext(value: CommandResponse) { responses.add(value) }
            override fun onError(t: Throwable) { throw IllegalStateException(t) }
            override fun onCompleted() {}
        }
        return responses to observer
    }

    fun request(): Query {
        return Query
            .newBuilder()
            .addRequest(DeviceRequest
                .newBuilder()
                .setDeviceName("dummy")
                .addReadRequests(Request
                    .newBuilder()
                    .setFunctionName(com.gcs.gRPCModbusAdapter.service.DeviceFunction.TOTAL_POWER)
                    .setReadIntervalInSeconds(0)
                    .build())
                .addReadRequests(Request
                    .newBuilder()
                    .setFunctionName(com.gcs.gRPCModbusAdapter.service.DeviceFunction.CURRENT_POWER)
                    .setReadIntervalInSeconds(1)
                    .build())
                .build())
            .build()
    }

    fun response(function: DeviceFunction): DeviceResponse {
        return DeviceResponse("dummy", function, "0", "-", "Float" )
    }
}