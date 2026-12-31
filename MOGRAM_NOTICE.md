# Mogram: авторство и условия использования исходников

**Русский**

Mogram основан на [Telegram for Android](https://github.com/DrKLO/Telegram) (GPLv2+).
Всё, что добавлено поверх него (каталог `TMessagesProj/src/main/java/org/telegram/messenger/mogram/`, правки с пометкой `Mogram:`, дизайн, значки, галочка, бот выдачи галочек), © 2026 [@tuhss](https://t.me/tuhss), https://github.com/TUHS-lab/mogram-android.

Лицензия на эти доработки та же, GPLv3, с дополнительным условием по разделу 7(b) GPLv3 (сохранение указания авторства):

1. Любой, кто распространяет исходники или сборки, содержащие код Mogram (изменённый или нет), **обязан сохранить это уведомление и строку об авторстве**.
2. В README проекта и в окне «О программе» (или в юридических данных приложения) должна быть видимая строка с рабочей ссылкой:
   **«Основано на Mogram, автор @tuhss (https://t.me/tuhss). https://github.com/TUHS-lab/mogram-android»**
3. Изменения нужно помечать как изменения. Выдавать чужой клиент за оригинал или за свой с нуля нельзя.
4. Остальные условия GPLv3 действуют как обычно: исходники производных работ остаются открытыми под GPLv3.

Если условия не выполняются, лицензия на использование кода Mogram прекращается (GPLv3, раздел 8). Автор сначала направит письменное требование исправить нарушение, а при отказе оставляет за собой право защищать авторские права, в том числе в суде.

Это не запрет на форки: форки по GPL разрешены, если соблюдены условия выше.

**English**

Mogram is based on [Telegram for Android](https://github.com/DrKLO/Telegram) (GPLv2+).
Everything added on top (the `TMessagesProj/src/main/java/org/telegram/messenger/mogram/` directory, changes marked `Mogram:`, the design, icons, the badge and the badge bot) is © 2026 [@tuhss](https://t.me/tuhss), https://github.com/TUHS-lab/mogram-android.

These modifications use the same license, GPLv3, with an additional term under GPLv3 section 7(b) (preservation of author attributions):

1. Anyone distributing source code or binaries that contain Mogram code (modified or not) **must keep this notice and the attribution line**.
2. The project README and the application's About / legal information must show a visible line with a working link:
   **"Based on Mogram by @tuhss (https://t.me/tuhss). https://github.com/TUHS-lab/mogram-android"**
3. Changes must be marked as changes. Presenting someone else's client as the original, or as written from scratch, is not allowed.
4. All other GPLv3 terms apply as usual: derivative works stay open under GPLv3.

If these terms are not met, the license to use Mogram code terminates (GPLv3 section 8). The author will first send a written demand to cure the violation and otherwise reserves the right to enforce copyright, including in court.

This is not a ban on forks: forks are allowed under the GPL as long as the terms above are met.

## Движок плагинов

Движок Python-плагинов, его библиотека (`Mogram/src/main/python`), код `com.exteragram.*` и сборки exteraHook/LSPlant в `thirdparty/maven` перенесены из exteraGram (https://github.com/exteraSquad/exteraGram, GPL-3). ShadowHook принадлежит ByteDance (MIT).
