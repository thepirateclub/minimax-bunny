# MiniMax Bunny

Неофициальное Android-приложение с функционалом Bunny (общий чат, проекты, история порождённых задач, tasks, настройки моделей и расписаний, Remote control). Реализованы: вход в аккаунт MiniMax, общий чат с Bunny (выбор модели, отправка, потоковый ответ с понятными русскими шагами работы по событиям потока, ожидание ответа с текущим шагом, последними действиями, таймером, средним временем и мини-игрой), раздел «Проекты» (группы-пространства ПК с вложенными чатами-задачами, счётчиками, раскрытием и поиском), раздел «История» (плоский список порождённых задач с открытием реальной переписки), Remote control (мастер связывания ПК, список чатов ПК, экран подключённого ПК и переписка с ПК) и экран проверки иконок; Tasks и часть экранов настроек - заглушки.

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

Юнит-тесты (JVM, без устройства, включая проверку русской локализации `UiLanguageTest`):

```powershell
.\gradlew.bat testDebugUnitTest
```

Инструментальных тестов пока нет.

## Окружение

- Android SDK берётся из `ANDROID_HOME` (`V:\sdk` на этой машине); `local.properties` не нужен и не коммитится.
- JDK: подходит `JAVA_HOME` (Zulu 25) или встроенный JBR Android Studio (`C:\Program Files\Android\Android Studio\jbr`).
- Android Studio установлена в `C:\Program Files\Android\Android Studio`.

## Структура

- `app/src/main/java/ru/thepirate/bunny/MainActivity.kt` - точка входа, одна Activity.
- `app/src/main/java/ru/thepirate/bunny/ui/BunnyApp.kt` - маршруты (`Routes`), `NavHost` с анимациями переходов, шторка меню, верхняя панель (стрелка «назад» вектором `ChatIcons.Back`, анимированный заголовок).
- `app/src/main/java/ru/thepirate/bunny/ui/Screens.kt` - спящие пустые экраны Tasks и настроек, список настроек по секциям (Models, Connection).
- `app/src/main/java/ru/thepirate/bunny/ui/theme/Theme.kt` - светлая и тёмная схемы Material 3, `BunnyShapes`.
- `app/src/main/java/ru/thepirate/bunny/ui/ChatIcons.kt` - собственный набор линейных иконок в сетке 24x24 (штрих 2 dp, круглые концы; заполненные только Stop и Play) и многоцветная векторная морковка `ChatIcons.Carrot`; эмодзи и текстовые глифы в интерфейсе не используются.
- `app/src/main/java/ru/thepirate/bunny/ui/Design.kt` - общие элементы дизайна: `BunnyButton`, `BunnyCard`, `IconBadge`, `TypingDots`, `StateMessage`/`EmptyState`/`ErrorState`, `InlineError`, `LoadingState`, `SectionTitle`, `Modifier.bouncyClickable`.
- `app/src/main/java/ru/thepirate/bunny/ui/ChatScreen.kt` - вход, экран ожидания подтверждения; `ProjectsScreen.kt` - раздел «Проекты» (секции по активности, группы-проекты, вложенные задачи, «Завершено · N», поиск, честный диалог о создании проектов на ПК); `ProjectTaskCard.kt` - карточка задачи в проекте; `WorkbenchScreen.kt` - раздел «История» (плоский список порождённых задач с обновлением); `WorkbenchTaskScreen.kt` - открытая задача: плашка реальных метаданных и переписка; `TaskUi.kt` - подписи статусов и происхождения задач; `ConversationScreen.kt` - переписка с Bunny, чат ПК и старые облачные сессии; `ResultCard.kt` - карточка итога ответа («Готово», «Не получилось», «Остановлено») со временем и следующими действиями; `ChatInput.kt` - поле ввода с анимацией; `WaitCard.kt` - карточка ожидания с текущим шагом, последними понятными действиями, таймером, средним временем и мини-игрой; `MiniGame.kt` - мини-игра «Catch the carrot»; `ActivitySummary.kt` - человеческие шаги по вызовам инструментов и текущему шагу (без сырых имён, кодов и ID); `MessageText.kt`, `ModelText.kt` - очистка текста ответа от служебных ссылок и ID и человеческие имена моделей; `ModelSettingsScreen.kt` - выбор модели с человеческими именами без provider_id и служебного пути и заглушка Model mode; `RemoteControlScreen.kt` - Remote control (мастер связывания, подключённый ПК, чат ПК); `IconCheckScreen.kt` - экран проверки иконок и состояний (включая превью итогов ответа); `ErrorText.kt`, `Format.kt` - тексты ошибок, даты и длительности.
- `app/src/main/java/ru/thepirate/bunny/data/` - сеть и состояние: `OAuthClient.kt` (OAuth device flow), `CloudApi.kt` (облачные агенты, чаты, модели, отправка), `CloudStream.kt` (разбор SSE-потока ответа), `ChatController.kt`, `ChatMapping.kt`, `ChatModels.kt`, `ChatUi.kt`, `MessageParser.kt` (переписка, модели, отправка, повтор), `BunnyController.kt` (состояние входа, списка чатов и Remote control), `SessionStore.kt` (токены в приватных SharedPreferences), `ReplyStats.kt` (среднее время ответа и лучший счёт игры в SharedPreferences `bunny_stats`), `ModelSettingsController.kt`, `Rc*.kt` (Remote control: API, контроллеры, кэш сессий и диалогов, `RcSessionModels.kt` и `RcSessionParse.kt` - проекты, сессии, назначения и дочерние задачи), `ProjectsModel.kt`, `WorkbenchModel.kt` (группы проектов и порождённые задачи из реальных полей шлюза), `Http.kt`, `Json.kt`, `Models.kt`.
- `app/src/main/res/mipmap-*` - иконка приложения: сгенерирована на основе аватара Bunny из ПК-версии MiniMax Code (`app.asar`, `out/_next/static/media/bunny-avatar.7c122f54.png`, 498x498); adaptive foreground 432x432 с персонажем в зоне 66dp, фон - радиальный градиент `drawable/ic_launcher_background.xml` (небесно-голубой: `#F4FAFF` в центре, `#6FB7EA` на краю 36dp).

