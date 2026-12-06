param(
    [Parameter(Mandatory)][ValidateSet('Baseline','Functional','Recovery','Regression')][string]$Phase,
    [ValidateRange(1,15)][int]$PhoneVolume = 4,
    [string]$Evidence = 'D:\Neurolingua\voice\qa',
    [string]$State = 'D:\Neurolingua\maria-server',
    [switch]$UseWindowsSpeaker,
    [string]$WindowsMicrophone
)
$ErrorActionPreference = 'Stop'
$adb = (Get-Command adb.exe).Source
$package = 'app.neurolingua.mobile.qa'
$runner = "$package.test/androidx.test.runner.AndroidJUnitRunner"
$ns = 'app.neurolingua.mobile'
$tracker = [System.Collections.Generic.List[object]]::new()
New-Item -ItemType Directory -Force -Path $Evidence | Out-Null
if ((& $adb -d shell getprop ro.product.model).Trim() -ne 'SM-S911B') {throw 'Connect the authorized pilot Samsung.'}
$route = [uri]((Get-Content -Raw -LiteralPath (Join-Path $State 'pairing.json') | ConvertFrom-Json).url)
if ((& $adb -d reverse --list | Out-String).Trim()) {throw 'This Wi-Fi test requires a phone with no USB reverse mappings.'}
$previousLevel = (& $adb -d shell cmd media_session volume --stream 3 --get | Out-String)
if ($previousLevel -notmatch 'volume is (\d+)') {throw 'Cannot read the Samsung media volume.'}
$original = [int]$Matches[1]

