# Выпуск и подписи

Сборка релиза автоматизирована: тег `v*` запускает GitHub Actions, который собирает EXE, MSI и три APK, при наличии сертификата подписывает Windows-файлы и публикует релиз.

## Как выпустить версию

```powershell
git tag v0.2.0-preview.2
git push origin v0.2.0-preview.2
```

Workflow `.github/workflows/release.yml`:

| Задача | Что делает |
| --- | --- |
| `windows` | `dotnet test`, публикация self-contained EXE, сборка MSI через WiX 5, при наличии сертификата — подпись Authenticode, контрольные суммы |
| `android` | `testDebugUnitTest`, `assembleRelease` с релизным ключом, проверка подписи через `apksigner`, переименование APK |
| `publish` | складывает файлы, SBOM и уведомления, считает `SHA256SUMS.txt`, создаёт GitHub Release |

Версия и `versionCode` вычисляются из тега: `v0.2.0-preview.2` → версия `0.2.0`, код `200`.

## Секреты репозитория

Android-ключ обязателен для подписанных APK:

| Секрет | Значение |
| --- | --- |
| `ANDROID_KEYSTORE_BASE64` | JKS-файл ключа в base64 |
| `ANDROID_KEYSTORE_PASSWORD` | пароль хранилища |
| `ANDROID_KEY_ALIAS` | `hardwaredisplay` |
| `ANDROID_KEY_PASSWORD` | пароль ключа |

Windows-подпись включается, когда заданы `WINDOWS_PFX_BASE64` и `WINDOWS_PFX_PASSWORD`. Без них EXE и MSI собираются, но остаются без подписи — workflow это допускает.

Загрузить секреты можно скриптом (токен берётся из Git Credential Manager):

```powershell
$env:GITHUB_TOKEN = (git credential fill <<< "protocol=https`nhost=github.com`n`n" | Select-String '^password=').Line -replace '^password=',''
python scripts/set-github-secrets.py --repo OlehHavrilko/hwredisplay `
    --keystore .tooling/signing/hardwaredisplay-release.jks `
    --properties .tooling/signing/keystore.properties
```

Ключ и пароли лежат в `.tooling/signing` и в git не попадают. **Сделайте резервную копию:** без этого ключа невозможно обновить уже установленное приложение (Android не принимает APK с другой подписью).

## Установщик

`scripts/build-installer.ps1` собирает MSI сам:

- установка для текущего пользователя в `%LOCALAPPDATA%\Programs\HardwareDisplay`;
- ярлык в меню «Пуск» и запись в «Приложения и возможности»;
- прав администратора не требует;
- WiX 5 ставится в `.tooling/tools`, систему не трогает.

```powershell
.\scripts\build-installer.ps1 -Version 0.2.0
```

## Подпись Windows

`scripts/sign-windows.ps1` подписывает файлы сертификатом из PFX (base64 + пароль) с меткой времени DigiCert.

Проверить подпись:

```powershell
Get-AuthenticodeSignature artifacts\preview\HardwareDisplay-0.2.0-x64.msi | Format-List Status, SignerCertificate
```

Доверенная подпись требует сертификата от доверенного центра (или Azure Trusted Signing). Самоподписанный сертификат подходит только для проверки механики: Windows покажет «Неизвестный издатель».
