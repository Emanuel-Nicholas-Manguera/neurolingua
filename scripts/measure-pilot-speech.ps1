param(
    [Parameter(Mandatory)][ValidateSet('Functional','Regression')][string]$Phase,
    [Parameter(Mandatory)][string]$DeviceLog,
    [switch]$ThreeSpokenItems
)

$expected = if ($Phase -eq 'Functional') {
    [ordered]@{
        'visit' = 'Martes po ngayon'
        'help-EN' = 'How do I start the assessment'
        'help-FIL' = 'Saan ko makikita ang aking resulta'
        'help-MIX' = 'Saan ko makikita ang last result ko'
        'fil_tuesday' = 'Martes po ngayon'
        'fil_monday' = 'Lunes po'
        'fil_alt' = 'Lunes o Martes'
    }
} else {
    [ordered]@{
        'visit' = 'Today is Martes po'
        'help-EN' = 'Where do I see my saved results'
        'help-FIL' = 'Paano ko sisimulan ang pagsusuri'
        'help-MIX' = 'Paano mag-start ng assessment'
    }
}

function Words([string]$Text) {
    return ($Text.ToLowerInvariant() -replace '[^\p{L}\p{N}]+',' ').Trim()
}

$heard = @{}
if (Test-Path -LiteralPath $DeviceLog) {
    foreach ($line in (Get-Content -LiteralPath $DeviceLog -Encoding UTF8 -ErrorAction Stop)) {
        if ($line -match '\bJOURNEY_ITEM (weekday|month|year) fixture=\w+ heard=(.*)$') {
            $ThreeSpokenItems = $true
            $key = if ($Matches[1] -eq 'weekday') { 'visit' } else { 'visit-' + $Matches[1] }
            $heard[$key] = $Matches[2]
        } elseif ($line -match '\bJOURNEY spoke \w+ heard=(.*)$') {
            $heard['visit'] = $Matches[1]
        } elseif ($line -match '\bSPOKEN_HELP (EN|FIL|MIX) heard=(.*?) reply=') {
            $heard['help-' + $Matches[1]] = $Matches[2]
        } elseif ($line -match '\bMIC_WIFI_TUESDAY (\w+) raw=(.*?) review=') {
            $heard[$Matches[1]] = $Matches[2]
        }
    }
}

if ($ThreeSpokenItems) {
    $expected['visit-month'] = if ($Phase -eq 'Functional') { 'The month is November' } else { 'Nobyembre po ngayon' }
    $expected['visit-year'] = if ($Phase -eq 'Functional') { 'Ang year ay twenty twenty six' } else { 'Twenty twenty six' }
}
$writtenYear = if ($Phase -eq 'Functional') { 'ang year ay 2026' } else { '2026' }
$samples = foreach ($name in $expected.Keys) {
    $outcome = if (!$heard.ContainsKey($name)) { 'missing' }
        elseif ([string]::IsNullOrWhiteSpace($heard[$name])) { 'empty' }
        elseif ((Words $heard[$name]) -eq (Words $expected[$name])) { 'verbatim' }
        elseif ($name -eq 'visit-year' -and (Words $heard[$name]) -eq $writtenYear) { 'number-format' }
        else { 'different' }
    [pscustomobject]@{Sample=$name; Outcome=$outcome}
}
$verbatim = @($samples | Where-Object Outcome -eq 'verbatim').Count
[pscustomobject]@{
    Case = 'unedited-speech'
    Passed = $verbatim -eq $expected.Count
    Verbatim = $verbatim
    NumericFormattingOnly = @($samples | Where-Object Outcome -eq 'number-format').Count
    Expected = $expected.Count
    Samples = @($samples)
}
