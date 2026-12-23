# gRPCModbusAdapter

A **Modbus RTU (RS485) ⇄ gRPC bridge**. It polls Modbus slave devices over serial
lines and exposes their data as a streaming gRPC API, and it translates gRPC
*commands* back into Modbus register writes. Configuration is declarative (YAML),
so a new meter, PLC or sensor is added without writing any code.

Typical use: a Raspberry Pi / small Linux box sits on the RS485 bus next to
electricity meters, inverters, or a custom controller (e.g. an ESP32 boiler
controller), reads them continuously, and a cloud/SCADA/home-automation service
subscribes over gRPC.

```
   Modbus RTU slaves                gRPCModbusAdapter                gRPC clients
 +-------------------+        +--------------------------+      +------------------+
 | ProductionMeter   |<--RS485| SerialPortDriver  -->    |      | Java / Go /      |
 | MainMeter         |        | ModbusDevice(Impl) -->   |<---->| grpcurl / SCADA  |
 | WaterTank (ESP32) |        | ModbusFunction (r/w)     |      | subscribe + cmd  |
 +-------------------+        | gRPC ModbusDeviceService |      +------------------+
                              +--------------------------+
```

## Contents

- [What it does](#what-it-does)
- [Architecture & modules](#architecture--modules)
- [Build & run](#build--run)
- [Public API](#public-api)
  - [gRPC service (proto)](#grpc-service-proto)
  - [Java API](#java-api)
  - [Go API](#go-api)
- [Consuming the API](#consuming-the-api)
- [Configuring devices](#configuring-devices)
- [Debugging Modbus traffic](#debugging-modbus-traffic)
- [Extending the adapter](#extending-the-adapter)
  - [Add a new device](#1-add-a-new-device)
  - [Add a health check for a device](#2-add-a-health-check-for-a-device)
  - [Add a new read (query) function](#3-add-a-new-read-query-function)
  - [Add a new command (write) function](#4-add-a-new-command-write-function)
- [Testing & CI](#testing--ci)

---

## What it does

* **Reads** Modbus registers (FC 03 / 04) on a schedule and pushes the decoded
  values to subscribers as a **server-streaming** gRPC call
  (`subscribeForDeviceData`).
* **Writes** Modbus registers (FC 06 / 16) on demand, driven by a unary gRPC call
  (`writeDeviceCommand`).
* **Health-checks** every configured serial port and device and reports them via
  Spring Boot Actuator (`/actuator/health`); metrics are on `/actuator/prometheus`.
* Is **fully declarative**: which port, which slave id, which read functions and
  which commands a device supports all come from `application-<profile>.yaml`.

## Architecture & modules

| Module | Type | Contents |
| :--- | :--- | :--- |
| `gRPCModbusAdapter.Interface` | jar | `service.proto` and the generated protobuf/gRPC Java classes (`com.gcs.gRPCModbusAdapter.service.*`). Published so Java clients can depend on it. |
| `gRPCModbusAdapter.Service` | Spring Boot app | The adapter itself: serial drivers, devices, Modbus functions, the gRPC service implementation, actuator endpoints. |
| `grpc2modbus-sdk-go` | Go module | Generated Go client SDK (`grpc2modbus`), regenerated from the proto. |

Key runtime classes (package `com.gcs.gRPCModbusAdapter`):

| Class | Responsibility |
| :--- | :--- |
| `ModbusAdapter` | Spring Boot entry point (`main`). |
| `serialPort.SerialPortDriver(Impl/V2)` | Opens the serial port, sends bytes, reads the reply, exposes `communicateAsync(ByteArray): Flux<Byte>`. |
| `devices.ModbusDeviceImpl` | One configured slave. Runs a function or a command, checks health, counts calls. |
| `functions.ModbusFunctionBase<TArgs,TResult>` | Base class for a single Modbus operation (build request -> send -> validate CRC -> decode). |
| `functions.args.FunctionArgs` + subclasses | Frame builders (`ReadFunctionArgs`, `WriteFunctionArgs`, `WriteSingleRegisterFunctionArgs`, ...). |
| `service.ModbusServiceAdapter` | Validates a requested device/function and schedules the polling flux. The first read of every subscription is staggered so parallel subscriptions do not hit the bus at once: periodic ones take 61 ms slots, the ramp is recycled once it would pass 10 s, and one-shot reads (`readIntervalInSeconds: 0`) get a random 0–100 ms delay instead. |
| `service.ModbusServiceImpl` | gRPC endpoint implementation. |
| `config.SerialPortManagementConfig` | Builds the serial drivers from `ports.entries`. |
| `config.DeviceManagementConfig` | Builds `ModbusDeviceImpl`s from `devices.entries` and registers them as beans + health contributors. |

## Build & run

Requirements: **JDK 17**, Maven (the repo is a multi-module Maven project).

```bash
# build everything (both Java modules)
mvn clean package

# run locally against the devices in the "watertank" profile
java -jar gRPCModbusAdapter.Service/target/grpc-modbus-adapter-LOCAL-SNAPSHOT.jar \
     --spring.profiles.active=watertank
```

| Endpoint | Default | Notes |
| :--- | :--- | :--- |
| gRPC | `:9090` | plaintext, **server reflection enabled** (so `grpcurl` works without `-proto`) |
| HTTP / Actuator | `:8080` | `/actuator/health`, `/actuator/prometheus` |

Profiles select the device configuration: `watertank`, `debug` (meters + water
tank on one port), `mock` (no hardware, in-memory test devices). Any profile can
be added as `application-<name>.yaml` in
`gRPCModbusAdapter.Service/src/main/resources`.

---

## Public API

The whole surface is one gRPC service with two methods. It is defined in
[`gRPCModbusAdapter.Interface/src/main/proto/service.proto`](gRPCModbusAdapter.Interface/src/main/proto/service.proto)
and consumed from Java (generated stubs) or Go (generated SDK).

### gRPC service (proto)

```proto
package com.gcs.gRPCModbusAdapter.service;

service ModbusDeviceService {
  rpc subscribeForDeviceData (Query)   returns (stream Response) { }   // server streaming
  rpc writeDeviceCommand     (Command) returns (CommandResponse) { }   // unary
}

message Query { repeated DeviceRequest request = 1; }
message DeviceRequest {
  string deviceName = 1;            // "WaterTank", "MainMeter", ...
  repeated Request readRequests = 2;
}
message Request {
  DeviceFunction functionName = 1;  // e.g. WATER_TANK_STATUS
  uint32 readIntervalInSeconds = 2; // 0 = read once and complete; N = every N s
}

message Response {
  google.protobuf.Timestamp time = 1;
  string deviceName = 2;
  DeviceFunction functionName = 3;
  string value = 4;                 // decoded value (often JSON), see below
  string dataType = 5;              // java class name of the value
  string unit = 6;                  // "kWh", "V", "A", "W", "JSON", "N/A"
}

message Command {
  string deviceName = 1;
  DeviceCommand command = 2;
  oneof payload {
    int32 intPayload = 3;           // scalar commands (energy balance, config reset)
    StringList items = 4;           // list payloads (rule names)
    ConfigWrite configWrite = 5;    // { paramName, value } for named config writes
  }
}

message CommandResponse {
  google.protobuf.Timestamp time = 1;
  optional bool success = 2;
  optional string message = 3;      // populated on failure
}
```

* **`value`** is a string. Simple values are the number as text (e.g. `"123.45"`);
  structured values are JSON (e.g. the WaterTank status object). The **`dataType`**
  and **`unit`** fields tell the client how to interpret it.
* The `DeviceFunction` and `DeviceCommand` **enums in the proto are the public
  contract**; they mirror the internal enums in the Service module (a test,
  `DeviceEnumConsistencyTest`, enforces this).

### Java API

Add the interface module as a dependency (published to GitHub Packages as
`com.gcs:grpc-modbus-adapter.interface`):

```xml
<dependency>
  <groupId>com.gcs</groupId>
  <artifactId>grpc-modbus-adapter.interface</artifactId>
  <version>1.0.43</version>   <!-- or LOCAL-SNAPSHOT when built locally -->
</dependency>
```

Generated types live in `com.gcs.gRPCModbusAdapter.service`:

| Type | Use |
| :--- | :--- |
| `ModbusDeviceServiceGrpc` | `newBlockingStub(channel)` / `newStub(channel)` + `ModbusDeviceServiceImplBase` (server side). |
| `Query`, `DeviceRequest`, `Request`, `DeviceFunction` | read subscription request. |
| `Response` | streamed data point. |
| `Command`, `DeviceCommand`, `StringList`, `ConfigWrite`, `CommandResponse` | commands. |

### Go API

Module: `github.com/gregj77/gRPCModbusAdapter/grpc2modbus-sdk-go`
(package `grpc2modbus`). Regenerate it after any proto change with
[`bash_utils/generate_go.sh`](bash_utils/generate_go.sh).

```go
import grpc2modbus "github.com/gregj77/gRPCModbusAdapter/grpc2modbus-sdk-go"

client := grpc2modbus.NewModbusDeviceServiceClient(conn)
stream, _ := client.SubscribeForDeviceData(ctx, &grpc2modbus.Query{ /* ... */ })
```

---

## Consuming the API

### grpcurl (quickest, needs server reflection — it is on by default)

```bash
# one-shot read of the water tank status (readIntervalInSeconds: 0)
grpcurl --plaintext -d '{"request":[{"deviceName":"WaterTank","readRequests":[{"functionName":"WATER_TANK_STATUS","readIntervalInSeconds":0}]}]}' \
  localhost:9090 com.gcs.gRPCModbusAdapter.service.ModbusDeviceService.subscribeForDeviceData

# stream the current power every 5 seconds
grpcurl --plaintext -d '{"request":[{"deviceName":"MainMeter","readRequests":[{"functionName":"CURRENT_POWER","readIntervalInSeconds":5}]}]}' \
  localhost:9090 com.gcs.gRPCModbusAdapter.service.ModbusDeviceService.subscribeForDeviceData

# send a command (set the enabled-rules policy - all rules in one mask)
grpcurl --plaintext -d '{"deviceName":"WaterTank","command":"UPDATE_WATER_TANK_RULES","items":{"item":["MIN_TEMPERATURE","HIGH_PRODUCTION_YIELD","LOW_TEMPERATURE_BOOST","HEAT_PUMP_CONTROL","BOILER_CONTROL"]}}' \
  localhost:9090 com.gcs.gRPCModbusAdapter.service.ModbusDeviceService.writeDeviceCommand
```

More ready-made frames are in [`docker_utils/command`](docker_utils/command) and
[`smoketest.md`](smoketest.md).

### Java client

```java
import com.gcs.gRPCModbusAdapter.service.*;
import io.grpc.ManagedChannel;
import io.grpc.ManagedChannelBuilder;
import java.util.Iterator;

ManagedChannel channel = ManagedChannelBuilder.forAddress("host", 9090)
        .usePlaintext().build();

var stub = ModbusDeviceServiceGrpc.newStub(channel);        // async / streaming
var blocking = ModbusDeviceServiceGrpc.newBlockingStub(channel);

// --- read: stream the water tank status until cancelled ---------------------
Query query = Query.newBuilder()
    .addRequest(DeviceRequest.newBuilder()
        .setDeviceName("WaterTank")
        .addReadRequests(Request.newBuilder()
            .setFunctionName(DeviceFunction.WATER_TANK_STATUS)
            .setReadIntervalInSeconds(5)))
    .build();

Iterator<Response> stream = blocking.subscribeForDeviceData(query);
while (stream.hasNext()) {
    Response r = stream.next();
    System.out.println(r.getDeviceName() + " " + r.getFunctionName() + " = "
                       + r.getValue() + " " + r.getUnit());
}

// --- write: feed the PV energy balance (-700 W = exporting) -----------------
CommandResponse resp = blocking.writeDeviceCommand(Command.newBuilder()
    .setDeviceName("WaterTank")
    .setCommand(DeviceCommand.NOTIFY_WATER_TANK_WITH_ENERGY_BALANCE)
    .setIntPayload(-700)
    .build());
System.out.println("success=" + resp.getSuccess());
```

### Go client

```go
conn, _ := grpc.NewClient("host:9090", grpc.WithTransportCredentials(insecure.NewCredentials()))
defer conn.Close()
client := grpc2modbus.NewModbusDeviceServiceClient(conn)

// read: stream the water tank status
stream, _ := client.SubscribeForDeviceData(ctx, &grpc2modbus.Query{
    Request: []*grpc2modbus.DeviceRequest{{
        DeviceName: "WaterTank",
        ReadRequests: []*grpc2modbus.Request{{
            FunctionName:          grpc2modbus.DeviceFunction_WATER_TANK_STATUS,
            ReadIntervalInSeconds: 5,
        }},
    }},
})
for {
    r, err := stream.Recv()
    if err != nil { break }
    fmt.Println(r.DeviceName, r.FunctionName, r.Value, r.Unit)
}

// write: feed the PV energy balance (-700 W = exporting)
resp, _ := client.WriteDeviceCommand(ctx, &grpc2modbus.Command{
    DeviceName: "WaterTank",
    Command:    grpc2modbus.DeviceCommand_NOTIFY_WATER_TANK_WITH_ENERGY_BALANCE,
    Payload:    &grpc2modbus.Command_IntPayload{IntPayload: -700},
})
fmt.Println("success =", resp.GetSuccess())
```

### Health & metrics

```bash
curl http://localhost:8080/actuator/health      # UP/DOWN with per-port and per-device detail
curl http://localhost:8080/actuator/prometheus  # counters: modbus_device_function_calls, serial_port_bytes_*
```

Health groups the serial ports (`managedSerialPorts`) and devices
(`modbusDevices`) as composite contributors, so you can see exactly which port or
device is failing.

---

## Configuring devices

All configuration is Spring Boot `@ConfigurationProperties` bound from YAML:
`ports.entries` (serial lines), `devices.entries` (serial Modbus slaves) and
`tcp-devices.entries` (Modbus TCP slaves). Bindings and
validation live in
[`config/SerialPortConfig.kt`](gRPCModbusAdapter.Service/src/main/kotlin/com/gcs/gRPCModbusAdapter/config/SerialPortConfig.kt).

```yaml
ports:
  entries:
    - name: COM3                 # must match a real serial port
      baudRate: 9600             # 1200..115200 (BaudRateConstraint)
      dataBits: 8                # 5..8 (DataBitsConstraint)
      parity: NONE               # NONE | ODD | EVEN | MARK | SPACE
      stopBits: STOPBITS_1       # STOPBITS_1 | STOPBITS_1_5 | STOPBITS_2
      responseWaitTimeMillis: 2000   # optional, default 2000

devices:
  entries:
    - name: WaterTank            # unique; this is the gRPC deviceName
      id: 77                     # Modbus slave id (>= 1, unique across devices)
      serialPort: COM3           # must reference a port above
      deviceFunctions: [WATER_TANK_STATUS, WATER_TANK_RULE_MASKS, WATER_TANK_RULE_STATE,
                        WATER_TANK_MIN_TEMP_CFG, WATER_TANK_HIGH_PROD_CFG, WATER_TANK_HOT_WATER_BOOST_CFG,
                        WATER_TANK_LOW_TEMP_BOOST_CFG, WATER_TANK_DISPLAY_CFG, WATER_TANK_BOILER_CFG,
                        WATER_TANK_SYSTEM_CFG]
      deviceCommands: [UPDATE_WATER_TANK_RULES, TRIGGER_WATER_TANK_RULES, CANCEL_WATER_TANK_RULES,
                       NOTIFY_WATER_TANK_WITH_ENERGY_BALANCE, WRITE_WATER_TANK_CFG, RESET_WATER_TANK_CFG]
```

Field rules (enforced at startup — an invalid config fails fast with a
`ValidationException`):

* Device **names** must be unique, and two devices cannot share a **slave id**.
* `serialPort` must reference a declared port (`name`).
* `deviceFunctions` must be non-empty; `deviceCommands` may be empty.
* A gRPC read for a function the device does not declare is rejected with
  *"Function X is not supported by Y"*; likewise for commands.

### Modbus TCP devices

The water-tank ESP32 also serves the same register map as a **Modbus TCP** server (port
502), so a device can be reached over the network instead of an RS485 line. TCP devices
live under a separate `tcp-devices.entries` key — same shape as `devices`, but the
endpoint is a `host`/`port` pair and no serial `ports` entry is involved:

```yaml
tcp-devices:
  entries:
    - name: WaterTank            # unique; this is the gRPC deviceName
      id: 77                     # echoed on the wire (>= 1, unique)
      host: 192.168.0.42         # the ESP32's IP (or an mDNS name such as watertank.local)
      port: 502                  # optional, default 502
      connectTimeoutMillis: 2000     # optional, default 2000
      responseWaitTimeMillis: 2000   # optional, default 2000
      deviceFunctions: [ ... ]   # same values as a serial device
      deviceCommands: [ ... ]    # same values as a serial device
```

A TCP device is served by [`TcpModbusDriver`](gRPCModbusAdapter.Service/src/main/kotlin/com/gcs/gRPCModbusAdapter/serialPort/TcpModbusDriver.kt),
which implements the very same [`SerialPortDriver`](gRPCModbusAdapter.Service/src/main/kotlin/com/gcs/gRPCModbusAdapter/serialPort/SerialPortDriver.kt)
contract the device/function layer already speaks: it takes the Modbus **RTU** frame the
functions build, drops the slave address + CRC, wraps the PDU in a Modbus TCP MBAP header
and sends it over a persistent socket, then reshapes the reply back into an RTU frame. The
CRC is not verified for TCP (the transport already checksums the frame), which the code
marks with the `CrcFreeTransport` marker interface. Both `DeviceFunction` and
`DeviceCommand` values, the gRPC surface and the JSON payloads are **identical** to a
serial device — only the transport differs.

### Profiles

| Profile | File | Purpose |
| :--- | :--- | :--- |
| *(default)* | `application.yaml` | empty `ports`/`devices`; only actuator config. |
| `watertank` | `application-watertank.yaml` | the ESP32 water-tank controller on `COM3`. |
| `watertank-tcp` | `application-watertank-tcp.yaml` | the same water tank over **Modbus TCP** (`tcp-devices`, host/port instead of `COM3`). |
| `debug` | `application-debug.yaml` | serial port `COM3` + the `WaterTank` device. |
| `mock` | `application-mock.yaml` | `test-devices.entries` — in-memory devices (`MainMeter` producing energy values), no hardware. |

`mock` and `debug` can be combined (e.g. `--spring.profiles.active=mock,debug`)
to run the real `WaterTank` on `COM3` together with the in-memory `MainMeter`.
Device **names must be unique across all active profiles**, so a mock device must
not reuse a name from `devices.entries`; `watertank` is a standalone alternative to `debug`.

### Available functions & commands

`deviceFunctions` values come from the internal `DeviceFunction` enum
(`devices/DeviceFunction.kt`):

| Value | Description |
| :--- | :--- |
| `DEVICE_ID` | reads the slave id (used by the health check). |
| `TOTAL_POWER`, `EXPORT_POWER`, `IMPORT_POWER`, `CURRENT_POWER` | energy-meter registers (kWh / W). |
| `CURRENT_VOLTAGE_PHASE1..3`, `CURRENT_AMPERAGE_PHASE1..3` | per-phase voltage (V) / current (A). |
| `WATER_TANK_STATUS` | core status (JSON, registers 0..5): top & bottom temperature/status, heat-pump relay + request count, gas-boiler setpoint / given-to-boiler and heating progress. |
| `WATER_TANK_RULE_MASKS` | running + enabled rule masks (JSON, registers 6..7 in one frame): one entry per rule with both `isActive` and `isEnabled`. |
| `WATER_TANK_RULE_STATE` | rule detail (JSON, registers 6..23): running/enabled masks and per-rule lifecycle state. |
| `WATER_TANK_MIN_TEMP_CFG`, `..._HIGH_PROD_CFG`, `..._HOT_WATER_BOOST_CFG`, `..._LOW_TEMP_BOOST_CFG`, `..._DISPLAY_CFG`, `..._BOILER_CFG`, `..._SYSTEM_CFG` | config groups as JSON. |

`deviceCommands` values come from `DeviceCommand` (`devices/DeviceFunction.kt`):

| Value | Payload | Description |
| :--- | :--- | :--- |
| `UPDATE_WATER_TANK_RULES` | `items` (rule names) | set the enabled-rules policy mask (all rules in one message). |
| `TRIGGER_WATER_TANK_RULES` | `items` (rule names) | start the rules now (`CMD_TRIGGER_RULE`, enabling them if needed). |
| `CANCEL_WATER_TANK_RULES` | `items` (rule names) | stop the rules but keep them enabled (`CMD_CANCEL_RULE` → `Idle`). |
| `NOTIFY_WATER_TANK_WITH_ENERGY_BALANCE` | `intPayload` (W, signed) | feed the PV/energy balance. |
| `WRITE_WATER_TANK_CFG` | `configWrite` | write a named config parameter. |
| `RESET_WATER_TANK_CFG` | `intPayload` (config group mask) | reset config overrides to defaults. |

> Normal operation has **no direct boiler/heat-pump override**: the hardware is driven only
> through the aggregator rules (`HEAT_PUMP_CONTROL` = `1<<5`, `BOILER_CONTROL` = `1<<6`),
> which are enabled/disabled with `UPDATE_WATER_TANK_RULES`. See the controller's
> `communication_interface.md` §3.
>
> The one exception is the **manual debug override** (`DEBUG_OVERRIDE` = `1<<7`): sending a
> rule mask that contains **only** that bit disables every other rule and hands the pot
> (holding register `256`) and the heat-pump relay (holding register `257`) to the
> `debugPotStep` / `debugRelayState` parameters. Release it by sending a mask without the bit.

### Water-tank config parameters (`WRITE_WATER_TANK_CFG`)

`configWrite { paramName, value }` is resolved through
[`WaterTankParamRegistry`](gRPCModbusAdapter.Service/src/main/kotlin/com/gcs/gRPCModbusAdapter/functions/watertank/paramRegistry.kt):

| `paramName` | Register | Width | Example |
| :--- | :--- | :--- | :--- |
| `minTempTrigger`, `minTempTarget` | 200, 201 | uint8 | `{"paramName":"minTempTarget","value":55}` |
| `highProdMaxTank`, `highProdMinRunTime`, `highProdConfirmationTime`, `highProdWatchdogTimeout` | 208-211 | uint8 | |
| `highProdPvThreshold` | 212 | int16 | `{"paramName":"highProdPvThreshold","value":-750}` |
| `highProdImportLimit` | 213 | int16 | |
| `hotWaterBoostTarget` | 216 | uint8 | |
| `lowTempBoostTrigger`, `lowTempBoostTarget` | 232, 233 | uint8 | |
| `boilerSensorTimeout`, `boilerEfficiencyTimeout`, `boilerHeatOffset` | 248-250 | uint8 | |
| `displayTopColdMedium`, `displayTopMediumHigh`, `displayBottomColdMedium`, `displayBottomMediumHigh` | 328-331 | uint8 | |
| `systemTopSensorOffset`, `systemBottomSensorOffset` | 332, 333 | int16 | `{"paramName":"systemTopSensorOffset","value":5}` |
| `systemLogLevel` | 334 | uint8 | |
| `debugPotStep` | 256 | uint8 | `{"paramName":"debugPotStep","value":100}` — raw MCP41010 pot step 0…255, applied only while `DEBUG_OVERRIDE` (= `1<<7`) owns the hardware |
| `debugRelayState` | 257 | uint8 | `{"paramName":"debugRelayState","value":1}` — heat-pump relay 0/1, applied only while `DEBUG_OVERRIDE` owns the hardware |

### Reading a rule's configuration

Rule configuration is read **per group, on demand** — one function per group, each a
single FC 03 frame. Map a rule to its read function:

| Rule | Read function | Registers | JSON |
| :--- | :--- | :--- | :--- |
| MinTemperature | `WATER_TANK_MIN_TEMP_CFG` | `200…201` | `{trigger, target}` |
| HighProductionYield | `WATER_TANK_HIGH_PROD_CFG` | `208…213` | `{maxTankTemp, minRunTime, confirmationTime, watchdogTimeout, pvThreshold, importLimit}` |
| HotWaterBoost | `WATER_TANK_HOT_WATER_BOOST_CFG` | `216` | `{target}` |
| LowTemperatureBoost | `WATER_TANK_LOW_TEMP_BOOST_CFG` | `232…233` | `{trigger, target}` |
| BoilerControl | `WATER_TANK_BOILER_CFG` | `248…250` | `{sensorTimeoutMin, efficiencyTimeoutMin, heatOffset}` |
| System / display | `WATER_TANK_DISPLAY_CFG` | `328…331` | `{top{coldMedium,mediumHigh}, bottom{coldMedium,mediumHigh}}` |
| System | `WATER_TANK_SYSTEM_CFG` | `332…334` | `{topSensorOffset, bottomSensorOffset, logLevel}` |

Only rules that *have* configuration appear here — `LegionellaRule` and
`HeatPumpControlRule` have none (their values are compiled in). The controller's
holding block is **sparse**, so there is no single "read all config" frame: each group
is its own read (a range that spans a gap returns Modbus exception `02`). Which of
these functions a device offers is per-device (its `deviceFunctions` list).

### Writing rule configuration — and what `success` really means

Writes go through `WRITE_WATER_TANK_CFG` **one named parameter at a time**
(`configWrite { paramName, value }` → a single FC 06 frame); there is no whole-group
JSON write. Read the group back afterwards to confirm the stored values.

> **Note — `CommandResponse.success = true` is not an acceptance verdict.** The FC 06 /
> FC 16 response only **echoes** the bytes you sent. The controller validates the value
> *after* replying and publishes the result in input register **`25`** (`0x0000` =
> accepted, `0xFFFF` = rejected → the register is reverted). The adapter does **not**
> currently expose register `25`, so treat `success` as *"frame sent and echoed"* and
> re-read the group to prove a value stuck. Cross-parameter pairs are enforced by the
> controller (`201 > 200`, `233 > 232`, `329 > 328`, `331 > 330`).

> The `mock` profile uses `test-devices.entries` instead of `ports`/`devices` and
> serves values from in-memory logic handlers
> (`devices/mock/*`), which is handy for UI/client development without hardware.

---

## Debugging Modbus traffic

Every read/command is logged by [`ModbusFunctionBase`](gRPCModbusAdapter.Service/src/main/kotlin/com/gcs/gRPCModbusAdapter/functions/ModbusFunctionBase.kt)
with a monotonic execution id (`[n]`). Write commands that carry a payload append a
human-readable summary of the request, so you can see **what** was asked for without
decoding the frame:

```
[510] 77.WATER_TANK_CMD_CONTROL function UpdateWaterTankRules - completed with 'onComplete (true)' after 143 ms
[341] 77.WATER_TANK_CMD_CONTROL function NotifyWaterTankWithEnergyBalance - completed with 'onComplete (true)' after 130 ms
```

`onComplete (true)` only means the Modbus write was **acknowledged** by the controller
(`extractValue` checks the `0x10` function-code echo) — it does **not** prove the relay or
boiler physically moved. The controller only drives the hardware while the aggregator rules
(`HEAT_PUMP_CONTROL` = `1<<5`, `BOILER_CONTROL` = `1<<6`) are enabled; without them a
demand is accepted but ignored. See [smoketest.md](smoketest.md).

### Log levels

| Level | What you get |
| :--- | :--- |
| `INFO` (default) | orchestration lines plus the `[n] ... completed ...` summary, including the requested parameter for write commands. |
| `DEBUG` | adds the assembled message ("calculated N bytes") and the decoded response of every exchange. |
| `TRACE` | adds the raw serialized request **and** response frames (space-separated hex). |

Enable it at runtime (no rebuild). The `debug` profile already sets `DEBUG` for the
`functions` package; add `--logging.level.com.gcs.gRPCModbusAdapter.functions=TRACE` to
also dump the frames:

```powershell
java -jar gRPCModbusAdapter.Service\target\grpc-modbus-adapter-LOCAL-SNAPSHOT.jar `
  --spring.profiles.active=debug `
  --logging.level.com.gcs.gRPCModbusAdapter.functions=TRACE
```

Example TRACE output for a rules-mask command (`register 1000 = commandId`, `1001-1002 = 32-bit rule mask`):

```
[n] 77.WATER_TANK_CMD_CONTROL request  frame [13 bytes]: 4d 10 03 e8 00 03 06 00 01 00 00 00 73 ...
[n] 77.WATER_TANK_CMD_CONTROL response frame [ 8 bytes]: 4d 10 03 e8 00 03 ...
```

> The `ExtendedLogging` profile (`--spring.profiles.active=...,ExtendedLogging`) writes the
> same frames as JSON `{"request":"..","response":".."}` lines to `/var/log/app/rs485.log`
> (see `CommunicationLoggerImpl`).

---

## Extending the adapter

### 1. Add a new device

If the device speaks **existing** functions/commands, this is **YAML only** — no
code:

1. Add a `ports.entries` entry if it is on a new serial line (see
   [Configuring devices](#configuring-devices)).
2. Add a `devices.entries` entry: `name` (the gRPC `deviceName`), `id` (slave id),
   `serialPort`, and the lists of `deviceFunctions` / `deviceCommands` it supports.
3. Start with that profile and confirm health:
   ```bash
   curl http://localhost:8080/actuator/health    # modbusDevices.<YourName> should be UP
   ```

If the device needs a **new** register operation, add a read/command function
first (sections 3 and 4), then list it here.

### 2. Add a health check for a device

Every device is health-checked **out of the box** — no code required:

* `SerialPortHealthIndicator` reports each serial port as UP/DOWN based on
  `SerialPortDriver.isRunning`.
* `ModbusDeviceImpl.health()` (registered as a contributor by
  `DeviceManagementConfig`) sends the `DEVICE_ID` read (`CheckStateFunction`,
  register 21) and reports **UP** only if the slave answers with its configured
  `id`; otherwise **DOWN** with an `error` detail.

```json
{ "status":"UP",
  "components":{
    "modbusDevices":   { "WaterTank": { "status":"UP" } },
    "managedSerialPorts": { "COM3":    { "status":"UP" } } } }
```

> **Port recovery (USB serial disconnect).** If the USB serial adapter is physically
> disconnected (kernel log: `disabled by hub (EMI?)`, `USB disconnect`) the underlying
> file descriptor becomes invalid and every write fails with
> `could not write all required bytes`. The V2 driver now detects this, drops the port
> and re-opens it (`retryWhen` every 5 s), and the port reports `OUT_OF_SERVICE` in the
> meantime - so the adapter recovers automatically **as long as the device node is
> available again**. When the adapter runs inside a container the node may reappear
> under a different name after re-enumeration (e.g. `ttyUSB0` → `ttyUSB1`); the
> container then has to be recreated so the device mapping is re-bound (see the udev
> tip in the project's deployment notes).

> **Transient frame loss.** A single dropped RS-485 frame (collision, bus turnaround, a
> busy slave) normally recovers on its own: `CheckError` (CRC / device id) and
> `SerialPortTimeoutException` are retried up to **3** times with an exponential back-off
> (300 ms → 600 ms → 1200 ms), and every call is bounded by a 10 s `timeout`. Tune
> `MAX_RETRIES` / `INITIAL_RETRY_DELAY_MS` / `MAX_RETRY_DELAY_MS` / `RESPONSE_TIMEOUT` in
> `ModbusFunctionBase` if your bus needs longer (keep `RESPONSE_TIMEOUT` above the sum of
> the attempt times plus the delays).

**To add a *custom* health check** (e.g. "the tank temperature must be sane"),
add a Spring bean implementing `ReactiveHealthIndicator`. Actuator picks it up
automatically under its bean name:

```kotlin
package com.gcs.gRPCModbusAdapter.health

import com.gcs.gRPCModbusAdapter.devices.ModbusDevice
import com.gcs.gRPCModbusAdapter.devices.DeviceFunction
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.boot.actuate.health.Health
import org.springframework.boot.actuate.health.ReactiveHealthIndicator
import org.springframework.stereotype.Component
import reactor.core.publisher.Mono

@Component("waterTankSanity")                       // appears under /actuator/health as "waterTankSanity"
class WaterTankSanityHealth(@Qualifier("WaterTank") private val device: ModbusDevice) : ReactiveHealthIndicator {
    override fun health(): Mono<Health> =
        device.queryDevice(DeviceFunction.WATER_TANK_STATUS)
            .map { resp -> Health.up().withDetail("status", resp.data).build() }
            .onErrorResume { err -> Mono.just(Health.down().withDetail("error", err.message).build()) }
}
```

If you want it grouped with the device, contribute it to the
`DeviceHealthContributor` map instead (see `DeviceManagementConfig`). To exercise
it in a unit test, mock the `ModbusDevice` exactly like
`health/DeviceHealthIndicatorTest` does.

### 3. Add a new read (query) function

A read is a `ModbusFunctionBase<TArgs, TResult>` plus a small `Args` frame
builder. Worked example: read a 16-bit *pressure* register (FC 03) and expose it
as a float.

**a) Register id** — if the address is new, add it to
`functions/args/RegisterId.kt`:
```kotlin
PRESSURE(0x50),
```

**b) Proto enum** — add the value to `enum DeviceFunction` in
`gRPCModbusAdapter.Interface/src/main/proto/service.proto`:
```proto
PRESSURE = 19;
```
Then rebuild (regenerates Java) and, if you ship the Go SDK, run
`bash_utils/generate_go.sh`.

**c) Internal enum** — add the entry to `devices/DeviceFunction.kt`
(`functionName` is the *service bean key*, `unit` is returned to clients):
```kotlin
PRESSURE("pressure", RegisterId.PRESSURE, "bar", ReadPressureFunction.FunctionName),
```

**d) Args (frame builder)** — create
`functions/args/ReadPressureFunctionArgs.kt`. `ReadFunctionArgs` already sets
FC 03 and "1 register"; the size argument is
`3 (header) + 2*registers + 2 (CRC)`:
```kotlin
class ReadPressureFunctionArgs(driver: SerialPortDriver, deviceId: Byte, registerId: RegisterId) :
    ReadFunctionArgs(driver, deviceId, registerId, 7)      // 1 register -> 3 + 2 + 2
```
(For several registers use `ReadHoldingRegisterFunctionArgs(driver, deviceId, reg, count)`,
for input registers `ReadInputRegisterFunctionArgs(...)`, and size `5 + 2*count`.)

**e) Function** — create `functions/ReadPressureFunction.kt`:
```kotlin
@Service
class ReadPressureFunction(crcService: MessageCRCService, scheduler: Scheduler) :
    ModbusFunctionBase<ReadPressureFunctionArgs, Float>(crcService, 7, KotlinLogging.logger {}, scheduler) {

    override val functionName: String get() = FunctionName
    // response[0..2] = addr, FC, byteCount; data starts at index 3
    override fun extractValue(response: ByteArray): Float = response.toUInt16(3) / 10.0f

    companion object { const val FunctionName = "ReadPressure" }
}
```

**f) Wire it into the query map** — in `devices/DeviceFunction.kt` add a query
function and register it in `NativeFunctionQuery`:
```kotlin
private fun queryPressure(sender: ModbusDeviceImpl): Mono<DeviceResponse> {
    val function = sender.functionServices[ReadPressureFunction.FunctionName] as ReadPressureFunction
    return function
        .execute(ReadPressureFunctionArgs(sender.port, sender.deviceId, RegisterId.PRESSURE))
        .map { DeviceResponse(sender.name, DeviceFunction.PRESSURE, it.toString(), it.javaClass.name, DeviceFunction.PRESSURE.unit) }
}

internal val NativeFunctionQuery = mapOf(
    // ...existing entries...
    DeviceFunction.PRESSURE to ::queryPressure,
)
```

**g) Enable it on the device** — add `PRESSURE` to that device's
`deviceFunctions` in the profile YAML.

**h) Test** — copy `ReadTotalPowerFunctionTest` (mock the `SerialPortDriver` and
CRC service, assert `extractValue`), and `DeviceEnumConsistencyTest` will fail
until the proto enum exists.

> **Sizing tip:** `responseMessageSize` passed to `ModbusFunctionBase` must equal
> the exact number of bytes the slave returns, because `execute()` collects that
> many bytes before validating CRC. Formula: `3 + 2*registerCount + 2`.

### 4. Add a new command (write) function

A command is a `ModbusFunctionBase<TArgs, Boolean>` (the result is just
"acknowledged or not"). Worked example: a `SET_MAX_POWER` command that writes one
holding register (FC 06) from an `intPayload`.

**a) Proto enum** — add to `enum DeviceCommand` in `service.proto`:
```proto
SET_MAX_POWER = 7;
```
Rebuild to regenerate the Java stubs (and regenerate the Go SDK if used).

**b) Internal enum** — add to `devices/DeviceFunction.kt`:
```kotlin
SET_MAX_POWER("setMaxPower", RegisterId.MAX_POWER, SetMaxPowerFunction.FunctionName),
```
(`registerId` is informational here; the frame uses the register passed to the Args.)

**c) Args (frame builder)**
* *Single register (FC 06):* reuse `WriteSingleRegisterFunctionArgs(driver, deviceId, registerId, value)` — no new class.
* *Multi-register command block (FC 16):* create a `WriteFunctionArgs` subclass
  that produces the 6-byte payload, mirroring
  [`WriteEnergyBalanceRuleArgs`](gRPCModbusAdapter.Service/src/main/kotlin/com/gcs/gRPCModbusAdapter/functions/args/WriteEnergyBalanceRuleArgs.kt):
  ```kotlin
  class WriteSetMaxPowerArgs(driver: SerialPortDriver, deviceId: Byte, watts: Int) :
      WriteFunctionArgs(driver, deviceId, RegisterId.MAX_POWER, watts.toCommandBlockPayload())
  ```
  (payload layout is `[cmdIdHi, cmdIdLo, dataHi..dataLo]`; see
  `functions/watertank/payloads.kt` for examples.)

**d) Function** — create `functions/SetMaxPowerFunction.kt`. `extractValue` just
confirms the Modbus echo:
```kotlin
@Service
class SetMaxPowerFunction(crcService: MessageCRCService, scheduler: Scheduler) :
    ModbusFunctionBase<WriteSingleRegisterFunctionArgs, Boolean>(crcService, 8, KotlinLogging.logger {}, scheduler) {

    override val functionName: String get() = FunctionName
    override fun extractValue(response: ByteArray): Boolean = response[1] == Constants.WRITE_SINGLE_REGISTER

    companion object { const val FunctionName = "SetMaxPower" }
}
```

**e) Handler + mapping** — add a handler and register it in `NativeCommands`
(`devices/DeviceFunction.kt`). The `data` cast must match the payload type routed
by `ModbusServiceImpl`:
```kotlin
private fun executeCmdSetMaxPower(sender: ModbusDeviceImpl, watts: Int): Mono<Boolean> {
    val function = sender.functionServices[DeviceCommand.SET_MAX_POWER.functionServiceName] as SetMaxPowerFunction
    return function.execute(WriteSingleRegisterFunctionArgs(sender.port, sender.deviceId, RegisterId.MAX_POWER, watts))
}

internal val NativeCommands = mapOf(
    // ...existing entries...
    DeviceCommand.SET_MAX_POWER to { device, data -> executeCmdSetMaxPower(device, data as Int) },
)
```

**f) Payload routing (only for a new payload type)** — `ModbusServiceImpl`
translates the proto `oneof` into the internal payload `Any`. Existing cases cover
`intPayload`, `items` and `configWrite`. If your command needs a *new* payload shape,
add it to the `Command.oneof` in the proto and a branch in
`ModbusServiceImpl.writeDeviceCommandInternal`:
```kotlin
Command.PayloadCase.INTPAYLOAD -> request.intPayload          // -> data as Int
Command.PayloadCase.ITEMS      -> request.items.itemList.map { it }  // -> data as List<String>
```

**g) Enable it on the device** — add `SET_MAX_POWER` to that device's
`deviceCommands` in the profile YAML (otherwise the adapter rejects it with
*"... is not supported by ..."*).

**h) Test** — mirror `WriteWaterTankConfigFunctionTest` /
`DeviceFunctionsTest`: assert the exact request bytes, the `extractValue` on a
valid echo, CRC-failure handling, and that `NativeCommands` builds the right
frame. `DeviceEnumConsistencyTest` enforces that every `NativeCommands` key has a
matching proto enum constant.

---

## Testing & CI

```bash
mvn test                       # unit tests
mvn test jacoco:report         # + coverage report at gRPCModbusAdapter.Service/target/site/jacoco/
```

* Tests use **JUnit 5 + MockK + AssertJ**; functions are tested by mocking the
  `SerialPortDriver` and CRC service and asserting the exact wire bytes.
* `DeviceEnumConsistencyTest` keeps the internal enums and the proto enums in
  sync (it fails if you add an internal function/command without the proto value).
* CI (`.github/workflows/maven.yml`) builds on JDK 17, publishes to GitHub
  Packages, runs SonarCloud, and (on `main`) pushes the Docker image.
* Docker: `docker_utils/docker-compose.yml` runs the published image with a
  mounted `application-home.yaml` and a mapped serial device.

## License

This repository does not currently ship a `LICENSE` file. Add one before
distributing or publishing the artifacts.