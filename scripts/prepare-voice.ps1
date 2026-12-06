param([string]$Cache = 'D:\Neurolingua\voice', [ValidateSet('base','small-q5_1','large-v3-turbo-q5_0')][string]$Model = 'small-q5_1')
$ErrorActionPreference = 'Stop'
$tag = 'v1.9.6'
$revision = '96ec4d9823e9d0211944172da35f9f29134af990'
$hash = switch ($Model) {
    'base' { '60ed5bc3dd14eea856493d334349b405782ddcaf0028d4b5df4088345fba2efe' }
    'small-q5_1' { 'ae85e4a935d7a567bd102fe55afc16bb595bdb618e11b2fc7591bc08120411bb' }
    'large-v3-turbo-q5_0' { '394221709cd5ad1f40c46e6031ca61bce88931e6e088c188294c6d5a55ffa7e2' }
}
$source = Join-Path $Cache 'whisper.cpp'
$assetFolder = if ($Model -eq 'base') { 'assets' } else { "assets-$Model" }
$assets = Join-Path $Cache $assetFolder
$modelFile = Join-Path $assets "ggml-$Model.bin"
New-Item -ItemType Directory -Force -Path $assets | Out-Null
if (!(Test-Path -LiteralPath $source)) {
    git clone --quiet --depth 1 --branch $tag https://github.com/ggml-org/whisper.cpp.git $source
    if ($LASTEXITCODE -ne 0) { throw 'Whisper source download failed.' }
}
if ((git -C $source rev-parse HEAD) -ne $revision) { throw "Expected whisper.cpp $revision in $source" }
if (!(Test-Path -LiteralPath $modelFile)) {
    $partial = "$modelFile.partial"
    curl.exe --fail --location --silent --show-error --retry 3 --output $partial "https://huggingface.co/ggerganov/whisper.cpp/resolve/main/ggml-$Model.bin?download=true"
    if ($LASTEXITCODE -ne 0) { throw 'Whisper model download failed.' }
    if ((Get-FileHash -LiteralPath $partial).Hash -ne $hash) { throw 'Whisper model checksum mismatch.' }
    Move-Item -LiteralPath $partial -Destination $modelFile
}
if ((Get-FileHash -LiteralPath $modelFile).Hash -ne $hash) { throw 'Invalid Whisper model file.' }
$detector = Join-Path $assets 'ggml-silero-v6.2.0.bin'
$detectorHash = '2aa269b785eeb53a82983a20501ddf7c1d9c48e33ab63a41391ac6c9f7fb6987'
if (!(Test-Path -LiteralPath $detector)) {
    $partial = "$detector.partial"
    curl.exe --fail --location --silent --show-error --retry 3 --output $partial 'https://huggingface.co/ggml-org/whisper-vad/resolve/main/ggml-silero-v6.2.0.bin'
    if ($LASTEXITCODE -ne 0 -or (Get-FileHash -LiteralPath $partial).Hash -ne $detectorHash) { throw 'Speech detector download failed.' }
    Move-Item -LiteralPath $partial -Destination $detector
}
if ((Get-FileHash -LiteralPath $detector).Hash -ne $detectorHash) { throw 'Invalid speech detector.' }
Write-Output "Whisper $tag and multilingual $Model are ready in $Cache"