function Run-Case([string]$Name,[string]$Class,[string[]]$Flags=@()) {
    $options = @('-d','shell','am','instrument','-w')
    if ($Phase -ne 'Baseline') {$options += @('-e','physical','true')}
    $options += $Flags
    if ($Class) {$options += @('-e','class',"$ns.$Class")}
    $output = & $adb @options $runner | Out-String
    $passed = $LASTEXITCODE -eq 0 -and $output -match 'OK \([1-9][0-9]* tests?\)' -and $output -notmatch 'FAILURES!!!'
    $output | Set-Content -LiteralPath (Join-Path $Evidence "$Phase-$Name.txt")
    $tracker.Add([pscustomobject]@{Case=$Name;Passed=$passed})
    Write-Output "$Phase $Name passed=$passed"
}
function Run-SpokenCase([string]$Name, [string]$Class, [string]$Pass) {
    if (!$UseWindowsSpeaker) {
        Run-Case $Name $Class @('-e','pass',$Pass)
        return
    }
    $out = Join-Path $Evidence "$Phase-$Name.txt"
    & python (Join-Path $PSScriptRoot 'acoustic-qa.py') --class "$ns.$Class" --pass $Pass --out $out
    $passed = $LASTEXITCODE -eq 0
    $tracker.Add([pscustomobject]@{Case=$Name;Passed=$passed})
    Write-Output "$Phase $Name via the Windows default speaker passed=$passed"
}
function Run-PlaybackCase {
    if (!$WindowsMicrophone) {
        Run-Case speaker 'PhoneSpeakerProbeTest'
        return
    }
    & python (Join-Path $PSScriptRoot 'verify-playback.py') --approved-replies --microphone $WindowsMicrophone --out (Join-Path $Evidence "$Phase-speaker.json")
    $passed = $LASTEXITCODE -eq 0
    $tracker.Add([pscustomobject]@{Case='speaker';Passed=$passed})
    Write-Output "$Phase independent Samsung playback passed=$passed"
}
function Stop-Pilot {
    & (Join-Path $PSScriptRoot 'maria-service.ps1') -Action Stop -State $State
}
function Start-Pilot {
    & (Join-Path $PSScriptRoot 'maria-service.ps1') -Action Start -State $State
}
function Set-Level([int]$Level) {& $adb -d shell cmd media_session volume --stream 3 --set $Level | Out-Null}
$trace = Start-Process -FilePath $adb -ArgumentList @('-d','logcat','-T','1','-s','MariaQA:I','*:S') -WindowStyle Hidden -RedirectStandardOutput (Join-Path $Evidence "$Phase-device.log") -RedirectStandardError (Join-Path $Evidence "$Phase-adb-error.log") -PassThru
try {
    & $adb -d shell input keyevent KEYCODE_WAKEUP
    & $adb -d shell ip route get $route.Host | Set-Content -LiteralPath (Join-Path $Evidence "$Phase-route.txt")
    switch ($Phase) {
        'Baseline' {
            # Only the dedicated synthetic QA installation temporarily holds its paired configuration aside.
            & $adb -d shell run-as $package mv files/maria-pairing.json files/qa-pairing-held.json
            if ($LASTEXITCODE -ne 0) {throw 'Could not prepare the isolated offline baseline.'}
            try {Run-Case suite ''} finally {& $adb -d shell run-as $package mv files/qa-pairing-held.json files/maria-pairing.json}
        }
        'Functional' {
            Run-Case transport 'PilotNetworkTest#wifiHealthAndQwen'
            Run-Case tuesday 'PilotNetworkTest#tuesdayReferenceAndAmbiguity'
            Set-Level $PhoneVolume
            Run-SpokenCase exam 'PilotJourneyTest#freshVisitSpokenReviewSaveAndRetrieve' '1'
            Run-SpokenCase help 'PilotJourneyTest#spokenHelpInThreeStyles' '1'
            Run-SpokenCase heard 'PilotJourneyTest#actualMicReviewedTuesdayExamplesOverWifi' '1'
            Run-PlaybackCase
        }
        'Recovery' {
            Set-Level 0
            Run-Case boundaries 'PilotNetworkTest#offTopicAndHintAreRedirected'
            Stop-Pilot
            try {Run-Case outage 'PilotJourneyTest#unavailableLaptopStillAllowsReviewOverridesAndRetry' @('-e','offline','true')}
            finally {Start-Pilot}
            Run-Case retry 'PilotJourneyTest#restoredLaptopRetryPreservesTranscriptAndPreviousScore' @('-e','restored','true')
            & $adb -d shell pm revoke $package android.permission.RECORD_AUDIO
            & $adb -d shell pm clear-permission-flags $package android.permission.RECORD_AUDIO user-set user-fixed
            try {Run-Case mic-denial 'VoiceRecoveryTest#deniedMicKeepsTypedInput' @('-e','denied','true')}
            finally {& $adb -d shell pm grant $package android.permission.RECORD_AUDIO}
            Run-Case silence 'VoiceRecoveryTest#silentTurnLeavesExistingDraftIntact'
            Run-Case replace-draft 'VoiceRecoveryTest#replacementRequiresExplicitConfirmation'
            Run-Case missing-voice 'VoiceRecoveryTest#absentVoicePreservesVisiblePromptAndMic'
            Run-Case turn-taking 'VoiceRecoveryTest#stopAndNaturalCompletionGateTheMicrophone'
            Run-Case sqlite 'SuggestionStoreTest'
        }
        'Regression' {
            & $adb -d shell am force-stop $package
            Stop-Pilot
            try {& ollama stop qwen3.5:2b | Out-Null}
            finally {Start-Pilot}
            Run-Case timing 'PilotNetworkTest#firstRepeatAndTwoConcurrent'
            Run-Case boundaries 'PilotNetworkTest#offTopicAndHintAreRedirected'
            Run-Case tuesday 'PilotNetworkTest#tuesdayReferenceAndAmbiguity'
            Set-Level $PhoneVolume
            Run-SpokenCase fresh-exam 'PilotJourneyTest#freshVisitSpokenReviewSaveAndRetrieve' '3'
            Run-SpokenCase fresh-help 'PilotJourneyTest#spokenHelpInThreeStyles' '3'
            Run-SpokenCase qualifiers 'PhysicalVoiceTest#mixedAlternativesAndSpokenNegationRemainInDraft' '3'
            if ($UseWindowsSpeaker -and $WindowsMicrophone) {
                & python (Join-Path $PSScriptRoot 'verify-playback.py') --answer-replay --microphone $WindowsMicrophone --out (Join-Path $Evidence "$Phase-paused-correction.json")
                $tracker.Add([pscustomobject]@{Case='paused-correction';Passed=($LASTEXITCODE -eq 0)})
            } else {
                Run-SpokenCase paused-correction 'PilotJourneyTest#pausedWeekdayCorrectionReachesTheExaminer' '3'
            }
            Run-PlaybackCase
            Set-Level 0
            Run-Case clean-speech 'WhisperReferenceTest'
            Run-Case silence 'VoiceRecoveryTest#silentTurnLeavesExistingDraftIntact'
            Run-Case sqlite 'SuggestionStoreTest'
        }
    }
} finally {
    Set-Level $original
    if (!$trace.HasExited) {$trace.Kill();$trace.WaitForExit()}
    if ($Phase -in 'Functional','Regression') {
        $raw = & (Join-Path $PSScriptRoot 'measure-pilot-speech.ps1') -Phase $Phase -DeviceLog (Join-Path $Evidence "$Phase-device.log") -ThreeSpokenItems
        $tracker.Add($raw)
        Write-Output "$Phase unedited speech: $($raw.Verbatim)/$($raw.Expected) verbatim before review."
    }
    $tracker | ConvertTo-Json -Depth 4 | Set-Content -LiteralPath (Join-Path $Evidence "$Phase-summary.json")
}
if ($tracker | Where-Object {-not $_.Passed}) {exit 1}
