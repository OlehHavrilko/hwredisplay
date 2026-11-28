# Подписывает EXE и MSI сертификатом Authenticode.
# В CI сертификат приходит из секретов WINDOWS_PFX_BASE64 и WINDOWS_PFX_PASSWORD.
param(
    [Parameter(Mandatory = $true)][string[]]$Path,
    [string]$PfxBase64 = $env:WINDOWS_PFX_BASE64,
    [string]$PfxPassword = $env:WINDOWS_PFX_PASSWORD,
    [string]$TimestampServer = 'http://timestamp.digicert.com'
)

$ErrorActionPreference = 'Stop'

if ([string]::IsNullOrWhiteSpace($PfxBase64)) {
    Write-Warning 'Сертификат не задан: файлы останутся без подписи.'
    exit 0
}

$pfxFile = Join-Path $env:TEMP ("hardwaredisplay-" + [guid]::NewGuid().ToString('N') + '.pfx')
[IO.File]::WriteAllBytes($pfxFile, [Convert]::FromBase64String($PfxBase64))

try {
    $secure = ConvertTo-SecureString $PfxPassword -AsPlainText -Force
    $certificate = Import-PfxCertificate -FilePath $pfxFile -CertStoreLocation Cert:\CurrentUser\My -Password $secure

    foreach ($file in $Path) {
        if (-not (Test-Path $file)) {
            throw "Нет файла для подписи: $file"
        }

        Write-Host "подписываю $(Split-Path $file -Leaf) ..."
        $signature = Set-AuthenticodeSignature -FilePath $file -Certificate $certificate `
            -HashAlgorithm SHA256 -TimestampServer $TimestampServer
        if ($signature.Status -ne 'Valid' -and $signature.Status -ne 'UnknownError') {
            throw "Не удалось подписать $file : $($signature.StatusMessage)"
        }

        $check = Get-AuthenticodeSignature $file
        Write-Host "  статус: $($check.Status) · подписант: $($check.SignerCertificate.Subject)"
    }
}
finally {
    Remove-Item $pfxFile -Force -ErrorAction SilentlyContinue
}
