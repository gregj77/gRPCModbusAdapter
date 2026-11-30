# Raw Modbus RTU helper for the ESP32 water-tank controller (slave 77).
#
# The adapter's gRPC API cannot write arbitrary ids into the holding-register
# command channel (hreg 1000-1002), because its three write payloads hard-code
# command ids 1 (CMD_SET_RULES_MASK), 2 (CMD_CLEAR_CONFIG) and 102
# (CMD_NOTIFY_ENERGY_BALANCE). This script writes that channel directly.
#
# Usage:
#   .\modbus_raw.ps1 -Dump                          # read-only state dump
#   .\modbus_raw.ps1 -CmdId 1  -CmdData 0x8013      # CMD_SET_RULES_MASK
#   .\modbus_raw.ps1 -CmdId 35 -CmdData 0           # CMD_BOILER_35_DEGREES (ruleId 0)
#   .\modbus_raw.ps1 -CmdId 90 -CmdData 0           # CMD_BOILER_OFF (cancel request)

param(
    [string]$Port = 'COM3',
    [int]$Baud = 9600,
    [int]$SlaveId = 77,
    [int]$CmdId = -1,
    [int]$CmdData = 0,
    [switch]$Dump,
    [int]$Watch = 0,
    [int]$IntervalMs = 1000,
    [int]$ExtraCmdId = -1,
    [int]$ExtraCmdData = 0
)

$HREG_CMD_TYPE     = 1000
$HREG_CMD_HIGH     = 1001
$HREG_CMD_LOW      = 1002
$IREG_ACTIVE_RULES = 3
$IREG_ENABLED_RULES = 6

function Get-Crc16([byte[]]$data) {
    $crc = 0xFFFF
    foreach ($b in $data) {
        $crc = $crc -bxor $b
        for ($i = 0; $i -lt 8; $i++) {
            if (($crc -band 1) -ne 0) { $crc = ($crc -shr 1) -bxor 0xA001 } else { $crc = $crc -shr 1 }
        }
    }
    return ($crc -band 0xFFFF)
}

function New-Frame([byte[]]$pdu) {
    $body = @([byte]$SlaveId) + $pdu
    $crc  = Get-Crc16 $body
    return $body + [byte]($crc -band 0xFF) + [byte](($crc -shr 8) -band 0xFF)
}

function Invoke-Rtu([byte[]]$frame) {
    $sp.DiscardInBuffer()
    $sp.Write($frame, 0, $frame.Length)
    Start-Sleep -Milliseconds 400
    $n = $sp.BytesToRead
    if ($n -eq 0) { return $null }
    $buf = New-Object byte[] $n
    [void]$sp.Read($buf, 0, $n)
    return $buf
}

function Read-Registers([int]$start, [int]$count, [int]$fc) {
    $pdu  = @([byte]$fc,
              [byte](($start -shr 8) -band 0xFF), [byte]($start -band 0xFF),
              [byte](($count -shr 8) -band 0xFF), [byte]($count -band 0xFF))
    $resp = Invoke-Rtu (New-Frame $pdu)
    if ($null -eq $resp -or $resp.Length -lt (3 + ($count * 2))) { return $null }
    $vals = @()
    for ($i = 0; $i -lt $count; $i++) {
        $vals += ((($resp[3 + ($i * 2)]) -shl 8) -bor $resp[4 + ($i * 2)])
    }
    return $vals
}

function Write-Registers([int]$start, [int[]]$values) {
    $data = @()
    foreach ($v in $values) {
        $data += [byte](($v -shr 8) -band 0xFF)
        $data += [byte]($v -band 0xFF)
    }
    $pdu = @([byte]0x10,
             [byte](($start -shr 8) -band 0xFF), [byte]($start -band 0xFF),
             [byte](($values.Count -shr 8) -band 0xFF), [byte]($values.Count -band 0xFF),
             [byte]$data.Count) + $data
    return Invoke-Rtu (New-Frame $pdu)
}

function Show-State([string]$label) {
    $h = Read-Registers $HREG_CMD_TYPE 3 3
    $i = Read-Registers 0 9 4
    $hs = if ($null -eq $h) { 'no response' } else { ($h | ForEach-Object { $_.ToString('X4') }) -join ' ' }
    "  [$label] hreg1000-1002=$hs"
    if ($null -eq $i) {
        '         ireg0-8: no response'
        return
    }
    $f = { param($v) '0x' + ([int]$v).ToString('X4') }
    "         ireg0-8: top=$($i[0]) bottom=$($i[1]) boiler=$($i[2])"
    "                  active=$(& $f $i[3]) progress=$($i[4]) hpReq=$($i[5]) enabled=$(& $f $i[6]) override=$(& $f $i[7]) writeStatus=$($i[8])"
}

$sp = New-Object System.IO.Ports.SerialPort $Port, $Baud, 'None', 8, 'One'
$sp.ReadTimeout  = 2000
$sp.WriteTimeout = 2000
$sp.Open()
try {
    "port $Port open, $Baud 8N1, slave $SlaveId"
    Show-State 'before'
    if ($Watch -gt 0) {
        $good = 0
        $bad  = 0
        for ($n = 0; $n -lt $Watch; $n++) {
            $r = Read-Registers 0 9 4
            if ($null -eq $r) {
                "  [{0,3}] no response" -f $n
                Start-Sleep -Milliseconds $IntervalMs
                continue
            }
            $topOk = ($r[0] -ge 100) -and ($r[0] -lt 10000)
            if ($topOk) { $good++ } else { $bad++ }
            $flag = if ($topOk) { '' } else { '<-- TOP INVALID' }
            "  [{0,3}] top={1,6} bottom={2,6} boiler={3,6} active=0x{4:X4} enabled=0x{5:X4} {6}" -f $n, $r[0], $r[1], $r[2], $r[3], $r[6], $flag
            Start-Sleep -Milliseconds $IntervalMs
        }
        "summary: goodTop=$good invalidTop=$bad"
        return
    }
    if ($Dump) { return }
    if ($CmdId -lt 0) { throw 'specify -CmdId [-CmdData] or -Dump' }

    $high = ($CmdData -shr 16) -band 0xFFFF
    $low  = $CmdData -band 0xFFFF
    "sending id=$CmdId data=$CmdData  ->  hreg1000=$CmdId hreg1001=0x$('{0:X4}' -f $high) hreg1002=0x$('{0:X4}' -f $low)"
    $r = Write-Registers $HREG_CMD_TYPE @($CmdId, $high, $low)
    if ($null -eq $r) {
        '  WRITE: no response'
    } else {
        '  WRITE echoed: ' + (($r | ForEach-Object { $_.ToString('X2') }) -join ' ')
    }
    if ($ExtraCmdId -ge 0) {
        Start-Sleep -Milliseconds 250
        $h2 = ($ExtraCmdData -shr 16) -band 0xFFFF
        $l2 = $ExtraCmdData -band 0xFFFF
        "sending extra id=$ExtraCmdId data=$ExtraCmdData  ->  hreg1000=$ExtraCmdId hreg1001=0x$('{0:X4}' -f $h2) hreg1002=0x$('{0:X4}' -f $l2)"
        $r2 = Write-Registers $HREG_CMD_TYPE @($ExtraCmdId, $h2, $l2)
        if ($null -eq $r2) {
            '  EXTRA WRITE: no response'
        } else {
            '  EXTRA echoed: ' + (($r2 | ForEach-Object { $_.ToString('X2') }) -join ' ')
        }
    }
    Start-Sleep -Milliseconds 800
    Show-State 'after '
} finally {
    $sp.Close()
    $sp.Dispose()
    'port closed'
}
