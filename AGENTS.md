# MiniMax Bunny

Неофициальное Android-приложение с функционалом Bunny (общий чат, workbench, tasks, настройки моделей и расписаний). В разделе Chat реализованы вход в аккаунт MiniMax, общий чат с Bunny (переписка с выбором модели, отправка сообщений и потоковый ответ со служебными строками действий) и вторичный список облачных чатов; Workbench, Tasks и экраны настроек пока заглушки.

## Стек

- Kotlin, Jetpack Compose (Material 3), Navigation Compose
- Одна Activity (`ru.thepirate.bunny.MainActivity`), сборка Gradle (Kotlin DSL, version catalog `gradle/libs.versions.toml`)
- AGP 9.5.0 (встроенная поддержка Kotlin), Gradle 9.8.1, Kotlin 2.5.0, Compose BOM 2026.06.01 (ui 1.11.4, material3 1.4.0), Navigation Compose 2.9.8
- Версии зависимостей подобраны под установленный SDK (compileSdk 36): более новые AndroidX-релизы требуют compileSdk 37
- compileSdk 36, targetSdk 36, minSdk 26
- Идентификатор пакета: `ru.thepirate.bunny` (не `com.minimax.*`: приложение неофициальное)
- Название на экране: MiniMax Bunny

## Команды (PowerShell, из корня проекта)

Сборка debug APK:

```powershell
.\gradlew.bat assembleDebug
```

Готовый файл: `app\build\outputs\apk\debug\app-debug.apk`.

Очистка:

```powershell
.\gradlew.bat clean
```

Юнит-тестов и инструментальных тестов пока нет.

## Окружение

- Android SDK берётся из `ANDROID_HOME` (`V:\sdk` на этой машине); `local.properties` не нужен и не коммитится.
- JDK: подходит `JAVA_HOME` (Zulu 25) или встроенный JBR Android Studio (`C:\Program Files\Android\Android Studio\jbr`).
- Android Studio установлена в `C:\Program Files\Android\Android Studio`.

## Структура

- `app/src/main/java/ru/thepirate/bunny/MainActivity.kt` - точка входа, одна Activity.
- `app/src/main/java/ru/thepirate/bunny/ui/BunnyApp.kt` - маршруты, `NavHost`, верхняя и нижняя панели.
- `app/src/main/java/ru/thepirate/bunny/ui/Screens.kt` - пустые экраны-заглушки и список настроек.
- `app/src/main/java/ru/thepirate/bunny/ui/theme/Theme.kt` - тема Material 3.
- `app/src/main/java/ru/thepirate/bunny/data/` - сеть и состояние: `OAuthClient.kt` (OAuth device flow), `CloudApi.kt` (облачные агенты, чаты, модели, отправка), `CloudStream.kt` (разбор SSE-потока ответа), `ChatController.kt` (переписка, модели, отправка и повтор), `BunnyController.kt` (состояние входа и списка чатов), `SessionStore.kt` (токены в приватных SharedPreferences), `Http.kt`, `Json.kt`, `Models.kt`.
- `app/src/main/java/ru/thepirate/bunny/ui/ChatScreen.kt` - вход, экран ожидания подтверждения и список чатов; `ConversationScreen.kt` - переписка с Bunny (поле ввода, выбор модели, служебные строки действий); `ActivitySummary.kt` - сводки действий по вызовам инструментов; `ErrorText.kt`, `Format.kt` - тексты ошибок и дат.
- `app/src/main/res/mipmap-*` - иконка приложения: сгенерирована на основе аватара Bunny из ПК-версии MiniMax Code (`app.asar`, `out/_next/static/media/bunny-avatar.7c122f54.png`, 498x498); adaptive foreground 432x432 с персонажем в зоне 66dp, фон - радиальный градиент `drawable/ic_launcher_background.xml` (небесно-голубой: `#F4FAFF` в центре, `#6FB7EA` на краю 36dp).

## Экраны

- Chat (общий чат) - стартовый экран: если вход не выполнен, предлагает войти через код и ссылку в браузере; после входа открывает общий чат с Bunny: переписка, поле ввода, выбор модели из облачного config, отправка сообщения и потоковый ответ со служебными строками действий (Thought, Edited, Viewed и т.п.). Кнопка Chats открывает вторичный список облачных чатов аккаунта с обновлением, постраничной загрузкой и состояниями загрузки и ошибок.
- Chat session - открытый из списка старый облачный чат: история сообщений с догрузкой старых и продолжение переписки.
- Workbench - пустой.
- Tasks - пустой.
- Settings - список пунктов: Model mode, Bunny assistant model, Task model, Schedule task. Каждый пункт открывает пустой экран с заголовком и кнопкой возврата.

## Правила

- В приложении только функционал Bunny; не добавлять фоновые сервисы, аналитику и сторонние SDK без явной просьбы. Сеть и вход разрешены только для аккаунта MiniMax и облачных чатов Bunny.
- Вход: OAuth 2.0 Device Authorization Flow с PKCE S256 (`client_id=mcode-public`, `scope=agent.default`, `audience=agent-backend`) на `https://account.minimax.io/oauth2/*`; логин, пароль и код подтверждения вводит только пользователь в браузере. Токены хранятся только в приватных SharedPreferences (`bunny_auth`) и не логируются; токены с ПК не копировать.
- Облачные чаты: `https://code.minimax.io/minimax-cloud/api/v1/...` (`agent`, `agent/{name}/session` GET/POST, `session/{id}/message`, `config`) с Bearer-токеном, подписью `x-timestamp`/`x-signature` (MD5, как в ПК-версии), `yy` и параметрами `client=desktop&region=en` во всех запросах (GET и POST); поток ответа - `POST https://agent-stream.minimax.io/minimax-cloud/api/v1/session/{id}/message` (SSE, `client=desktop&region=en`); при 401 один раз обновить токен. Локальные API ПК-версии (`/minimax-desktop/...`) в приложении не использовать.
- Не добавлять признаки официального продукта MiniMax: идентификатор пакета `ru.thepirate.bunny`, название на экране MiniMax Bunny.
- Файлы кода - до 500 строк; UI-строки держать в `res/values/strings.xml`.
- Коммиты - в ветку `main`, push не делать без разрешения.
