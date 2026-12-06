package com.gcs.gRPCModbusAdapter.functions

import com.gcs.gRPCModbusAdapter.functions.args.ReadInputRegisterFunctionArgs
import com.gcs.gRPCModbusAdapter.functions.utils.MessageCRCService
import com.gcs.gRPCModbusAdapter.functions.utils.toUInt16
import com.gcs.gRPCModbusAdapter.functions.watertank.BoilerStatus
import com.gcs.gRPCModbusAdapter.functions.watertank.HeatPumpStatus
import com.gcs.gRPCModbusAdapter.functions.watertank.WaterTankCoreStatus
import com.gcs.gRPCModbusAdapter.functions.watertank.unpackTankReading
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import mu.KotlinLogging
import org.springframework.stereotype.Service
import reactor.core.scheduler.Scheduler

/**
 * Reads input registers 0..5 (core status + counters) in one FC 04 frame: both probe
 * readings, the heat-pump relay + request count, the gas-boiler state and the heating
 * progress. Response size = 3 + 2*6 + 2 = 17 bytes.
 */
@Service
class ReadWaterTankCoreStatusFunction(crcService: MessageCRCService, scheduler: Scheduler) :
    ModbusFunctionBase<ReadInputRegisterFunctionArgs, String>(crcService, 17, KotlinLogging.logger { }, scheduler) {

    override val functionName: String
        get() = FunctionName

    override fun extractValue(response: ByteArray): String {
        // data starts at index 3; input register n lives at 3 + 2*n
        fun reg(register: Int): Int = response.toUInt16(3 + 2 * register)

        val boilerRegister = reg(3)
        val rawProgress = reg(4)

        val result = WaterTankCoreStatus(
            top = unpackTankReading(reg(0)),
            bottom = unpackTankReading(reg(1)),
            heatPump = HeatPumpStatus(
                relayOn = reg(2) == 1,
                requestCount = reg(5)
            ),
            boiler = BoilerStatus(
                setpoint = boilerRegister shr 8,
                givenToBoiler = boilerRegister and 0xFF
            ),
            heatingProgress = if (rawProgress == 0xFFFF) -1 else rawProgress
        )
        return Json.encodeToString(result)
    }

    companion object {
        const val FunctionName = "ReadWaterTankCoreStatus"
    }
}
