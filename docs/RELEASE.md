# BoostyTV — сборка и выпуск APK

## 1. Основной принцип

Релизный APK должен быть подписан тем же постоянным ключом, что и предыдущие совместимые версии. Потеря или замена ключа может помешать обновлению приложения поверх установленной версии и привести к необходимости удаления приложения с потерей локальных данных.

Никогда не генерируйте новый production keystore автоматически и не меняйте package ID без отдельного решения владельца.

## 2. Идентификаторы и совместимость

Подтверждённая конфигурация ветки `Boosty-Compose`:
- applicationId: `tv.boosty.app`;
- minSdk: 23;
- targetSdk: 35;
- compileSdk: 36.

Перед релизом проверьте фактические значения в `app/build.gradle.kts` и manifest. Сохраняйте SharedPreferences, формат сессии, историю, playback progress и совместимость настроек. Любая миграция должна иметь план и тесты.

## 3. Подписание

Gradle читает signing settings из environment variables:
- `ANDROID_KEYSTORE_PATH`;
- `ANDROID_KEYSTORE_PASSWORD`;
- `ANDROID_KEY_ALIAS`;
- `ANDROID_KEY_PASSWORD`.

Workflow дополнительно получает `ANDROID_KEYSTORE_BASE64` из GitHub Actions secrets, временно декодирует keystore в runner temp directory и передаёт путь в Gradle.

Правила:
- не коммитить keystore, base64 keystore, пароли, alias secrets или локальные signing files;
- не выводить секреты в stdout/stderr;
- не копировать секреты в issue, prompt, документацию или отчёт;
- не менять signing secrets и не создавать новые без явного разрешения владельца;
- локальная release-сборка допустима только в контролируемой среде с уже предоставленным владельцем ключом.

## 4. Официальный workflow

Файл: `.github/workflows/release-build.yml`.

Workflow называется **BoostyTV Signed Release** и запускается push в `Boosty-Compose` либо вручную через workflow_dispatch. Он:
1. проверяет JDK/Gradle/Android SDK;
2. запускает `gradle --no-daemon testDebugUnitTest`;
3. собирает Debug APK;
4. проверяет наличие signing secrets и декодирует временный keystore;
5. собирает signed Release APK;
6. проверяет подпись через apksigner, package/minSdk через aapt и вычисляет SHA-256;
7. загружает artifact;
8. публикует APK в GitHub Releases.

Push в рабочую ветку может автоматически запустить публикацию. Поэтому агент не должен отправлять push/commit в эту ветку без прямого разрешения владельца на соответствующее действие. Не нажимать workflow_dispatch и не публиковать релиз без отдельного явного разрешения.

## 5. Проверка конкретного релиза

Для любого передаваемого APK зафиксировать:
- GitHub Actions run ID/number и URL;
- workflow conclusion;
- точный commit SHA, на котором завершился run;
- имя release/tag;
- имя и размер APK;
- SHA-256;
- результат проверки подписи и package ID;
- факт ручной установки на целевом устройстве, если она проводилась.

Не выдавать workflow artifact ZIP за APK. Не использовать ссылку на старый release, если пользователь просит последнюю сборку. После установки поверх старой версии проверить, что вход, настройки, история и прогресс просмотра сохранились.

## 6. Критерии релизной готовности

- Unit tests прошли на точном SHA.
- Debug и signed Release APK собраны.
- APK signature/package/minSdk проверены.
- Artifact загружен, release asset доступен.
- Нет незакрытых блокирующих регрессий.
- Физическая проверка Xiaomi Mi TV Stick отмечена отдельно и не подменяется CI.
