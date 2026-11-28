# Помощник для проверки Android-приложения на подключённом телефоне.
# Примеры:
#   .\tools\phone.ps1 shot out.png
#   .\tools\phone.ps1 text
#   .\tools\phone.ps1 tap 768 140
param(
    [Parameter(Mandatory = $true)]
    [string]$Command,
    [string]$Arg1,
    [string]$Arg2,
    [string]$Arg3
)

. (Join-Path $PSScriptRoot '..\scripts\dev-env.ps1')

$adb = Join-Path $env:ANDROID_HOME 'platform-tools\adb.exe'
$serial = (Get-Content (Join-Path $PSScriptRoot '..\.tooling\phone-serial.txt') -ErrorAction SilentlyContinue)
if (-not $serial) {
    $serial = (& $adb devices | Select-String -Pattern 'device$' | Select-Object -First 1).ToString().Split("`t")[0]
}

switch ($Command) {
    'shot' {
        $out = if ($Arg1) { $Arg1 } else { 'artifacts\phone.png' }
        & $adb -s $serial exec-out screencap -p > $out
        Write-Host "скриншот: $out"
    }
    'text' {
        & $adb -s $serial shell uiautomator dump /sdcard/ui.xml | Out-Null
        $xml = (& $adb -s $serial exec-out cat /sdcard/ui.xml) -join ''
        $matches = [regex]::Matches($xml, 'text="([^"]*)"[^>]*?bounds="([^"]*)"')
        foreach ($match in $matches) {
            if ($match.Groups[1].Value) {
                Write-Host ($match.Groups[1].Value + ' :: ' + $match.Groups[2].Value)
            }
        }
    }
    'tap' {
        & $adb -s $serial shell input tap $Arg1 $Arg2
    }
    'swipe' {
        & $adb -s $serial shell input swipe $Arg1 $Arg2 $Arg3
    }
    'key' {
        & $adb -s $serial shell input keyevent $Arg1
    }
    'type' {
        & $adb -s $serial shell input text $Arg1
    }
    default {
        Write-Host 'команды: shot, text, tap, swipe, key, type'
    }
}
