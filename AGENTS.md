# MiniMax Bunny

Неофициальное Android-приложение с функционалом Bunny (общий чат, workbench, tasks, настройки моделей и расписаний). На текущем этапе это каркас: только экраны-заглушки и переходы между ними, без сети, данных, авторизации и фоновых сервисов.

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
- `app/src/main/res/mipmap-*` - иконка приложения: сгенерирована на основе аватара Bunny из ПК-версии MiniMax Code (`app.asar`, `out/_next/static/media/bunny-avatar.7c122f54.png`, 498x498); adaptive foreground 432x432 с персонажем в зоне 66dp, фон - радиальный градиент `drawable/ic_launcher_background.xml` (небесно-голубой: `#F4FAFF` в центре, `#6FB7EA` на краю 36dp).

## Экраны

- Chat (общий чат) - стартовый экран, пустой.
- Workbench - пустой.
- Tasks - пустой.
- Settings - список пунктов: Model mode, Bunny assistant model, Task model, Schedule task. Каждый пункт открывает пустой экран с заголовком и кнопкой возврата.

## Правила

- В приложении только функционал Bunny; не добавлять сеть, авторизацию, фоновые сервисы, аналитику и сторонние SDK без явной просьбы.
- Не добавлять признаки официального продукта MiniMax: идентификатор пакета `ru.thepirate.bunny`, название на экране MiniMax Bunny.
- Файлы кода - до 500 строк; UI-строки держать в `res/values/strings.xml`.
- Коммиты - в ветку `main`, push не делать без разрешения.
