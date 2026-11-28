# Публикует релиз GitHub с артефактами из artifacts/preview.
# Токен берётся из Git Credential Manager: отдельный вход не нужен.
param(
    [Parameter(Mandatory = $true)][string]$Tag,
    [string]$Name,
    [string]$NotesPath = 'artifacts\preview\release-notes.md',
    [switch]$Draft
)

$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
$preview = Join-Path $root 'artifacts\preview'
$repo = 'OlehHavrilko/hwredisplay'

$credential = ("protocol=https`nhost=github.com`n`n" | git credential fill 2>$null)
$token = ($credential | Select-String '^password=').Line -replace '^password=', ''
if (-not $token) { throw 'Нет сохранённых учётных данных GitHub.' }

$headers = @{
    Authorization          = "Bearer $token"
    Accept                 = 'application/vnd.github+json'
    'User-Agent'           = 'HardwareDisplay'
    'X-GitHub-Api-Version' = '2022-11-28'
}

$body = @{
    tag_name         = $Tag
    target_commitish = 'main'
    name             = if ($Name) { $Name } else { "HardwareDisplay $Tag" }
    body             = Get-Content (Join-Path $root $NotesPath) -Raw
    prerelease       = $Tag -match 'preview|rc|beta|alpha'
    draft            = [bool]$Draft
} | ConvertTo-Json

$release = Invoke-RestMethod -Method Post -Uri "https://api.github.com/repos/$repo/releases" -Headers $headers -Body $body -ContentType 'application/json'
Write-Host "Релиз: $($release.html_url)"

$assets = @(
    'HardwareDisplay-win-x64.exe',
    'HardwareDisplay-android-arm64-v8a.apk',
    'HardwareDisplay-android-armeabi-v7a.apk',
    'HardwareDisplay-android-x86_64.apk',
    'SHA256SUMS.txt',
    'HardwareDisplay-windows.cdx.json',
    'HardwareDisplay-android.cdx.json',
    'THIRD-PARTY-NOTICES.zip'
)

foreach ($name in $assets) {
    $path = Join-Path $preview $name
    if (-not (Test-Path $path)) { Write-Warning "нет файла $name"; continue }

    $upload = $release.upload_url -replace '\{.*\}', ''
    Write-Host "загружаю $name ($([math]::Round((Get-Item $path).Length / 1MB, 1)) МиБ) ..."
    $asset = Invoke-RestMethod -Method Post -Uri "$($upload)?name=$name" -Headers $headers `
        -InFile $path -ContentType 'application/octet-stream' -TimeoutSec 1800
    Write-Host "  $($asset.browser_download_url)"
}

Write-Host 'Готово.'
