$ErrorActionPreference = 'Continue'
$grpcurl = 'C:\Users\greg_\go\bin\grpcurl.exe'
$svc     = 'com.gcs.gRPCModbusAdapter.service.ModbusDeviceService'
$tgt     = 'localhost:9090'
$csv     = 'd:\src\gRPCModbusAdapter\hptest.csv'
$done    = 'd:\src\gRPCModbusAdapter\hptest.done'

Remove-Item $done -ErrorAction SilentlyContinue
'time,phase,balance,hpRuleEnabled,hpRuleActive,hpCtrlActive,relay,topTemp,topStatus,botTemp,botStatus' | Set-Content $csv

function Send-Balance([int]$w) {
    $json = '{"deviceName":"WaterTank","command":"NOTIFY_WATER_TANK_WITH_ENERGY_BALANCE","intPayload":' + $w + '}'
    $r = ($json | & $grpcurl -plaintext -max-time 10 -d '@' $tgt $svc/writeDeviceCommand 2>&1) -join ' '
    return ($r -match 'success')
}

function Get-Value([string]$func) {
    $json = '{"request":[{"deviceName":"WaterTank","readRequests":[{"functionName":"' + $func + '","readIntervalInSeconds":0}]}]}'
    $r = ($json | & $grpcurl -plaintext -max-time 15 -d '@' $tgt $svc/subscribeForDeviceData 2>&1) -join "`n"
    try { return ($r | ConvertFrom-Json).value } catch { return $null }
}

$start          = Get-Date
$exportPhaseSec = 400      # ~6.7 min of PV export  (confirmation needs 5 min)
$totalSec       = 2400     # 40 min total
$powerEverySec  = 20
$statusEverySec = 29

$lastPower  = $start.AddMinutes(-10)
$lastStatus = $start.AddMinutes(-10)

while ($true) {
    $now     = Get-Date
    $elapsed = ($now - $start).TotalSeconds
    if ($elapsed -ge $totalSec) { break }

    $phase   = if ($elapsed -lt $exportPhaseSec) { 'EXPORT' } else { 'IMPORT' }
    $balance = if ($phase -eq 'EXPORT') { -1500 } else { 1500 }

    if (($now - $lastPower).TotalSeconds -ge $powerEverySec) {
        Send-Balance $balance | Out-Null
        $lastPower = $now
    }

    if (($now - $lastStatus).TotalSeconds -ge $statusEverySec) {
        $st = Get-Value 'WATER_TANK_COMBINED_STATUS' | ConvertFrom-Json
        $ac = Get-Value 'WATER_TANK_ACTIVE_RULES'    | ConvertFrom-Json
        $en = Get-Value 'WATER_TANK_ENABLED_RULES'   | ConvertFrom-Json
        $hpRuleActive = ($ac | Where-Object { $_.id -eq 2 }).isActive          # HIGH_PRODUCTION_YIELD running?
        $hpRuleEnabled = ($en | Where-Object { $_.id -eq 2 }).isEnabled
        $hpCtrlActive = ($ac | Where-Object { $_.id -eq 16384 }).isActive      # HEAT_PUMP_CONTROL running (drives relay)?
        $relay = $st.boiler.isRelayOn
        $topT = $st.top.temperature;     $topS = $st.top.status
        $botT = $st.bottom.temperature;  $botS = $st.bottom.status
        $stamp = $now.ToString('HH:mm:ss')
        "$stamp,$phase,$balance,$hpRuleEnabled,$hpRuleActive,$hpCtrlActive,$relay,$topT,$topS,$botT,$botS" | Add-Content $csv
        $lastStatus = $now
    }

    Start-Sleep -Milliseconds 1000
}
'done' | Set-Content $done
