[CmdletBinding()]
param([string]$Port='COM4',[ValidateSet('Poll','Hce','Auto','Locked','Hold','Off')][string]$Mode='Poll',[ValidateRange(0,3)][int]$Only=0,[ValidateRange(10,2000)][int]$RetryMs=350)
# Lab fixture only. PN532 normal frames, ISO 14443-A. Does not write tags.
$ErrorActionPreference='Stop'
$uart=[IO.Ports.SerialPort]::new($Port,115200,'None',8,'One')
$uart.ReadTimeout=1400
$uart.WriteTimeout=1000
function Read-Octets([int]$count) {
    $buf=[byte[]]::new($count)
    for ($i=0;$i -lt $count;$i++) { $buf[$i]=$uart.ReadByte() }
    return ,$buf
}
function Format-Octets([byte[]]$bytes) { [BitConverter]::ToString($bytes).Replace('-','') }
function Send-Frame([byte[]]$command) {
    $len=1+$command.Length
    $sum=0xd4
    foreach($octet in $command) {$sum+=$octet}
    [byte[]]$frame=@(0,0,255,$len,((- $len) -band 255),0xd4)+$command+@(((- $sum) -band 255),0)
    Write-Verbose "TX $(Format-Octets $frame)"
    if($command[0] -in 2,20){[byte[]]$frame=@(85,85)+@(0)*22+$frame}
    $uart.Write($frame,0,$frame.Length)
    $ack=Format-Octets (Read-Octets 6)
    if($ack -ne '0000FF00FF00'){throw "Unexpected ACK: $ack"}
    Write-Verbose "ACK"
    $head=Read-Octets 5
    if((Format-Octets $head[0..2]) -ne '0000FF' -or $head[3]+$head[4] -ne 256){throw 'Frame header'}
    $n=$head[3]
    $body=Read-Octets ($n+2)
    $total=0
    foreach($octet in $body){$total+=$octet}
    if($total%256 -or $body[-1] -ne 0 -or $body[0] -ne 213 -or $body[1] -ne (1+$command[0])){throw "Frame error $(Format-Octets $body)"}
    if($n -eq 2){return ,([byte[]]::new(0))}
    return ,([byte[]]$body[2..($n-1)])
}
function Find-LabPhone {
    $r=Send-Frame @(0x4a,1,0)
    if(!$r[0]){Write-Host 'No Type A target';return $false}
    $uid=Format-Octets $r[6..(5+$r[5])]
    Write-Host ('{0:HH:mm:ss.fff} ATQA={1:X2}{2:X2} SAK={3:X2} UID={4}' -f (Get-Date),$r[2],$r[3],$r[4],$uid)
    return $true
}
function Test-Exchange([string]$hex,[string]$expected) {
    $r=Send-Frame (@(0x40,1)+[Convert]::FromHexString($hex))
    if($r[0]){throw ('PN532 exchange status {0:X2}' -f $r[0])}
    $value=Format-Octets $r[1..($r.Length-1)]
    Write-Host "$hex -> $value"
    if($expected -and $expected -ne $value){throw "Expected $expected"}
    return $value
}
try{
    $uart.Open()
    Start-Sleep -Milliseconds 500
    [byte[]]$wake=@(85,85)+@(0)*22
    $uart.Write($wake,0,$wake.Length)
    Start-Sleep -Milliseconds 100
    $uart.DiscardInBuffer()
    $null=Send-Frame @(0x14,1,0x14,1)
    if((Send-Frame @(2))[0] -ne 0x32){throw 'PN532 not identified'}
    $null=Send-Frame @(0x32,5,255,1,2)
    if($Mode -eq 'Off'){return}
    if($Mode -eq 'Locked'){
        $choices=@('00A4040007F04C554D49010100','00A4040007F04C554D49010200','00A4040007D276000085010100')
        if($Only){$choices=@($choices[$Only-1])}
        foreach($select in $choices){
            if (Find-LabPhone) {
                try { $null=Test-Exchange $select '' } catch {Write-Warning $_}
            }
            $null=Send-Frame @(0x32,1,0)
            Start-Sleep -Milliseconds 400
        }
        return
    }
    if($Mode -eq 'Hold'){
        $null=Find-LabPhone
        Start-Sleep -Milliseconds 800
        $null=Find-LabPhone
        return
    }
    if($Mode -eq 'Auto'){
        foreach($delay in @(0,$RetryMs,600,850)){
            Start-Sleep -Milliseconds $delay
            $null=Find-LabPhone
            $null=Send-Frame @(0x32,1,0)
        }
        return
    }
    if(!(Find-LabPhone) -or $Mode -eq 'Poll'){return}
    foreach($id in 1,2){
        $null=Test-Exchange ('00A4040007F04C554D49010'+$id+'00') '9000'
        $null=Test-Exchange '80CA000000' $(if($id -eq 1){'A1019000'}else{'B2029000'})
    }
    $null=Test-Exchange '00A4040007D276000085010100' '9000'
    $null=Test-Exchange '00A4000C02E103' '9000'
    $null=Test-Exchange '00B000000F' '000F2000FF00FF0406E104100000FF9000'
    $null=Test-Exchange '00A4000C02E104' '9000'
    $nlen=Test-Exchange '00B0000002' ''
    if ($nlen -notmatch '^00([0-9A-F]{2})9000$'){throw 'Unexpected NDEF length'}
    $raw=Test-Exchange ('00B00002'+$Matches[1]) ''
    $payload=[Convert]::FromHexString($raw)
    $start=4+($payload[4] -band 63)+1
    if ($payload.Length -ne ([Convert]::ToInt32($nlen.Substring(0,4),16)+2) -or
        !$raw.StartsWith('D101') -or $payload[3] -ne 0x54 -or !$raw.EndsWith('9000') -or
        [Text.Encoding]::UTF8.GetString($payload,$start,$payload.Length-$start-2) -ne 'LuminTap RF 532'){
        throw 'NDEF text mismatch'
    }
    Write-Host 'PASS: two custom AIDs + NDEF text LuminTap RF 532'
}finally{
    if($uart.IsOpen){
        try{
            [byte[]]$abort=0,0,255,0,255,0
            $uart.Write($abort,0,6)
            Start-Sleep -Milliseconds 15
            $uart.DiscardInBuffer()
            $null=Send-Frame @(0x32,1,0)
        }catch{Write-Warning "Field off not confirmed: $_"}
    }
    $uart.Dispose()
}