## Экраны

- Chat (общий чат) - стартовый экран: если вход не выполнен, предлагает войти через код и ссылку в браузере; после входа открывает главный диалог ПК или облачный чат с подписью «Работа без ПК»: переписка, поле ввода, отправка сообщения и потоковый ответ. Действия показываются понятными русскими фразами по реальным событиям потока (что читается, что меняется, какая команда или проверка выполняется), без «Thought N time(s)» и сырых имён инструментов; под шапкой идёт полоса активности. Во время ожидания карточка показывает текущий шаг, до трёх последних действий, таймер и среднее время ответа, а от 20 с - предложение мини-игры «Поймай морковку» (сетка 3x3, раунд 15 с, лучший счёт). После завершения ответа показывается заметный итог с иконкой, цветом и временем ответа: «Готово», «Не получилось» (с причиной) или «Остановлено»; исход хранится в `ChatMessage.outcome`. У последнего ответа есть понятные следующие действия: «Написать ещё» (фокус в поле ввода), «Повторить» (при ошибке или остановке) и «Открыть результат» (если в ответе есть ссылка); технические ID в итоге не показываются. В тексте ответа служебные ссылки на задачи показываются только названием, внутренние ID и сырая markdown-разметка скрываются; подпись под полем ввода - про Bunny без чужого имени продукта.
- Проекты - группы-пространства ПК из `/remote-control/projects` с вложенными чатами-задачами из `/remote-control/project/sessions`: секции «В работе», «Недавние», «Без недавней активности» и сворачиваемая «Ранее», счётчики, статусы и относительное время; выполняющиеся задачи раскрыты, завершённые - под сворачиваемой строкой «Завершено · N»; поиск по проектам и задачам. Плюс в шапке честно сообщает, что проекты создаются на ПК: API создания проекта телефону недоступен.
- История - плоский список порождённых задач (назначения Bunny, локальные и фоновые задачи, дочерние задачи) по реальным полям `assignment` и `purpose`; без данных - честное пустое состояние.
- История задачи - открытая из «Истории» задача: плашка с реальными статусом, проектом, происхождением, временем поручения, числом дочерних задач и родительской задачей, ниже - реальная переписка с ПК.
- Вход в чат - открытый из «Проектов» чат ПК: история сообщений с догрузкой старых и продолжение переписки.
- Remote control (PC) - мастер связывания ПК, экран подключённого ПК и переписка с главным чатом ПК. Компьютер подписан «Компьютер» без имени машины; проверочное сообщение мастеру - простыми словами, без служебных ID; итог подключения - «Всё готово».
- Шторка меню - только готовые разделы: Bunny, Проекты, История, Настройки.
- Tasks, Model mode, Schedule task - пустые заглушки: маршруты и экраны остаются в `NavHost` спящими до реализации и из меню и настроек не открываются.
- Icon check - экран проверки всех иконок на реальных размерах и фонах и превью состояний (пустое, ошибка, встроенная ошибка, ожидание с мини-игрой); отладочный экран, в меню и настройках не открывается, код и маршрут остаются для разработки.
- Settings - список секций: Models (Bunny assistant model, Task model), Connection (Remote control (PC)).

## Правила

- В приложении только функционал Bunny; не добавлять фоновые сервисы, аналитику и сторонние SDK без явной просьбы. Сеть и вход разрешены только для аккаунта MiniMax, облачных чатов Bunny и Remote control.
- Вход: OAuth 2.0 Device Authorization Flow с PKCE S256 (`client_id=mcode-public`, `scope=agent.default`, `audience=agent-backend`) на `https://account.minimax.io/oauth2/*`; логин, пароль и код подтверждения вводит только пользователь в браузере. Токены хранятся только в приватных SharedPreferences (`bunny_auth`) и не логируются; токены с ПК не копировать.
- Облачные чаты: `https://code.minimax.io/minimax-cloud/api/v1/...` (`agent`, `agent/{name}/session` GET/POST, `session/{id}/message`, `config`) с Bearer-токеном, подписью `x-timestamp`/`x-signature` (MD5, как в ПК-версии), `yy` и параметрами `client=desktop&region=en` во всех запросах (GET и POST); поток ответа - `POST https://agent-stream.minimax.io/minimax-cloud/api/v1/session/{id}/message` (SSE, `client=desktop&region=en`); при 401 один раз обновить токен. Локальные API ПК-версии (`/minimax-desktop/...`) в приложении не использовать.
- Не добавлять признаки официального продукта MiniMax: идентификатор пакета `ru.thepirate.bunny`, название на экране MiniMax Bunny.
- Файлы кода - до 500 строк; UI-строки держать в `res/values/strings.xml`.
- Иконки - только из `ChatIcons` (векторы, без эмодзи и текстовых глифов вроде `✓`); новые иконки добавлять в `ChatIcons` и на экран `Icon check`.
- Коммиты - в ветку `main`, push не делать без разрешения.
