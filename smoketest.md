# Smoke test — water-tank control over gRPC

End-to-end smoke test for the WaterTank gRPC commands against a live ESP32 controller
on `COM3`. It exercises the full command surface the adapter exposes after the rule
re-organisation: **read status → set the enabled-rules policy → feed the PV energy
balance → write a config parameter → reset a config group**, and finally restores the
device's original rules policy.

> The controller has **no direct boiler/heat-pump override** any more. It drives the
> hardware only through the aggregator rules `HEAT_PUMP_CONTROL` (bit `1<<5`) and
> `BOILER_CONTROL` (bit `1<<6`); those are enabled/disabled with the whole-mask
> `UPDATE_WATER_TANK_RULES` command. See the controller's `communication_interface.md` §3.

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

> The `watertank` profile lists the commands in `deviceCommands`
> (`application-watertank.yaml`). If a device does not declare a command, the adapter
> rejects it with `Function <cmd> is not supported by <device>`.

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

Poll the actuator until the overall status is `UP` (give it ~10–20 s):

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

## Step 3 — read the status (core / rules / configuration)

Reads are split: the **core** status, the **rule** detail and the **configuration**
groups are separate frames, so you only pull what you need.

**Core status** — `WATER_TANK_STATUS` (registers 0..6: temperatures, heat-pump relay +
request count, boiler, heating progress). A one-shot read (`readIntervalInSeconds: 0`)
returns one value then completes:

```bash
grpcurl --plaintext -d '{"request":[{"deviceName":"WaterTank","readRequests":[{"functionName":"WATER_TANK_STATUS","readIntervalInSeconds":0}]}]}' \
  localhost:9090 com.gcs.gRPCModbusAdapter.service.ModbusDeviceService.subscribeForDeviceData
```

```json
{"top":{"temperature":21.4,"status":"LOW"},
 "bottom":{"temperature":19.9,"status":"LOW"},
 "heatPump":{"relayOn":true,"requestCount":2},
 "boiler":{"setpoint":90,"givenToBoiler":90},
 "heatingProgress":-1}
```

`heatingProgress` is `-1` after a safety stop (`0xFFFF`).

**Rule detail** — `WATER_TANK_RULE_STATE` (registers 6..23: running/enabled masks +
per-rule state):

```bash
grpcurl --plaintext -d '{"request":[{"deviceName":"WaterTank","readRequests":[{"functionName":"WATER_TANK_RULE_STATE","readIntervalInSeconds":0}]}]}' \
  localhost:9090 com.gcs.gRPCModbusAdapter.service.ModbusDeviceService.subscribeForDeviceData
```

```json
{"runningRulesMask":51,
 "enabledRulesMask":115,
 "ruleStates":[{"id":1,"name":"MIN_TEMPERATURE","state":"RUNNING"},
               {"id":32,"name":"HEAT_PUMP_CONTROL","state":"RUNNING"}]}
```

For just the masks use `WATER_TANK_RULE_MASKS` (running + enabled in one read, input
registers 6..7); the **configuration** groups are their own reads (see
[`docker_utils/command`](docker_utils/command)).

> Helpers used throughout the rest of this document (PowerShell):
> ```powershell
> $grpcurl = 'C:\Users\greg_\go\bin\grpcurl.exe'
> $svc     = 'com.gcs.gRPCModbusAdapter.service.ModbusDeviceService'
> $tgt     = 'localhost:9090'
>
> function Read-Status {
>     $json = '{"request":[{"deviceName":"WaterTank","readRequests":[{"functionName":"WATER_TANK_STATUS","readIntervalInSeconds":0}]}]}'
>     (($json | & $grpcurl -plaintext -max-time 15 -d '@' $tgt "$svc/subscribeForDeviceData" 2>&1) -join "`n") |
>         ConvertFrom-Json | Select-Object -ExpandProperty value | ConvertFrom-Json
> }
> function Send-Cmd([string]$cmdJson) {
>     ($cmdJson | & $grpcurl -plaintext -max-time 10 -d '@' $tgt "$svc/writeDeviceCommand" 2>&1) -join ' '
> }
> ```

`smoketest.ps1` also reads **every** read function once (Step 3b) so the whole read
surface is exercised: `WATER_TANK_STATUS`, `WATER_TANK_RULE_MASKS`, `WATER_TANK_RULE_STATE`,
and the config groups
`WATER_TANK_MIN_TEMP_CFG`, `WATER_TANK_HIGH_PROD_CFG`, `WATER_TANK_HOT_WATER_BOOST_CFG`,
`WATER_TANK_LOW_TEMP_BOOST_CFG`, `WATER_TANK_DISPLAY_CFG`, `WATER_TANK_BOILER_CFG`,
`WATER_TANK_SYSTEM_CFG`.

---

## Step 4 — set the enabled-rules policy (all rules in one message)

`UPDATE_WATER_TANK_RULES` sends the **whole** policy mask (`CMD_SET_RULES_MASK`). The
default policy `0x0073` is MinTemperature + HighProductionYield + LowTemperatureBoost +
HeatPumpControl + BoilerControl:

```bash
grpcurl --plaintext -d '{"deviceName":"WaterTank","command":"UPDATE_WATER_TANK_RULES","items":{"item":["MIN_TEMPERATURE","HIGH_PRODUCTION_YIELD","LOW_TEMPERATURE_BOOST","HEAT_PUMP_CONTROL","BOILER_CONTROL"]}}' \
  localhost:9090 com.gcs.gRPCModbusAdapter.service.ModbusDeviceService.writeDeviceCommand
