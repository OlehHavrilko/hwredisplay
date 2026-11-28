# HardwareDisplay

[![Release](https://github.com/OlehHavrilko/hwredisplay/actions/workflows/release.yml/badge.svg)](https://github.com/OlehHavrilko/hwredisplay/actions/workflows/release.yml)

**Телефон как второй экран датчиков Windows-ПК.** Поставьте его рядом с монитором, чтобы видеть загрузку процессора и видеокарты, память, температуры и активность дисков во время игры или рендера. Панель на телефоне собирается под себя: размер и вид каждой карточки, акцент, тема, подписи и единицы.

## Скачать

Версия 0.2.0. Предварительный выпуск: [страница релиза и контрольные суммы](https://github.com/OlehHavrilko/hwredisplay/releases/tag/v0.2.0-preview.3).

| Платформа | Файл | Для кого |
| --- | --- | --- |
| Windows 11 x64 | [MSI · 79 МиБ](https://github.com/OlehHavrilko/hwredisplay/releases/download/v0.2.0-preview.3/HardwareDisplay-0.2.0-x64.msi) | Установщик для текущего пользователя: ярлык в «Пуск», удаление через «Приложения и возможности» |
| Windows 11 x64 | [EXE · 86 МиБ](https://github.com/OlehHavrilko/hwredisplay/releases/download/v0.2.0-preview.3/HardwareDisplay-win-x64.exe) | Портативный хост со встроенным .NET |
| Android 8.0+ · ARM64 | [APK · 8 МиБ](https://github.com/OlehHavrilko/hwredisplay/releases/download/v0.2.0-preview.3/HardwareDisplay-android-arm64-v8a.apk) | Большинство телефонов, включая Poco X5 Pro 5G |
| Android 8.0+ · ARMv7 / x86_64 | [Все сборки](https://github.com/OlehHavrilko/hwredisplay/releases/tag/v0.2.0-preview.3) | 32-битные ARM-устройства и эмулятор |

APK подписаны релизным ключом HardwareDisplay. Предыдущая предварительная сборка подписана отладочным ключом, поэтому перед установкой этой версии удалите старое приложение; пресеты можно заранее выгрузить в JSON. Windows-файлы подписываются Authenticode, когда в секретах репозитория задан сертификат; без него EXE и MSI выходят без подписи. Суммы SHA-256 — в `SHA256SUMS.txt` рядом со сборками.

## Панель

<p align="center">
  <img src="docs/screenshots/panel.png" width="210" alt="Тёмная панель с дугами и карточками датчиков">
  <img src="docs/screenshots/panel-light.png" width="210" alt="Светлая панель с теми же датчиками">
  <img src="docs/screenshots/editor.png" width="210" alt="Редактор пресета с превью и оформлением">
</p>

- **Показания в реальном времени.** CPU, RAM, GPU, VRAM, диски и доступные на ПК температуры и обороты вентиляторов.
- **Своя раскладка.** Сетка из четырёх колонок: карточка занимает 1–4 колонки и одну или две ступени высоты. Пять видов: число, дуга, полоса, график, спарклайн. У каждой карточки свой акцент, подпись, единица и число знаков.
- **Пресеты как файлы.** Пять стартовых пресетов, свои пресеты, копирование, экспорт в JSON через «Поделиться» и импорт на другом телефоне. Формат описан в [PRESETS.md](docs/PRESETS.md).
- **Оформление.** Тёмная, чёрная (AMOLED) и светлая темы, акцент из палитры или HEX, масштаб текста.
- **История и сравнение.** До трёх любых датчиков за 5, 15 или 60 минут, общий курсор, минимум и максимум. При обрыве связи панель показывает время последнего замера.
- **Тихий фон на ПК.** Хост живёт в трее и опрашивает датчики только когда открыто окно или подключён телефон: без потребителей — 0 % процессора и 29–35 МБ рабочего набора.

## Первый запуск

1. Запустите EXE на ПК и установите подходящий APK на телефон.
2. Подключите устройства к одной локальной сети. Если Windows запросит сетевой доступ, разрешите его для частной сети.
3. Откройте окно хоста из трея. На телефоне отсканируйте QR-код или введите данные приглашения вручную.

Закрытие окна хоста не выключает приложение: оно остаётся в трее, а окно открывается двойным щелчком по значку.

## Сборка из исходников

Инструменты ставятся в `.tooling` и не меняют систему:

```powershell
.\scripts\setup-toolchain.ps1
. .\scripts\dev-env.ps1
dotnet build HardwareDisplay.slnx
dotnet test windows\tests\HardwareDisplay.Tests
.\scripts\run-host.ps1
.\scripts\build-installer.ps1 -Version 0.2.0
.\android\gradlew.bat -p android :app:assembleDebug :app:testDebugUnitTest
```

Сборка релиза автоматизирована: тег `v*` запускает GitHub Actions, который собирает EXE, MSI и APK, подписывает Windows-файлы при наличии сертификата и публикует релиз. Подробности, секреты и работа с ключами — в [docs/RELEASING.md](docs/RELEASING.md).

APK по архитектурам находятся в `android/app/build/outputs/apk/debug/`. Для телефона по USB — `tools\phone.ps1 shot`, `text`, `tap`. Подробнее: [документация](docs/README.md) · [Android-клиент](docs/ANDROID_CLIENT.md) · [Windows-хост](docs/HOST_DESKTOP.md) · [Протокол](docs/PROTOCOL.md) · [Пресеты](docs/PRESETS.md) · [Выпуск и подписи](docs/RELEASING.md).
