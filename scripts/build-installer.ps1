# Собирает портативный EXE и установщик MSI в artifacts/preview.
# Требует .tooling из scripts/setup-toolchain.ps1 и WiX (ставится сюда же).
param(
    [string]$Version = '0.2.0',
    [string]$Configuration = 'Release'
)

$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
. (Join-Path $PSScriptRoot 'dev-env.ps1')

$preview = Join-Path $root 'artifacts\preview'
$stage = Join-Path $preview 'installer-stage'
$wix = Join-Path $root '.tooling\tools\wix.exe'

if (-not (Test-Path $wix)) {
    dotnet tool install --tool-path (Join-Path $root '.tooling\tools') wix --version 5.0.2 | Out-Null
}

Write-Host 'Публикация портативного EXE...'
dotnet publish (Join-Path $root 'windows\HardwareDisplay.Host\HardwareDisplay.Host.csproj') `
    -c $Configuration -r win-x64 --self-contained true `
    -p:PublishSingleFile=true -p:IncludeNativeLibrariesForSelfExtract=true -p:EnableCompressionInSingleFile=true `
    -p:Version=$Version -p:FileVersion="$Version.0" -p:AssemblyVersion="$Version.0" `
    -o (Join-Path $preview 'windows-publish') -v q --nologo

New-Item -ItemType Directory -Force -Path $stage | Out-Null
Copy-Item (Join-Path $preview 'windows-publish\HardwareDisplay.Host.exe') (Join-Path $stage 'HardwareDisplay.Host.exe') -Force
Copy-Item (Join-Path $stage 'HardwareDisplay.Host.exe') (Join-Path $preview 'HardwareDisplay-win-x64.exe') -Force

Write-Host 'Сборка MSI...'
& $wix build (Join-Path $root 'packaging\windows\HardwareDisplay.wxs') `
    -arch x64 `
    -d Version=$Version -d Root=$root `
    -o (Join-Path $preview "HardwareDisplay-$Version-x64.msi")

Write-Host "Готово: $preview"
Get-ChildItem $preview -Filter 'HardwareDisplay-*' | Select-Object Name, @{n = 'МиБ'; e = { [math]::Round($_.Length / 1MB, 1) } }
