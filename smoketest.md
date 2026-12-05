# Smoke test — boiler & heat-pump control over gRPC

End-to-end smoke test for the two WaterTank commands added in this change
(`CONTROL_WATER_TEMPERATURE` and `HEAT_PUMP_OVERRIDE`) against a live ESP32
controller on `COM3`.

The scenario: **start the gRPC service → wait for it to report healthy → subscribe
for status → toggle the heat-pump override on → read status → wait → toggle it off →
read status → request the 55 °C boiler override → read status → wait → switch it off.**

There is a ready-to-run PowerShell script that automates everything below:
[`smoketest.ps1`](smoketest.ps1). The manual recipe follows for reference.

---

## Prerequisites

| Item | Value |
| :--- | :--- |
| Device | ESP32 boiler controller on `COM3` (Modbus slave id `77`) |
| Serial | 9600 8N1, half-duplex RS485 |
| gRPC endpoint | `localhost:9090` (plaintext, server reflection on) |
| Actuator | `http://localhost:8080/actuator/health` |
| Tooling | `grpcurl` (`C:\Users\greg_\go\bin\grpcurl.exe`) |
| Profile | `watertank` |

> The `watertank` profile already lists both new commands in `deviceCommands`
> (`application-watertank.yaml`). If a device does not declare a command, the
> adapter rejects it with `Function <cmd> is not supported by <device>`.
>
> **Hardware only reacts while the aggregator rules are running.** The controller
> drives the relay and the boiler through `HEAT_PUMP_CONTROL` (bit `1<<14`) and
> `BOILER_CONTROL` (bit `1<<15`). If those rules are disabled the override
> commands are *accepted* (the Modbus write is acknowledged) but nothing moves.
> The script enables exactly those two for the duration of the test (Step 3a) and
> restores your previous mask afterwards (Step 13a).

Quick sanity check that the port exists:

```powershell
[System.IO.Ports.SerialPort]::GetPortNames()      # expect COM3 among the list
```

---

## Step 0 — build the service

```powershell
# from the repo root, using JDK 17
$env:JAVA_HOME = 'C:\Users\greg_\.jdks\openlogic-openjdk-17.0.14'
& 'D:\apache-maven-3.8.3\bin\mvn.cmd' -o clean package -DskipTests
```

Produces `gRPCModbusAdapter.Service\target\grpc-modbus-adapter-LOCAL-SNAPSHOT.jar`.

## Step 1 — start the gRPC service locally

```powershell
java -jar 'gRPCModbusAdapter.Service\target\grpc-modbus-adapter-LOCAL-SNAPSHOT.jar' --spring.profiles.active=watertank
```

Leave this running in its own terminal (it owns `COM3`).

## Step 2 — wait for it to report healthy

Poll the actuator until the overall status is `UP` (give it ~10–20 s; the first
read opens the serial port and queries the device id):

```powershell
do {
    Start-Sleep -Seconds 3
    try { $h = Invoke-RestMethod 'http://localhost:8080/actuator/health' } catch { $h = $null }
    $h | ConvertTo-Json -Depth 6
} while ($h.status -ne 'UP')
```

Expected (abridged) — both the device and the serial port report `UP`:

```json
{ "status": "UP",
  "components": {
    "ModbusDeviceHealth": { "WaterTank": { "status": "UP" } },
    "SerialPortHealth":   { "COM3":      { "status": "UP" } } } }
```

---

## Step 3a — enable the aggregator rules (isolate hardware control)

To make the test deterministic, enable **only** `HEAT_PUMP_CONTROL` and
`BOILER_CONTROL` (mask `0xC000`) and remember the current enabled mask so it can
be restored in Step 13a.

```bash
# 1) remember the current enabled mask (input register 6) - the script does this automatically
grpcurl --plaintext -d '{"request":[{"deviceName":"WaterTank","readRequests":[{"functionName":"WATER_TANK_ENABLED_RULES","readIntervalInSeconds":0}]}]}' \
  localhost:9090 com.gcs.gRPCModbusAdapter.service.ModbusDeviceService.subscribeForDeviceData

# 2) enable only the two aggregator rules
grpcurl --plaintext -d '{"deviceName":"WaterTank","command":"UPDATE_WATER_TANK_RULES","items":{"item":["HEAT_PUMP_CONTROL","BOILER_CONTROL"]}}' \
  localhost:9090 com.gcs.gRPCModbusAdapter.service.ModbusDeviceService.writeDeviceCommand
```

