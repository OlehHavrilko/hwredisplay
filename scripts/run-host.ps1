# Запуск собранного хоста из исходников с переносимым .NET SDK.
param(
    [switch]$TrayOnly
)

. (Join-Path $PSScriptRoot 'dev-env.ps1')

$exe = Join-Path $PSScriptRoot '..\windows\HardwareDisplay.Host\bin\Debug\net10.0-windows\HardwareDisplay.Host.exe'
if (-not (Test-Path $exe)) {
    throw "Сначала соберите решение: dotnet build HardwareDisplay.slnx"
}

$arguments = if ($TrayOnly) { @('--tray') } else { @('--window') }
Start-Process -FilePath (Resolve-Path $exe) -ArgumentList $arguments
