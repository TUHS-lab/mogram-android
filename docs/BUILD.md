# Сборка Mogram APK

## Инструменты

- JDK 17.
- Android SDK Platform 36 и Build Tools 36.0.0.
- NDK 27.2.12479018 и CMake 3.22.1.
- Git с поддержкой submodules; Gradle 8.13 загружает wrapper из репозитория.

```bash
git clone --recursive https://github.com/TUHS-lab/mogram-android.git
cd mogram-android
# В существующем клоне:
git submodule update --init --recursive --depth 1
export ANDROID_HOME=/path/to/android-sdk
sdkmanager 'platforms;android-36' 'build-tools;36.0.0' 'ndk;27.2.12479018' 'cmake;3.22.1'
```

Исходные native-библиотеки и медиа требуют submodules. Предсобранные статические библиотеки upstream уже находятся в `TMessagesProj/jni/prebuild`.

## Telegram API

Получите собственные параметры на [my.telegram.org](https://my.telegram.org/apps), согласно [официальной инструкции](https://core.telegram.org/api/obtaining_api_id).

По запросу владельца в `gradle/mogram-api.properties` сохранена публичная пара из официальных Android-исходников (`api_id=4`). Она общая для Debug и Release. Это не гарантирует отсутствие ограничений сервера; Telegram требует собственный API ID для распространения стороннего клиента.

Чтобы переопределить параметры, скопируйте `mogram.properties.example` в `mogram.properties` и заполните оба поля, убрав начальные `#`. Файл исключён из Git. Альтернатива — переменные окружения `TELEGRAM_API_ID` и `TELEGRAM_API_HASH`; они имеют приоритет над файлом. Не отправляйте значения в чат и не коммитьте их.

Сборка APK с некорректными параметрами останавливается. Компиляция Java и ресурсов без упаковки допускается без параметров для CI; такой APK не создаётся.

## Debug APK

```bash
./scripts/test-logic.sh
./scripts/build-apk.sh debug --max-workers=4
```

Результат: `Mogram/build/outputs/apk/debug/Mogram-debug.apk`. Используется локальная Android debug-подпись. По умолчанию собирается arm64-v8a для Android 7.0 и новее.

В Android Studio откройте корень проекта и выберите модуль `Mogram`, вариант `debug`. Исходные приложения Telegram исключены из стандартной конфигурации; для их просмотра существует параметр `-PtelegramUpstreamApps=true`, но сборка этих приложений не относится к Mogram.

## Release APK

Создайте собственный постоянный ключ, например `keytool -genkeypair -keystore /private/path/mogram-release.jks -alias mogram -keyalg RSA -keysize 3072 -validity 10000`. Пароли вводите интерактивно.

Скопируйте `mogram-signing.properties.example` в `mogram-signing.properties`, укажите абсолютный путь к ключу и пароли. Оба файла с реальными данными должны оставаться вне Git. Сохраните ключ и пароли: без них нельзя обновить уже установленную Release-сборку.

```bash
./scripts/build-apk.sh release --max-workers=2
```

Результат: `Mogram/build/outputs/apk/release/Mogram-release.apk`, пакет `ltd.kapusta.mogram`. Release отключает отладку, использует R8 и сжатие ресурсов. Локальный первоначальный ключ хранится вне репозитория в `~/.local/share/mogram-android/signing/`, параметры — в игнорируемом `mogram-signing.properties` с правами `600`.

### Архитектуры и версии Android

| Параметры Gradle | Архитектура | Минимальная версия | Python |
| --- | --- | --- | --- |
| По умолчанию | arm64-v8a | Android 7.0 (API 24) | 3.12 |
| `-PmogramAbi=arm64-v8a -PmogramAndroid6=true` | arm64-v8a | Android 6.0 (API 23) | 3.12 |
| `-PmogramAbi=armeabi-v7a` | ARM 32-bit | Android 6.0 (API 23) | 3.11 |
| `-PmogramAbi=x86_64` | x86_64 | Android 7.0 (API 24) | 3.12 |
| `-PmogramAbi=x86_64 -PmogramAndroid6=true` | x86_64 | Android 6.0 (API 23) | 3.12 |
| `-PmogramAbi=x86` | x86 32-bit | Android 6.0 (API 23) | 3.11 |
| `-PmogramAbi=universal` | arm64-v8a, x86_64 | Android 7.0 (API 24) | 3.12 |
| `-PmogramAbi=universal -PmogramAndroid6=true` | arm64-v8a, armeabi-v7a, x86_64, x86 | Android 6.0 (API 23) | 3.11 |

Передайте параметры в `scripts/build-apk.sh release`. Каждый запуск создаёт APK для одной архитектуры. Копируйте готовый файл под отдельным именем, прежде чем собирать следующую архитектуру. Для современных 64-битных сборок используется Chaquopy 17 с поддержкой страниц памяти 16 КБ. Сборка для Android 6 использует Chaquopy 15, поэтому на устройствах с 16 КБ следует выбирать современный APK.

Проверка строк интерфейса в готовом Release APK: `python scripts/check-apk-locales.py Mogram/build/outputs/apk/release/Mogram-release.apk`.

На машине первоначальной настройки JDK установлен через mise: `mise exec java@temurin-17 -- ./scripts/build-apk.sh release --no-daemon --max-workers=2 -Dorg.gradle.jvmargs=-Xmx5g`. SDK задан в игнорируемом `local.properties`.

## GitHub Actions

В Settings → Secrets and variables → Actions репозитория для Release нужны `MOGRAM_KEYSTORE_BASE64` (base64 ключа JKS) и `MOGRAM_KEYSTORE_PASSWORD` (пароль хранилища и ключа, alias `mogram`). Опциональные `TELEGRAM_API_ID` и `TELEGRAM_API_HASH` переопределяют публичные API-параметры.

Затем Actions → Android → Run workflow → выберите `release` или `debug`. После успешной сборки скачайте artifact `mogram-arm64-release` или `mogram-arm64-debug`.

Автоматический job `verify` выполняет тесты логики и компиляцию Java/ресурсов без API-параметров. Ручной job `apk` собирает native-код и APK. Успешный `verify` сам по себе не подтверждает сборку APK и работу приложения на устройстве.

Firebase push, Google Maps и Play Integrity не настроены на новый пакет. Upstream JSON и ключи не являются конфигурацией Mogram. Для полноценной поддержки этих сервисов нужна собственная регистрация; Google Services plugin в стандартной сборке отключён.
