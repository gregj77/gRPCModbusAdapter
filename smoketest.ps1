<#
.SYNOPSIS
  End-to-end smoke test for the WaterTank gRPC commands against a live ESP32
  controller (see smoketest.md).

.DESCRIPTION
  Optionally starts the gRPC adapter, waits until it reports healthy, then runs the
  recipe: read status -> set the enabled-rules policy -> read -> feed the PV energy
  balance -> write a config parameter -> read -> reset the config override -> restore
  the original rules policy.

.EXAMPLE
  # service already running on localhost:9090
  .\smoketest.ps1

.EXAMPLE
  # start the service from a built jar, run the test, then stop it
  .\smoketest.ps1 -StartService -JarPath 'gRPCModbusAdapter.Service\target\grpc-modbus-adapter-LOCAL-SNAPSHOT.jar'
#>
param(
    [string]$Target        = 'localhost:9090',
    [string]$HealthUrl     = 'http://localhost:8080/actuator/health',
    [string]$Device        = 'WaterTank',
    [string]$Profile       = 'watertank',
    [string]$Grpcurl       = 'C:\Users\greg_\go\bin\grpcurl.exe',
    [string]$Java          = 'java',
    [string]$JarPath       = '',
    [switch]$StartService,
    [int]$HealthTimeoutSeconds = 60,
    [int]$StepWaitSeconds  = 5
)

$ErrorActionPreference = 'Continue'
$svc = 'com.gcs.gRPCModbusAdapter.service.ModbusDeviceService'
$script:failures = 0
$serviceProcess = $null

function Step([string]$msg) { Write-Host "`n=== $msg ===" -ForegroundColor Cyan }
function Ok([string]$msg)   { Write-Host "  [PASS] $msg" -ForegroundColor Green }
function Bad([string]$msg)  { Write-Host "  [FAIL] $msg" -ForegroundColor Red; $script:failures++ }
function Note([string]$msg) { Write-Host "  [INFO] $msg" -ForegroundColor Yellow }

function Send-Cmd([hashtable]$payload) {
    $json = $payload | ConvertTo-Json -Compress -Depth 6
    $raw  = ($json | & $Grpcurl -plaintext -max-time 10 -d '@' $Target "$svc/writeDeviceCommand" 2>&1) -join ' '
    try { return ($raw | ConvertFrom-Json) } catch { return [pscustomobject]@{ success = $false; raw = $raw } }
}

function Read-Status {
    $req  = @{ request = @(@{ deviceName = $Device; readRequests = @(@{ functionName = 'WATER_TANK_COMBINED_STATUS'; readIntervalInSeconds = 0 }) }) }
    $json = $req | ConvertTo-Json -Compress -Depth 6
    $raw  = ($json | & $Grpcurl -plaintext -max-time 15 -d '@' $Target "$svc/subscribeForDeviceData" 2>&1) -join "`n"
    try { return (($raw | ConvertFrom-Json).value | ConvertFrom-Json) } catch { return $null }
}

function Read-Function([string]$func) {
    $req  = @{ request = @(@{ deviceName = $Device; readRequests = @(@{ functionName = $func; readIntervalInSeconds = 0 }) }) }
    $json = $req | ConvertTo-Json -Compress -Depth 6
    $raw  = ($json | & $Grpcurl -plaintext -max-time 15 -d '@' $Target "$svc/subscribeForDeviceData" 2>&1) -join "`n"
    try { return (($raw | ConvertFrom-Json).value) } catch { return $null }
}

function Show-Status([string]$label) {
    $s = Read-Status
    if ($null -eq $s) { Note "$label : <no response>"; return $null }
    Note ("$label : top=$($s.top.temperature)C/$($s.top.status) bottom=$($s.bottom.temperature)C/$($s.bottom.status) " +
          "boiler=$($s.boiler.setpoint)->$($s.boiler.givenToBoiler)C relay=$($s.heatPump.relayOn) hpReq=$($s.heatPump.requestCount) " +
          "progress=$($s.heatingProgress) run=$('0x{0:X4}' -f [int]$s.runningRulesMask) en=$('0x{0:X4}' -f [int]$s.enabledRulesMask)")
    return $s
}