---

## Step 3 — subscribe for the status update

A streaming subscription (updates every 5 s — **blocks**, Ctrl-C to stop):

```bash
grpcurl --plaintext -d '{"request":[{"deviceName":"WaterTank","readRequests":[{"functionName":"WATER_TANK_COMBINED_STATUS","readIntervalInSeconds":5}]}]}' \
  localhost:9090 com.gcs.gRPCModbusAdapter.service.ModbusDeviceService.subscribeForDeviceData
```

For a scripted, one-shot read use `readIntervalInSeconds: 0` (returns one value
then completes):

```bash
grpcurl --plaintext -d '{"request":[{"deviceName":"WaterTank","readRequests":[{"functionName":"WATER_TANK_COMBINED_STATUS","readIntervalInSeconds":0}]}]}' \
  localhost:9090 com.gcs.gRPCModbusAdapter.service.ModbusDeviceService.subscribeForDeviceData
```

The `value` field is JSON:

```json
{"top":{"temperature":45.6,"status":"HIGH"},
 "bottom":{"temperature":22.5,"status":"LOW"},
 "boiler":{"outputTemperature":55.0},
 "heatPump":{"relayOn":false}}
```

> Helpers used throughout the rest of this document (PowerShell):
> ```powershell
> $grpcurl = 'C:\Users\greg_\go\bin\grpcurl.exe'
> $svc     = 'com.gcs.gRPCModbusAdapter.service.ModbusDeviceService'
> $tgt     = 'localhost:9090'
>
> function Read-Status {
>     $json = '{"request":[{"deviceName":"WaterTank","readRequests":[{"functionName":"WATER_TANK_COMBINED_STATUS","readIntervalInSeconds":0}]}]}'
>     (($json | & $grpcurl -plaintext -max-time 15 -d '@' $tgt "$svc/subscribeForDeviceData" 2>&1) -join "`n") |
>         ConvertFrom-Json | Select-Object -ExpandProperty value | ConvertFrom-Json
> }
> function Send-Cmd([string]$cmdJson) {
>     ($cmdJson | & $grpcurl -plaintext -max-time 10 -d '@' $tgt "$svc/writeDeviceCommand" 2>&1) -join ' '
> }
> ```

---

## Step 4 — toggle the heat-pump override ON

```bash
grpcurl --plaintext -d '{"deviceName":"WaterTank","command":"HEAT_PUMP_OVERRIDE","boolPayload":true}' \
  localhost:9090 com.gcs.gRPCModbusAdapter.service.ModbusDeviceService.writeDeviceCommand
```

Expected: `{"success": true}`. The heat pump relay closes; `heatPump.relayOn` becomes
`true` in the next status read.

## Step 5 — read the status

```powershell
Read-Status | ConvertTo-Json -Depth 4
```

Expected: `heatPump.relayOn == true` (heat pump relay closed, heat pump running).

## Step 6 — wait, then read the status again

```powershell
Start-Sleep -Seconds 5
Read-Status | ConvertTo-Json -Depth 4
```

## Step 7 — switch the heat-pump override OFF

```bash
grpcurl --plaintext -d '{"deviceName":"WaterTank","command":"HEAT_PUMP_OVERRIDE","boolPayload":false}' \
  localhost:9090 com.gcs.gRPCModbusAdapter.service.ModbusDeviceService.writeDeviceCommand
```

## Step 8 — read the status

```powershell
Read-Status | ConvertTo-Json -Depth 4
```

Expected: `heatPump.relayOn == false`. (With only the aggregators enabled, nothing
else requests the heat pump. If you skipped Step 3a and a rule such as
`MIN_TEMPERATURE` is active, the relay may stay on — cancelling only your own
requester id does not stop the relay while another requester still asks for it.)

---

## Step 9 — request the boiler temperature override (55 °C)

```bash
grpcurl --plaintext -d '{"deviceName":"WaterTank","command":"CONTROL_WATER_TEMPERATURE","boilerSetpoint":"REQUEST_55_CELSIUS"}' \
  localhost:9090 com.gcs.gRPCModbusAdapter.service.ModbusDeviceService.writeDeviceCommand
