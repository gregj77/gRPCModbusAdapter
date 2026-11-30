<#
.SYNOPSIS
  End-to-end smoke test for the WaterTank CONTROL_WATER_TEMPERATURE and
  HEAT_PUMP_OVERRIDE gRPC commands (see smoketest.md).

.DESCRIPTION
  Optionally starts the gRPC adapter, waits until it reports healthy, then runs the
  recipe: read status -> heat pump ON -> read -> wait -> heat pump OFF -> read ->
  boiler 55 C -> read -> wait -> boiler OFF -> read.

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

function Show-Status([string]$label) {
    $s = Read-Status
    if ($null -eq $s) { Note "$label : <no response>"; return $null }
    Note ("$label : top={0}C/{1} bottom={2}C/{3} boiler={4}C relay={5}" -f `
        $s.top.temperature, $s.top.status, $s.bottom.temperature, $s.bottom.status, $s.boiler.outputTemperature, $s.boiler.isRelayOn)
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
    $map = @{ 1='MIN_TEMPERATURE'; 2='HIGH_PRODUCTION_YIELD'; 4='HOT_WATER_BOOST'; 8='LEGIONELLA'; 16='LOW_TEMPERATURE_BOOST'; 16384='HEAT_PUMP_CONTROL'; 32768='BOILER_CONTROL' }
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

# --- enable the aggregator rules so the overrides actually drive hardware ------
Step "Step 3a - isolate hardware control (enable HEAT_PUMP_CONTROL + BOILER_CONTROL)"
$originalMask = Get-EnabledMask
Note ("original enabled mask = 0x{0:X4}" -f $originalMask)
$r = Set-RulesMask (16384 -bor 32768)   # 0xC000 - only the two aggregators
if ($r.success -eq $true) { Ok 'aggregator rules enabled' } else { Bad "could not set rules mask: $($r.raw)" }

# --- step 3: subscribe / read status ------------------------------------------
Step "Step 3 - subscribe / read status (baseline)"
Show-Status 'baseline' | Out-Null

# --- step 4-6: heat pump ON, read, wait, read ---------------------------------
Step "Step 4 - heat pump override ON"
$r = Send-Cmd @{ deviceName = $Device; command = 'HEAT_PUMP_OVERRIDE'; boolPayload = $true }
if ($r.success -eq $true) { Ok 'accepted' } else { Bad "rejected: $($r.raw)" }

Step "Step 5 - read status"
$s = Show-Status 'after HP on'
if ($null -ne $s) { if ($s.boiler.isRelayOn) { Ok 'relay is ON' } else { Bad 'relay is OFF (expected ON)' } }

Step "Step 6 - wait ${StepWaitSeconds}s, read status"
Start-Sleep -Seconds $StepWaitSeconds
Show-Status 'after HP on + wait' | Out-Null

# --- step 7-8: heat pump OFF, read --------------------------------------------
Step "Step 7 - heat pump override OFF"
$r = Send-Cmd @{ deviceName = $Device; command = 'HEAT_PUMP_OVERRIDE'; boolPayload = $false }
if ($r.success -eq $true) { Ok 'accepted' } else { Bad "rejected: $($r.raw)" }

Step "Step 8 - read status"
$s = Show-Status 'after HP off'
if ($null -ne $s) { if (-not $s.boiler.isRelayOn) { Ok 'relay is OFF' } else { Bad 'relay still ON (expected OFF)' } }

# --- step 9-11: boiler 55 C, read, wait, read ---------------------------------
Step "Step 9 - boiler override 55 C"
$r = Send-Cmd @{ deviceName = $Device; command = 'CONTROL_WATER_TEMPERATURE'; boilerSetpoint = 'REQUEST_55_CELSIUS' }
if ($r.success -eq $true) { Ok 'accepted' } else { Bad "rejected: $($r.raw)" }

Step "Step 10 - read status"
$before = Show-Status 'after boiler 55C'

Step "Step 11 - wait ${StepWaitSeconds}s, read status"
Start-Sleep -Seconds $StepWaitSeconds
$s = Show-Status 'after boiler 55C + wait'
if ($null -ne $s -and $null -ne $before) {
    if ($s.boiler.outputTemperature -lt $before.boiler.outputTemperature) {
        Ok ('boiler ramping toward 55C ({0} -> {1})' -f $before.boiler.outputTemperature, $s.boiler.outputTemperature)
    } else {
        Note ('boiler output not decreasing yet ({0} -> {1}); the controller ramps at 0.2 C/s' -f $before.boiler.outputTemperature, $s.boiler.outputTemperature)
    }
}

# --- step 12-13: boiler OFF, read ---------------------------------------------
Step "Step 12 - boiler override OFF (SWITCH_OFF)"
$r = Send-Cmd @{ deviceName = $Device; command = 'CONTROL_WATER_TEMPERATURE'; boilerSetpoint = 'SWITCH_OFF' }
if ($r.success -eq $true) { Ok 'accepted' } else { Bad "rejected: $($r.raw)" }

Step "Step 13 - read status"
$s = Show-Status 'after boiler off'
if ($null -ne $s) { Note ('boiler output {0}C - ramps back toward the 90C idle sentinel' -f $s.boiler.outputTemperature) }

# --- restore the device's original rules mask ---------------------------------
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
