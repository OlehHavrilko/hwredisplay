# Рабочая оболочка для сборки HardwareDisplay на этой машине.
# Все инструменты лежат в .tooling: система и профиль пользователя не меняются.
$root = Split-Path -Parent $PSScriptRoot
$tooling = Join-Path $root '.tooling'

if (Test-Path $tooling) {
    $env:PATH = @(
        (Join-Path $tooling 'dotnet'),
        (Join-Path $tooling 'jdk17\bin'),
        (Join-Path $tooling 'android-sdk\platform-tools'),
        $env:PATH
    ) -join ';'

    $env:JAVA_HOME = Join-Path $tooling 'jdk17'
    $env:ANDROID_HOME = Join-Path $tooling 'android-sdk'
    $env:ANDROID_SDK_ROOT = $env:ANDROID_HOME
    $env:GRADLE_USER_HOME = Join-Path $tooling 'gradle-home'
    $env:NUGET_PACKAGES = Join-Path $tooling 'nuget'
    $env:DOTNET_CLI_HOME = Join-Path $tooling 'dotnet-home'
    $env:DOTNET_NOLOGO = '1'
    $env:DOTNET_CLI_TELEMETRY_OPTOUT = '1'
}

# Если переменные ProgramFiles пустые, NuGet при загрузке machine-wide config
# падает с "Value cannot be null. (Parameter 'path1')" — заполняем их перед dotnet.
if (-not $env:ProgramFiles) { $env:ProgramFiles = 'C:\Program Files' }
if (-not ${env:ProgramFiles(x86)}) { ${env:ProgramFiles(x86)} = 'C:\Program Files (x86)' }
if (-not $env:ProgramW6432) { $env:ProgramW6432 = $env:ProgramFiles }
if (-not $env:CommonProgramFiles) { $env:CommonProgramFiles = 'C:\Program Files\Common Files' }

# Узлы MSBuild переиспользуются со старым окружением, поэтому отключаем их повторное использование.
$env:MSBUILDDISABLENODEREUSE = '1'