function Get-EnabledMask {
    $req  = @{ request = @(@{ deviceName = $Device; readRequests = @(@{ functionName = 'WATER_TANK_ENABLED_RULES'; readIntervalInSeconds = 0 }) }) }
    $json = $req | ConvertTo-Json -Compress -Depth 6
    $raw  = ($json | & $Grpcurl -plaintext -max-time 15 -d '@' $Target "$svc/subscribeForDeviceData" 2>&1) -join "`n"
    $rules = ($raw | ConvertFrom-Json).value | ConvertFrom-Json
    $mask = 0
    foreach ($r in $rules) { if ($r.isEnabled) { $mask = $mask -bor [int]$r.id } }
    return $mask
}

function Set-RulesMask([int]$mask) {
    $map = @{ 1='MIN_TEMPERATURE'; 2='HIGH_PRODUCTION_YIELD'; 4='HOT_WATER_BOOST'; 8='LEGIONELLA'; 16='LOW_TEMPERATURE_BOOST'; 32='HEAT_PUMP_CONTROL'; 64='BOILER_CONTROL' }
    $items = @()
    foreach ($k in $map.Keys) { if ($mask -band $k) { $items += $map[$k] } }
    return Send-Cmd @{ deviceName = $Device; command = 'UPDATE_WATER_TANK_RULES'; items = @{ item = $items } }
}

# --- optionally start the service ---------------------------------------------
if ($StartService) {
    if (-not (Test-Path $JarPath)) { throw "jar not found: $JarPath (build it first: mvn -o package -DskipTests)" }
    Step "Starting gRPC service (profile=$Profile)"
    $serviceProcess = Start-Process -FilePath $Java `
        -ArgumentList @('-jar', $JarPath, "--spring.profiles.active=$Profile") `
        -PassThru -RedirectStandardOutput 'smoketest-service.out.log' -RedirectStandardError 'smoketest-service.err.log'
    Note "started PID $($serviceProcess.Id)"
}

# --- wait for healthy ----------------------------------------------------------
Step "Waiting for $HealthUrl to report UP (timeout ${HealthTimeoutSeconds}s)"
$healthy = $false
$deadline = (Get-Date).AddSeconds($HealthTimeoutSeconds)
while ((Get-Date) -lt $deadline) {
    Start-Sleep -Seconds 3
    try {
        $h = Invoke-RestMethod $HealthUrl -TimeoutSec 5
        if ($h.status -eq 'UP') { $healthy = $true; break }
    } catch { }
}
if ($healthy) {
    Ok "service reports UP"
    try { (Invoke-RestMethod $HealthUrl -TimeoutSec 5) | ConvertTo-Json -Depth 6 | Write-Host } catch { }
} else {
    Bad "service did not become healthy within ${HealthTimeoutSeconds}s"
}

# --- baseline status + remember the enabled policy -----------------------------
Step "Step 3 - read status (baseline)"
Show-Status 'baseline' | Out-Null
$originalMask = Get-EnabledMask
Note ("original enabled mask = 0x{0:X4}" -f $originalMask)

# --- read every WaterTank read function (coverage) -----------------------------
Step "Step 3b - read every WaterTank read function"
$readFunctions = @(
    'WATER_TANK_COMBINED_STATUS', 'WATER_TANK_ACTIVE_RULES', 'WATER_TANK_ENABLED_RULES',
    'WATER_TANK_MIN_TEMP_CFG', 'WATER_TANK_HIGH_PROD_CFG', 'WATER_TANK_HOT_WATER_BOOST_CFG',
    'WATER_TANK_LOW_TEMP_BOOST_CFG', 'WATER_TANK_DISPLAY_CFG', 'WATER_TANK_BOILER_CFG', 'WATER_TANK_SYSTEM_CFG'
)
foreach ($f in $readFunctions) {
    $v = Read-Function $f
    if ($null -ne $v -and $v -ne '') { Ok "$f -> $v" } else { Bad "$f -> <no response>" }
}

