# BoostyTV — архитектура проекта

> Документ описывает проверенную структуру ветки `Boosty-Compose`. При изменении кода обновляйте карту компонентов. Если описание расходится с исходниками, приоритет у исходников и тестов.

## 1. Назначение и платформа

BoostyTV — Android TV-клиент Boosty с нативными Compose-каталогами и интеграцией существующих Android-компонентов.

Подтверждённая конфигурация:
- Kotlin 2.2.10; Android Gradle Plugin 8.10.1.
- Jetpack Compose; приложение собрано из Gradle-модулей `:app`, `:core-ui`, `:feature-player`, `:core-settings` и `:core-player`.
- `compileSdk = 36`, `targetSdk = 35`, `minSdk = 23`.
- Java/Kotlin bytecode target 17.
- Application ID: `tv.boosty.app`.
- CI использует JDK 17 и Gradle 8.11.1.

## 2. Слои и ответственность

### Gradle-модули
- `:app` — Activity/Compose-экраны приложения, навигация, сетевой клиент, каталог, авторизация и связывание модулей.
- `:core-ui` — Android-библиотека дизайн-системы: `BystiTheme`, токены, иконки, кнопки, карточки, image loader с дисковым кэшем и Compose-компоненты. Activity и навигацию не содержит.
- `:feature-player` — Android-библиотека UI плеера: `ComposePlayerScreen`, `PlayerPreferences`, `RemoteSeek`. Не зависит от `:app`; открытие комментариев передаётся callback-ом.
- `:core-settings` — Android-библиотека хранения пользовательских настроек (`SettingsRepository`, стабильные ключи SharedPreferences).
- `:core-player` — чистый Kotlin-модуль плеерной политики (`PlayerOptions`, `EndAction`, `VideoScale`) с JVM-тестами; Android-зависимостей не содержит.
- Направление зависимостей: `:app` → `:core-ui` → `:core-settings`; `:app` → `:feature-player` → `:core-ui`, `:core-player`, `:core-settings`; `:app` → `:core-settings`, `:app` → `:core-player`. Обратных зависимостей от `:app` быть не должно.
- Общий пакет `tv.boosty.app` используется в нескольких модулях для обратной совместимости импортов; новые публичные API должны явно помечаться `public`/`internal` с учётом границ модуля.

### UI / Android entry points
Исходники расположены в `app/src/main/java/tv/boosty/app/`.

- `MainActivity.kt` — основной Android entry point, маршрутизация и интеграция главного интерфейса.
- `MainHomeScreen.kt` — главный Compose-экран.
- `ComposeCatalogActivity.kt`, `ComposeSubscriptionsActivity.kt`, `ComposeHistoryActivity.kt`, `ComposeTagsActivity.kt`, `ComposeLiveActivity.kt` — отдельные TV-facing экраны.
- `CreatorFeedActivity.kt`, `CreatorSearchActivity.kt` — экраны ленты автора и поиска авторов.
- `ComposePlayerScreen.kt`, `NativePlayerActivity.kt`, `VideoPreviewActivity.kt` — UI и Android entry points сценариев просмотра.
- `BoostyWebActivity.kt` — WebView-оболочка/браузер; не заменять WebView без отдельного архитектурного решения.

### State / ViewModel
ViewModel держат состояние экранов и связывают UI с репозиториями. В проекте используются StateFlow и coroutine-based state updates. Новые состояния должны быть предсказуемыми и тестируемыми; не переносите сетевые запросы и файловое хранилище в composable-функции.

### Data / repositories
- `BoostyApiClient.kt` — HTTP/API и работа с сессией.
- `CatalogRepository.kt` — данные каталога и лент.
- Отдельные repositories обслуживают историю, прогресс просмотра, настройки, теги, эфиры и избранных авторов.
- Парсеры и чистые правила по возможности держать отдельно от Android UI, чтобы покрывать их JVM unit tests.

### Media and browser
- Media3/ExoPlayer — движок встроенного воспроизведения.
- Android WebView — официальный вход/веб-сценарии Boosty.
- Compose интегрирует эти Android-компоненты; не переписывать движки ради визуального обновления UI.

## 3. Ключевые доменные границы

1. **Авторизация и сессия.** Не менять формат сохранённой сессии, cookie bridge или token refresh без отдельного плана миграции и регрессионных тестов. Текущая документация API описывает шифрование сессии AES-GCM с Android Keystore; сверяйте детали с актуальным `BoostyApiClient.kt`.
2. **Доступ к публикациям.** Не считать неизвестный `hasAccess` подтверждением доступа. Не раскрывать закрытый контент и media URL при неизвестном/отрицательном доступе.
3. **История и прогресс.** Сохранять canonical video IDs и совместимость со старыми SharedPreferences/JSON записями. Не допускать, чтобы запоздалое событие pause/onStop отменяло подтверждённое завершение.
4. **Настройки.** Сохранять существующие SharedPreferences file/key/value и поведение обновления. Любая миграция — отдельный тестируемый шаг.
5. **Навигация TV.** D-pad, focus, Back, возврат из плеера/браузера и восстановление позиции — часть функционального контракта, а не косметика.

## 4. Ограничения целевого устройства

Основные целевые устройства проекта — Xiaomi Mi TV Stick 1-го и 2-го поколения (1 GB RAM, ARMv7/Cortex-A53). Проверка build 424 выполнена на обоих поколениях; на 1-м поколении устройство работает под Android 11 (SDK 30), для 2-го поколения модель и версия Android через ADB не зафиксированы. Нижняя граница совместимости приложения — minSdk 23 (Android 6), но Android 9 физически не проверялся. Это ограничение должно влиять на решения:
- избегать неограниченного кеширования и загрузки больших списков;
- освобождать ненужные экраны/ресурсы и ограничивать параллельные запросы;
- не добавлять тяжёлые библиотеки без измеримой пользы;
- проверять фокус и производительность с реальным D-pad;
- не считать desktop/emulator success эквивалентом проверки на целевом Stick.

## 5. API: уровень достоверности

Внутренние Boosty endpoints не следует называть официальным стабильным публичным API. Фактические endpoint и парсинг описаны в [BOOSTY_API_REFERENCE.md](BOOSTY_API_REFERENCE.md). Сторонние клиенты — источник гипотез, не доказательство контракта.

Любое изменение endpoint, DTO, пагинации, авторизации или доступа к медиа должно включать:
- сверку с текущим исходником;
- обезличенный fixture, если это возможно;
- unit tests для валидных, пустых, malformed и граничных ответов;
- обновление API reference;
- явное описание того, что проверено на реальной сессии, а что остаётся гипотезой.

## 6. Где искать актуальное состояние

- [BOOSTY_API_REFERENCE.md](BOOSTY_API_REFERENCE.md) — API и ограничения достоверности.
- [TESTING.md](TESTING.md) — команды и ручная матрица.
- [RELEASE.md](RELEASE.md) — правила релизов.