```

Expected: `{"success": true}`. The enabled mask (`isEnabled` in `WATER_TANK_RULE_MASKS`, or
`enabledRulesMask` in `WATER_TANK_RULE_STATE`) then reads `123` (`0x0073`), and the
aggregators appear as `RUNNING` in `ruleStates`.

## Step 4b — trigger then cancel a rule (lifecycle)

`TRIGGER_WATER_TANK_RULES` starts the rules in the list now (`CMD_TRIGGER_RULE`,
enabling them if needed); `CANCEL_WATER_TANK_RULES` stops them but keeps them enabled
(`CMD_CANCEL_RULE` → `Idle`, persisted). Both take the rule names as `items`:

```bash
grpcurl --plaintext -d '{"deviceName":"WaterTank","command":"TRIGGER_WATER_TANK_RULES","items":{"item":["LEGIONELLA"]}}' \
  localhost:9090 com.gcs.gRPCModbusAdapter.service.ModbusDeviceService.writeDeviceCommand
grpcurl --plaintext -d '{"deviceName":"WaterTank","command":"CANCEL_WATER_TANK_RULES","items":{"item":["LEGIONELLA"]}}' \
  localhost:9090 com.gcs.gRPCModbusAdapter.service.ModbusDeviceService.writeDeviceCommand
```

Expected: `{"success": true}` for both. In the status read the Legionella `ruleStates`
entry flips to `RUNNING` then to `IDLE`.

## Step 5 — feed the PV energy balance

```bash
grpcurl --plaintext -d '{"deviceName":"WaterTank","command":"NOTIFY_WATER_TANK_WITH_ENERGY_BALANCE","intPayload":-700}' \
  localhost:9090 com.gcs.gRPCModbusAdapter.service.ModbusDeviceService.writeDeviceCommand
```

Expected: `{"success": true}`. Negative = exporting (may start the heat pump), positive =
importing (stops it). Keep sending it faster than the HighProd watchdog (register `211`).

## Step 6 — write a config parameter

```bash
grpcurl --plaintext -d '{"deviceName":"WaterTank","command":"WRITE_WATER_TANK_CFG","configWrite":{"paramName":"boilerHeatOffset","value":12}}' \
  localhost:9090 com.gcs.gRPCModbusAdapter.service.ModbusDeviceService.writeDeviceCommand
```

Expected: `{"success": true}`. Confirm the write by reading the group back
(`WATER_TANK_BOILER_CFG` → `heatOffset`); a rejected value is reverted automatically.

## Step 7 — reset a config group

`RESET_WATER_TANK_CFG` resets the config groups selected by a bit mask
(`CMD_CLEAR_CONFIG`); bit 6 (`0x0040`) is the BoilerControl group (`248…250`), `0xFFFF`
clears everything:

```bash
grpcurl --plaintext -d '{"deviceName":"WaterTank","command":"RESET_WATER_TANK_CFG","intPayload":64}' \
  localhost:9090 com.gcs.gRPCModbusAdapter.service.ModbusDeviceService.writeDeviceCommand
```

## Step 8 — restore the original policy and stop the service

Re-send `UPDATE_WATER_TANK_RULES` with the mask captured in Step 3, then `Ctrl-C` the
service terminal (this releases `COM3`).

---

## Expected end state

* The device's original enabled-rules policy is restored.
* No leftover config override from the test (the BoilerControl group is reset).
* The service is stopped and `COM3` is free.

## Troubleshooting

| Symptom | Cause / fix |
| :--- | :--- |
| Health stays `DOWN` / `SerialPortHealth.COM3 DOWN` | Port busy or wrong port — close other terminals/putty; confirm `COM3` in the sanity check. |
| `Function <cmd> is not supported by WaterTank` | Command missing from the active profile's `deviceCommands`. |
| `Failed to dial target host` | Service not up yet — finish Step 2 first. |
| `success: false` with `retries exhausted` | Device did not answer within the timeout — check wiring / slave id. |
| Heat pump / boiler never moves although the demand rules are `RUNNING` | The aggregator rules (`HEAT_PUMP_CONTROL` = `1<<5`, `BOILER_CONTROL` = `1<<6`) are disabled — re-enable them with `UPDATE_WATER_TANK_RULES` (mask `0x0060` or the default `0x0073`). |
| A command appears to be ignored | The controller rejects internal-only command ids — verify the command is listed in the device's `deviceCommands` (see `communication_interface.md` §3.2). |