# --- set the enabled-rules policy (all rules in one message) -------------------
Step "Step 4 - set the enabled-rules policy (CMD_SET_RULES_MASK, default 0x0073)"
$r = Set-RulesMask 0x0073
if ($r.success -eq $true) { Ok 'policy accepted' } else { Bad "rejected: $($r.raw)" }
$s = Show-Status 'after policy'
if ($null -ne $s) {
    if ([int]$s.enabledRulesMask -eq 0x0073) { Ok 'enabled mask is 0x0073' } else { Note ('enabled mask = 0x{0:X4}' -f [int]$s.enabledRulesMask) }
}

# --- trigger + cancel a one-shot rule (full lifecycle) -------------------------
Step "Step 4b - trigger then cancel a one-shot rule (CMD_TRIGGER_RULE / CMD_CANCEL_RULE, Legionella)"
$r = Send-Cmd @{ deviceName = $Device; command = 'TRIGGER_WATER_TANK_RULES'; items = @{ item = @('LEGIONELLA') } }
if ($r.success -eq $true) { Ok 'trigger accepted' } else { Bad "rejected: $($r.raw)" }
$r = Send-Cmd @{ deviceName = $Device; command = 'CANCEL_WATER_TANK_RULES'; items = @{ item = @('LEGIONELLA') } }
if ($r.success -eq $true) { Ok 'cancel accepted' } else { Bad "rejected: $($r.raw)" }

# --- feed the energy balance ---------------------------------------------------
Step "Step 5 - feed the PV energy balance (-700 W = exporting)"
$r = Send-Cmd @{ deviceName = $Device; command = 'NOTIFY_WATER_TANK_WITH_ENERGY_BALANCE'; intPayload = -700 }
if ($r.success -eq $true) { Ok 'accepted' } else { Bad "rejected: $($r.raw)" }
Start-Sleep -Seconds $StepWaitSeconds
Show-Status 'after energy balance' | Out-Null

# --- write a config parameter --------------------------------------------------
Step "Step 6 - write a config parameter (boilerHeatOffset = 12 C, register 250)"
$r = Send-Cmd @{ deviceName = $Device; command = 'WRITE_WATER_TANK_CFG'; configWrite = @{ paramName = 'boilerHeatOffset'; value = 12 } }
if ($r.success -eq $true) { Ok 'accepted' } else { Bad "rejected: $($r.raw)" }
$s = Show-Status 'after config write'
if ($null -ne $s) {
    if ($s.configWriteAccepted) { Ok 'config write accepted (input register 9 = 0x0000)' } else { Bad 'config write rejected (input register 9 = 0xFFFF)' }
}

# --- reset the config override -------------------------------------------------
Step "Step 7 - reset the BoilerControl config group (CMD_CLEAR_CONFIG, mask 0x0040)"
$r = Send-Cmd @{ deviceName = $Device; command = 'RESET_WATER_TANK_CFG'; intPayload = 0x0040 }
if ($r.success -eq $true) { Ok 'accepted' } else { Bad "rejected: $($r.raw)" }

# --- restore the device's original rules policy --------------------------------
if ($null -ne $originalMask) {
    Step ("Restoring original enabled mask 0x{0:X4}" -f $originalMask)
    $r = Set-RulesMask $originalMask
    if ($r.success -eq $true) { Ok 'rules mask restored' } else { Bad "could not restore rules mask: $($r.raw)" }
}

# --- teardown ------------------------------------------------------------------
if ($null -ne $serviceProcess) {
    Step "Stopping service (PID $($serviceProcess.Id))"
    Stop-Process -Id $serviceProcess.Id -Force -ErrorAction SilentlyContinue
}

Step "Result"
if ($script:failures -eq 0) { Write-Host '  SMOKE TEST PASSED' -ForegroundColor Green }
else { Write-Host "  SMOKE TEST FAILED ($script:failures failure(s))" -ForegroundColor Red }
exit $script:failures
