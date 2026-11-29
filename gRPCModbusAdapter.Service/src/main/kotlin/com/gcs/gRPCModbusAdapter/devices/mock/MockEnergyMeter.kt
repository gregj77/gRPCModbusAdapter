package com.gcs.gRPCModbusAdapter.devices.mock

import com.gcs.gRPCModbusAdapter.devices.DeviceFunction
import com.gcs.gRPCModbusAdapter.devices.DeviceResponse


interface MockQueryLogicHandler {

    val function: DeviceFunction
    fun queryDevice(deviceName: String): DeviceResponse


}
class CurrentPowerQueryHandler : MockQueryLogicHandler {
    var position = 0
    val powerValues = listOf(
        // --- FAZA 1: OCZEKIWANIE (Bezczynność) ---
        // Balans dodatni lub powyżej progu -700W. Nic się nie dzieje.
        150, 80, -200, 10, -500,

        // --- FAZA 2: POTWIERDZENIE PRODUKCJI (5 minut) ---
        // Musimy utrzymać <= -700W przez min. 7 odczytów (7 * 45s = 5m 15s)
        // Reguła ustawi _productionStartTime przy pierwszym -750.
        -750, -820, -710, -890, -760, -805, -740, -815,

        // --- FAZA 3: AKTYWACJA I PRACA MINIMALNA (30 minut) ---
        // Tutaj reguła wywoła activate(). Balans skacze w górę, bo HP startuje.
        // Przez kolejne 40 odczytów (30 min / 45s) reguła nie odpuści,
        // nawet jeśli import będzie wysoki.
        200, 150, 450, 300, 180, 220,  200, 150, 450, 300, 180, 220, 200, 150, 450, 300, 180, 220, 200, 150, 450,
        300, 180, 220, 200, 150, 450, 300, 180, 220, 200, 150, 450, 300, 180, 220, 200, 150, 450, 300, 180, 220,
        200, 150, 450, 300, 180, 220, 200, 150, 450, 300, 180, 220, 200, 150, 450, 300, 180, 220, 200, 150, 450,
        300, 180, 220, 200, 150, 450, 300, 180, 220,  200, 150, 450, 300, 180, 220,

        // --- FAZA 4: MOŻLIWOŚĆ WYŁĄCZENIA ---
        // Minęło 30 minut. Teraz przekroczenie IMPORT_LIMIT_THRESHOLD (1000W)
        // lub osiągnięcie temperatury spowoduje wyłączenie.
        1100, 1250, 1350, 1300, 1100, 1250, 1350, 1300, 1100, 1250, 1350, 1300,1100, 1250, 1350, 1300,
        1100, 1250, 1350, 1300,1100, 1250, 1350, 1300, 1100, 1250, 1350, 1300, 1100, 1250, 1350, 1300, 1100, 1250, 1350,
        1300, 1100, 1250, 1350, 1300, 1100, 1250, 1350, 1300, 1100, 1250, 1350, 1300, 1100, 1250, 1350, 1300,
    )
    override var function: DeviceFunction = DeviceFunction.CURRENT_POWER

    override fun queryDevice(deviceName: String): DeviceResponse {
        return DeviceResponse(
            deviceName = deviceName,
            function = function,
            data = powerValues[position++ % powerValues.size].toString(),
            dataType = "int",
            unit = "W"
        )
    }
}

