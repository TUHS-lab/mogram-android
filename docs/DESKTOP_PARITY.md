# Сверка модулей Mogram Desktop и Android

Каталоги Telegram/SourceFiles/mogram на момент сверки. Подсчёт включает C++, заголовки и Python. Колонка Android указывает точку входа, не гарантирует совпадение всех функций или тест на устройстве. Стандартные модули Telegram за пределами каталога в подсчёт не входят.

| ПК | Файлов | Android | Осталось перенести или проверить |
|---|---:|---|---|
| appearance | 2 | MogramAppearance, MogramFontApplier | Проверить все пресеты и шрифты |
| asr | 2 | Аналог не подтверждён | Локальное распознавание tinyasr |
| avatar | 2 | AvatarShapeRenderer | Все места отрисовки аватара |
| commands | 2 | QuickCommands, CommandAliasesActivity | Различия полного набора команд |
| effects | 4 | MogramEffectsOverlay, MogramStartupOverlay | Эффекты удаления и системные ограничения анимаций |
| feed | 2 | MogramFeedActivity, MogramFeedStore | Пагинация и фоновые обновления |
| forward | 2 | CopyForwardHelper | Альбомы, ограничения пересылки |
| ghost | 2 | GhostPolicy, GhostRequests | Сетевое поведение на разных типах чатов |
| history | 7 | MogHistoryDatabase, MogramHistoryActivity | Импорт базы ПК и фильтры |
| inline | 4 | InlineEvaluator | Покрытие операторов |
| lang | 2 | MogUi | Полнота переводов |
| misc | 6 | DcPingHelper, RegDateEstimator | Остальные инструменты |
| msginfo | 4 | MediaFingerprint, MogramMessageInfoSheet | Состав метаданных |
| music | 47 | MogramPlayerActivity, MogMusicIsland, SoundCloudClient, SongSpectrum | Полный каталог, присутствие, YouTube Music, синхронизация и фоновые очереди |
| notes | 2 | MogNotesStore, MogNoteEditorSheet | Синхронизация |
| passcode | 7 | FakePasscode, PrivacyLockController | Нужен изолированный тест сброса |
| peek | 2 | PeekController | Паритет жестов |
| perf | 2 | CacheAutoClean, FpsOverlay | Профилирование на физическом устройстве |
| pet | 2 | ChatPet, набор Clawd | Ходьба, сон и перетаскивание |
| plugins | 18 | MogPlugins, MogPluginsActivity, MogPluginCatalog | Три расширения из девяти. События, сетевые и Qt API, обновления каталога |
| profile | 2 | MogAppearance, ProfileActivity | CDN, удалённые профили, кадрирование и видеоэффекты |
| quote | 4 | MogramQuoteActivity, ShotPreview, MogShot, QuoteRenderer | Проверить альбомы, позднюю загрузку медиа и расхождения шрифтов Qt и Android |
| saveinator | 2 | SaveinatorClient, SaveinatorSheet | Нужно проверить ответы сервиса |
| scam | 2 | ScamGuard, ScamGuardUi | Источники и обновления правил |
| settings | 6 | MogramSettingsRegistry, MogramCategoryActivity | Сверка каждого ключа и миграций |
| snippets | 2 | SnippetsManagerActivity, SnippetsStore | Синхронизация шаблонов |
| stars | 2 | StarsStatsSheet | Периоды и валюты |
| stash | 2 | MogDraftStash, 12 текстов на тему | Ответы, вложения, форматирование и пересылки |
| stories | 2 | Аналог не подтверждён | Кастомная публикация Desktop |
| streamer | 2 | StreamerMode, StreamerPolicy | Покрытие всех экранов |
| tiktok | 2 | Аналог не подтверждён | Специализированный модуль |
| tweaks | 2 | MogramTweaks | Проверка всех переключателей |
| ui | 9 | MogUi | Отдельные окна и GIF профиля |
| update | 2 | MogramUpdater | Подписанный канал обновлений |
