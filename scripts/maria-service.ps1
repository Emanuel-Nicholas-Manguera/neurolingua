param(
    [Parameter(Mandatory)][ValidateSet('Status','Start','Stop')][string]$Action,
    [string]$State = 'D:\Neurolingua\maria-server'
)
$ErrorActionPreference = 'Stop'
$project = (Resolve-Path -LiteralPath (Join-Path $PSScriptRoot '..')).Path
$python = (Get-Command python.exe).Source
$address = [uri]((Get-Content -LiteralPath (Join-Path $State 'pairing.json') -Raw | ConvertFrom-Json).url)
function Get-PilotListener {
    Get-NetTCPConnection -State Listen -LocalAddress $address.Host -LocalPort $address.Port -ErrorAction SilentlyContinue
}
$listener = Get-PilotListener
if ($listener) {
    $owner = Get-CimInstance Win32_Process -Filter ("ProcessId=" + $listener.OwningProcess)
    if ($owner.ExecutablePath -ne $python -or $owner.CommandLine -notmatch 'server[/\\]pilot\.py"?\s+serve') {
        throw 'Another program owns the configured address. Its process was left running.'
    }
    if ($Action -eq 'Stop') {
        Stop-Process -Id $owner.ProcessId
        Write-Output "Stopped Maria (PID $($owner.ProcessId))."
    } else {
        Write-Output "Maria is listening at $($address.AbsoluteUri) (PID $($owner.ProcessId))."
    }
    return
}
if ($Action -ne 'Start') {Write-Output 'Maria is stopped.';return}
$started = & $python (Join-Path $project 'server\pilot.py') serve --state $State --background
if ($LASTEXITCODE -ne 0 -or "$started".Trim() -notmatch '^\d+$') {throw 'Maria did not return a process ID.'}
$servicePid = [int]"$started".Trim()
for ($i = 0; $i -lt 15; $i++) {
    Start-Sleep -Milliseconds 300
    if (!(Get-Process -Id $servicePid -ErrorAction SilentlyContinue)) {break}
    $current = Get-PilotListener
    if ($current -and $current.OwningProcess -eq $servicePid) {
        Write-Output "Started Maria at $($address.AbsoluteUri) (PID $servicePid)."
        return
    }
}
throw "Maria did not start. Check service-error.log in its private state directory."
