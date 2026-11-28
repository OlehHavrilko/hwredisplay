# Устанавливает переносимый toolchain в .tooling: .NET SDK, JDK 17, Android SDK.
# Ничего не пишет в системные каталоги и профиль пользователя.
# Повторный запуск безопасен: уже скачанное переиспользуется.
param(
    [switch]$Force
)

$ErrorActionPreference = 'Stop'
$ProgressPreference = 'SilentlyContinue'

$root = Split-Path -Parent $PSScriptRoot
$tooling = Join-Path $root '.tooling'
$dotnetDir = Join-Path $tooling 'dotnet'
$jdkDir = Join-Path $tooling 'jdk17'
$sdkDir = Join-Path $tooling 'android-sdk'
$downloads = Join-Path $tooling 'downloads'

New-Item -ItemType Directory -Force -Path $tooling, $downloads | Out-Null

function Get-File([string]$Url, [string]$Path) {
    if ((Test-Path $Path) -and -not $Force) {
        Write-Host "уже есть: $(Split-Path -Leaf $Path)"
        return
    }
    Write-Host "скачиваю $(Split-Path -Leaf $Path) ..."
    $tmp = "$Path.part"
    Invoke-WebRequest -Uri $Url -OutFile $tmp -UseBasicParsing
    Move-Item -Force $tmp $Path
    Write-Host "готово: $([math]::Round((Get-Item $Path).Length / 1MB, 1)) МиБ"
}

# --- .NET SDK 10 -----------------------------------------------------------
if (-not (Test-Path (Join-Path $dotnetDir 'dotnet.exe')) -or $Force) {
    $installScript = Join-Path $downloads 'dotnet-install.ps1'
    Get-File 'https://dot.net/v1/dotnet-install.ps1' $installScript
    & powershell -NoProfile -ExecutionPolicy Bypass -File $installScript -Channel '10.0' -InstallDir $dotnetDir -NoPath
    if ($LASTEXITCODE -ne 0) { throw "dotnet-install завершился с кодом $LASTEXITCODE" }
} else {
    Write-Host 'уже есть: .NET SDK'
}

$env:PATH = "$dotnetDir;$env:PATH"
Write-Host ('dotnet: ' + (& (Join-Path $dotnetDir 'dotnet.exe') --version))

# --- JDK 17 (Temurin) ------------------------------------------------------
if (-not (Test-Path (Join-Path $jdkDir 'bin\java.exe')) -or $Force) {
    $zip = Join-Path $downloads 'jdk17.zip'
    Get-File 'https://api.adoptium.net/v3/binary/latest/17/ga/windows/x64/jdk/hotspot/normal/eclipse?project=jdk' $zip
    $tmp = Join-Path $downloads 'jdk17-extract'
    if (Test-Path $tmp) { Remove-Item -Recurse -Force $tmp }
    Expand-Archive -Path $zip -DestinationPath $tmp
    $inner = Get-ChildItem $tmp -Directory | Select-Object -First 1
    if (Test-Path $jdkDir) { Remove-Item -Recurse -Force $jdkDir }
    Move-Item $inner.FullName $jdkDir
    Remove-Item -Recurse -Force $tmp
} else {
    Write-Host 'уже есть: JDK 17'
}

$env:JAVA_HOME = $jdkDir
$env:PATH = "$jdkDir\bin;$env:PATH"
Write-Host ('java: ' + ((& (Join-Path $jdkDir 'bin\java.exe') -version 2>&1) -join ' '))

# --- Android command-line tools -------------------------------------------
$cmdlineTools = Join-Path $sdkDir 'cmdline-tools\latest'
if (-not (Test-Path (Join-Path $cmdlineTools 'bin\sdkmanager.bat')) -or $Force) {
    $zip = Join-Path $downloads 'commandlinetools.zip'
    Get-File 'https://dl.google.com/android/repository/commandlinetools-win-13114758_latest.zip' $zip
    $tmp = Join-Path $downloads 'cmdline-tools-extract'
    if (Test-Path $tmp) { Remove-Item -Recurse -Force $tmp }
    Expand-Archive -Path $zip -DestinationPath $tmp
    New-Item -ItemType Directory -Force -Path (Join-Path $sdkDir 'cmdline-tools') | Out-Null
    if (Test-Path $cmdlineTools) { Remove-Item -Recurse -Force $cmdlineTools }
    Move-Item (Join-Path $tmp 'cmdline-tools') $cmdlineTools
    Remove-Item -Recurse -Force $tmp
} else {
    Write-Host 'уже есть: Android cmdline-tools'
}

$env:ANDROID_HOME = $sdkDir
$env:ANDROID_SDK_ROOT = $sdkDir
$sdkmanager = Join-Path $cmdlineTools 'bin\sdkmanager.bat'

# Лицензии: sdkmanager ждёт поток "y".
$answers = ('y' + [Environment]::NewLine) * 60
$answers | & $sdkmanager --sdk_root=$sdkDir --licenses 2>&1 | Select-Object -Last 3

$packages = @('platform-tools', 'platforms;android-37', 'build-tools;37.0.0')
& $sdkmanager --sdk_root=$sdkDir @packages 2>&1 | Select-Object -Last 20
if ($LASTEXITCODE -ne 0) { throw "sdkmanager завершился с кодом $LASTEXITCODE" }

Write-Host '--- итог'
Write-Host "dotnet:     $dotnetDir"
Write-Host "jdk:        $jdkDir"
Write-Host "android:    $sdkDir"
& (Join-Path $sdkDir 'platform-tools\adb.exe') version
