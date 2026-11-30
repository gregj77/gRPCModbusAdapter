package com.gcs.gRPCModbusAdapter.functions

import com.gcs.gRPCModbusAdapter.functions.args.Constants
import com.gcs.gRPCModbusAdapter.functions.args.WriteSingleRegisterFunctionArgs
import com.gcs.gRPCModbusAdapter.functions.utils.MessageCRCService
import mu.KotlinLogging
import org.springframework.stereotype.Service
import reactor.core.scheduler.Scheduler

@Service
class WriteWaterTankConfigFunction(crcService: MessageCRCService, scheduler: Scheduler) :
    ModbusFunctionBase<WriteSingleRegisterFunctionArgs, Boolean>(crcService, 8, KotlinLogging.logger { }, scheduler) {

    override val functionName: String
        get() = FunctionName

    override fun extractValue(response: ByteArray): Boolean = response[1] == Constants.WRITE_SINGLE_REGISTER

    companion object {
        const val FunctionName = "WriteWaterTankConfig"
    }
}
