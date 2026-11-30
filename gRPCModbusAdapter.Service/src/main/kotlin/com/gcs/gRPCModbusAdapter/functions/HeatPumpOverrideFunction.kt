package com.gcs.gRPCModbusAdapter.functions

import com.gcs.gRPCModbusAdapter.functions.args.WriteHeatPumpCommandArgs
import com.gcs.gRPCModbusAdapter.functions.utils.MessageCRCServiceImpl
import mu.KotlinLogging
import org.springframework.stereotype.Service
import reactor.core.scheduler.Scheduler

@Service
class HeatPumpOverrideFunction(crcService: MessageCRCServiceImpl, scheduler: Scheduler)
: ModbusFunctionBase<WriteHeatPumpCommandArgs, Boolean>(crcService, 8, KotlinLogging.logger{ }, scheduler) {
    override fun extractValue(response: ByteArray): Boolean {
        return response[1] == 0x10.toByte();
    }

    override val functionName: String
        get() = FunctionName

    companion object {
        const val FunctionName = "HeatPumpOverride"
    }
}
