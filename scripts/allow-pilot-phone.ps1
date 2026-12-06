param(
    [Parameter(Mandatory)][ipaddress]$LaptopIP,
    [Parameter(Mandatory)][ipaddress]$PhoneIP,
    [Parameter(Mandatory)][string]$PythonExe,
    [int]$Port = 19443
)
$ErrorActionPreference = 'Stop'
$program = (Resolve-Path -LiteralPath $PythonExe).Path
$ruleName = "Neurolingua-Maria-Pilot-$Port"
$rule = Get-NetFirewallRule -Name $ruleName -ErrorAction SilentlyContinue
if ($rule) {
    Set-NetFirewallRule -Name $ruleName -Enabled True -Action Allow -Direction Inbound -Protocol TCP -LocalPort $Port -LocalAddress $LaptopIP.IPAddressToString -RemoteAddress $PhoneIP.IPAddressToString -Program $program
} else {
    New-NetFirewallRule -Name $ruleName -DisplayName "Neurolingua Maria pilot HTTPS (paired Samsung)" -Enabled True -Direction Inbound -Action Allow -Protocol TCP -LocalAddress $LaptopIP.IPAddressToString -RemoteAddress $PhoneIP.IPAddressToString -LocalPort $Port -Program $program -Profile Any
}
