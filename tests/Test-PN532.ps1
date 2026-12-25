param([string]$Port = 'COM4')
# PN532 HSU, UM0701-02. Wake and read firmware only. No RF polling.
$ErrorActionPreference = 'Stop'
$uart = [System.IO.Ports.SerialPort]::new($Port,115200,'None',8,'One')
$uart.ReadTimeout = 1000
$uart.WriteTimeout = 1000
try {
    $uart.Open()
    Start-Sleep -Milliseconds 500
    [byte[]]$wake = @(0x55,0x55) + @(0)*22
    $uart.Write($wake,0,$wake.Length)
    Start-Sleep -Milliseconds 100
    $uart.DiscardInBuffer()
    [byte[]]$query = 0,0,255,2,254,0xD4,2,0x2A,0
    [byte[]]$frame = $wake + $query
    $uart.Write($frame,0,$frame.Length)
    $rx = [System.Collections.Generic.List[byte]]::new()
    $timer = [Diagnostics.Stopwatch]::StartNew()
    while ($timer.ElapsedMilliseconds -lt 1500 -and $rx.Count -lt 128) {
        if (!$uart.BytesToRead) { Start-Sleep -Milliseconds 10; continue }
        $rx.Add($uart.ReadByte())
        if ($rx.Count -ge 19) {
            $start = $rx.Count-13
            if ([BitConverter]::ToString($rx.ToArray(),$start,7) -eq '00-00-FF-06-FA-D5-03') { break }
        }
    }
    $hex = [BitConverter]::ToString($rx.ToArray())
    Write-Output "RX $hex"
    if ($hex -notmatch '00-00-FF-00-FF-00-00-00-FF-06-FA-D5-03-32-..-..-..-..-00$') {
        throw 'Missing ACK or PN532 GetFirmwareVersion response'
    }
    $sum = 0
    for ($i=$start+5; $i -le $start+11; $i++) { $sum += $rx[$i] }
    if ($sum % 256) { throw 'Response checksum failed' }
    'PN532 on {0} at 115200 8N1, firmware {1}.{2}, support 0x{3:X2}, checksum OK' -f $Port,$rx[$start+8],$rx[$start+9],$rx[$start+10]
} finally {
    $uart.Dispose()
}