```

## Step 10 — read the status

```powershell
Read-Status | ConvertTo-Json -Depth 4
```

Expected: `boiler.outputTemperature` ramps toward `55.0` (the controller ramps at
0.2 °C/s, so re-read a few times). Other setpoints: `REQUEST_25_CELSIUS`,
`REQUEST_35_CELSIUS`, `REQUEST_45_CELSIUS`, `REQUEST_65_CELSIUS`,
`REQUEST_75_CELSIUS`.

## Step 11 — wait, then read the status again

```powershell
Start-Sleep -Seconds 5
Read-Status | ConvertTo-Json -Depth 4
```

## Step 12 — switch the boiler override OFF

```bash
grpcurl --plaintext -d '{"deviceName":"WaterTank","command":"CONTROL_WATER_TEMPERATURE","boilerSetpoint":"SWITCH_OFF"}' \
  localhost:9090 com.gcs.gRPCModbusAdapter.service.ModbusDeviceService.writeDeviceCommand
```

## Step 13 — read the status (verify)

```powershell
Read-Status | ConvertTo-Json -Depth 4
```

Expected: the boiler request is cancelled. As with the heat pump, the boiler keeps
running if another requester still asks for a temperature.

## Step 13a — restore the original rules mask

Re-send `UPDATE_WATER_TANK_RULES` with the mask captured in Step 3a. The example
device boots with `MIN_TEMPERATURE`, `HIGH_PRODUCTION_YIELD` and
`LOW_TEMPERATURE_BOOST`:

```bash
grpcurl --plaintext -d '{"deviceName":"WaterTank","command":"UPDATE_WATER_TANK_RULES","items":{"item":["MIN_TEMPERATURE","HIGH_PRODUCTION_YIELD","LOW_TEMPERATURE_BOOST"]}}' \
  localhost:9090 com.gcs.gRPCModbusAdapter.service.ModbusDeviceService.writeDeviceCommand
```

## Step 14 — stop the service

Press `Ctrl-C` in the service terminal (this releases `COM3`).

---

## Expected end state

* Heat pump off (own override cancelled), boiler request cancelled.
* No leftover requester: the adapter uses the fixed requester id `100`, so the
  final `HEAT_PUMP_OVERRIDE false` / `CONTROL_WATER_TEMPERATURE SWITCH_OFF`
  commands clear exactly the requests this test made.
* The device's original enabled-rules mask is restored (Step 13a).

## Recorded run (ESP32 on COM3, 2026-11-30)

```
=== Step 3a - isolate hardware control (enable HEAT_PUMP_CONTROL + BOILER_CONTROL) ===
  [INFO] original enabled mask = 0x0013
  [PASS] aggregator rules enabled
=== Step 4 - heat pump override ON ===
  [PASS] accepted
=== Step 5 - read status ===
  [INFO] after HP on : boiler=90,0C relay=True      [PASS] relay is ON
=== Step 7 - heat pump override OFF ===
  [PASS] accepted
=== Step 8 - read status ===
  [INFO] after HP off : boiler=90,0C relay=False    [PASS] relay is OFF
=== Step 9 - boiler override 55 C ===
  [PASS] accepted
=== Step 10 - read status ===
  [INFO] after boiler 55C : boiler=89,6C relay=False
=== Step 11 - wait 5s, read status ===
  [INFO] after boiler 55C + wait : boiler=88,2C relay=False
  [PASS] boiler ramping toward 55C (89,6 -> 88,2)
=== Step 12 - boiler override OFF (SWITCH_OFF) ===
  [PASS] accepted
=== Step 13 - read status ===
  [INFO] after boiler off : boiler=88,6C   (ramps back toward the 90C idle sentinel)
=== Result ===
  SMOKE TEST PASSED
```

## Troubleshooting

| Symptom | Cause / fix |
| :--- | :--- |
| Health stays `DOWN` / `SerialPortHealth.COM3 DOWN` | Port busy or wrong port — close other terminals/putty; confirm `COM3` in the sanity check. |
| `Function HEAT_PUMP_OVERRIDE is not supported by WaterTank` | Command missing from the active profile's `deviceCommands`. |
| `Failed to dial target host` | Service not up yet — finish Step 2 first. |
| `success: false` with `retries exhausted` | Device did not answer within the timeout — check wiring / slave id. |

