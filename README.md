<p align="center">
  <img src="Mogram/src/main/res/mipmap-xxxhdpi/mogram_icon.png" alt="Mogram" width="110">
</p>

<h1 align="center">Mogram для Android</h1>

<p align="center">
  Telegram, который выглядит и ведёт себя так, как хотите вы.<br>
  Клиент на основе <a href="https://github.com/DrKLO/Telegram">Telegram for Android</a> с функциями <a href="https://github.com/TUHS-lab/mogram">Mogram Desktop</a>.
</p>

## Возможности

- **Приватность:** режим «Призрак» с исключениями и расписанием, режим стримера, очистка EXIF
- **Удалёнки:** удалённые сообщения и прежние версии правок остаются на телефоне
- **Безопасность:** предупреждения о мошенничестве, ложный пароль, защита чатов
- **Музыка:** плеер для SoundCloud и музыки из чатов, тексты песен, видеообложки
- **Кастомизация:** цвета, формы аватарок, эффекты, шрифты
- **Инструменты:** быстрые команды, заготовки, цитаты картинкой, лента каналов
- **Плагины:** встроенный Python, установка из каталога

Всё собрано в одном месте: **Настройки → Настройки Mogram**. Что перенесено с компьютера, а что нет: [docs/PORTING.md](docs/PORTING.md).

## Состояние

Это ранняя версия: часть функций компьютерного клиента ещё не перенесена, а поведение на разных телефонах мало проверено. Не полагайтесь на «Призрак» и защиту в важных случаях, пока не проверили их сами.

## Установка

Нужен Android 7.0 или новее, процессор arm64. Готовые APK лежат в [релизах](https://github.com/TUHS-lab/mogram-android/releases). Mogram ставится рядом с обычным Telegram и не заменяет его.

## Сборка

```bash
./scripts/build-apk.sh debug
./scripts/build-apk.sh release   # нужен свой ключ подписи, см. docs/BUILD.md
```

Подробности: [docs/BUILD.md](docs/BUILD.md). По умолчанию используются публичные API-параметры из официальных исходников Telegram. Свои положите в `mogram.properties` (образец: `mogram.properties.example`).

## Авторство и лицензии

**Основано на Mogram, автор [@tuhss](https://t.me/tuhss). https://github.com/TUHS-lab/mogram**

Это неофициальный клиент Telegram.

- Android-основа: [DrKLO/Telegram](https://github.com/DrKLO/Telegram), GPL v2 или новее: [LICENSE](LICENSE)
- Доработки Mogram: GPLv3 с сохранением авторства: [LICENSE-MOGRAM](LICENSE-MOGRAM), [MOGRAM_NOTICE.md](MOGRAM_NOTICE.md)
- Шрифт Nunito: SIL Open Font License 1.1, © The Nunito Project Authors
- Исходная инструкция Telegram: [docs/UPSTREAM_README.md](docs/UPSTREAM_README.md)
