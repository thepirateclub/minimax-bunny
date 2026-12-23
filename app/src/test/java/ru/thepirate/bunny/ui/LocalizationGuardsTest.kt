package ru.thepirate.bunny.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.thepirate.bunny.R
import ru.thepirate.bunny.data.ChatMessage
import ru.thepirate.bunny.data.ChatToolCall
import ru.thepirate.bunny.data.LanguageSettingsController
import ru.thepirate.bunny.data.UiLanguage
import ru.thepirate.bunny.data.UiLanguageStorage
import ru.thepirate.bunny.data.UiLanguageStore
import java.io.File
import java.time.Instant

/** Сторожа локализации: выбор языка, системные описания шагов, разделитель и дата. */
class LocalizationGuardsTest {
    private val moduleDir = listOf(File("."), File("app"))
        .firstOrNull { File(it, "src/main/res/values/strings.xml").isFile }
        ?: error("module directory with strings.xml not found")
    private val repoRoot = if (File(moduleDir, "src/main/res/values/strings.xml").isFile && File(moduleDir, "app/build.gradle.kts").isFile) {
        moduleDir
    } else {
        File("..")
    }
    private val enFile = File(moduleDir, "src/main/res/values/strings.xml")
    private val ruFile = File(moduleDir, "src/main/res/values-ru/strings.xml")

    private fun entries(file: File): Map<String, String> {
        val xml = file.readText()
        return Regex("<string name=\"([^\"]+)\">([^<]*)</string>")
            .findAll(xml)
            .associate { it.groupValues[1] to it.groupValues[2] }
    }

    private class MemoryStorage(var tag: String? = null) : UiLanguageStorage {
        override fun readTag(): String? = tag
        override fun writeTag(tag: String) {
            this.tag = tag
        }
    }

    @Test
    fun languageStoreDefaultsToEnglishAndRoundTrips() {
        val storage = MemoryStorage()
        val store = UiLanguageStore(storage)
        assertEquals(UiLanguage.ENGLISH, store.load())
        store.save(UiLanguage.RUSSIAN)
        assertEquals("ru", storage.tag)
        assertEquals(UiLanguage.RUSSIAN, UiLanguageStore(storage).load())
        store.save(UiLanguage.ENGLISH)
        assertEquals("en", storage.tag)
        assertEquals(UiLanguage.ENGLISH, UiLanguageStore(storage).load())
        storage.tag = "fr"
        assertEquals(UiLanguage.ENGLISH, store.load())
        storage.tag = null
        assertEquals(UiLanguage.ENGLISH, store.load())
    }

    @Test
    fun languageControllerSelectPersistsAndReloads() {
        val storage = MemoryStorage()
        val controller = LanguageSettingsController(UiLanguageStore(storage))
        assertEquals(UiLanguage.ENGLISH, controller.language)
        controller.select(UiLanguage.RUSSIAN)
        assertEquals(UiLanguage.RUSSIAN, controller.language)
        assertEquals("ru", storage.tag)
        val reloaded = LanguageSettingsController(UiLanguageStore(storage))
        assertEquals(UiLanguage.RUSSIAN, reloaded.language)
        reloaded.select(UiLanguage.ENGLISH)
        assertEquals("en", storage.tag)
        assertEquals(UiLanguage.ENGLISH, UiLanguageStore(storage).load())
    }

    @Test
    fun mainActivityAppliesSavedLanguageBeforeCompose() {
        val activity = File(moduleDir, "src/main/java/ru/thepirate/bunny/MainActivity.kt").readText()
        assertTrue("attachBaseContext must localize with the saved language", activity.contains("attachBaseContext"))
        assertTrue("localized context must be created from Configuration", activity.contains("createConfigurationContext"))
        assertTrue("saved language must be read from the controller", activity.contains("LanguageSettingsController.get(newBase).language"))
        assertTrue("changing language must persist via the controller", activity.contains("controller.select(selected)"))
        assertTrue("changing language must recreate the activity", activity.contains("recreate()"))
        assertTrue("configuration locale must come from UiLanguage", activity.contains("language.locale"))
    }

    @Test
    fun settingsSwitcherWiresBothLanguages() {
        val screens = File(moduleDir, "src/main/java/ru/thepirate/bunny/ui/Screens.kt").readText()
        assertTrue(screens.contains("R.string.settings_language_english"))
        assertTrue(screens.contains("R.string.settings_language_russian"))
        assertTrue(screens.contains("UiLanguage.ENGLISH"))
        assertTrue(screens.contains("UiLanguage.RUSSIAN"))
        assertTrue(screens.contains("onSelect(UiLanguage.ENGLISH)"))
        assertTrue(screens.contains("onSelect(UiLanguage.RUSSIAN)"))
        assertTrue(screens.contains("RadioButton"))
        assertTrue(screens.contains("selected = current == UiLanguage.ENGLISH"))
        assertTrue(screens.contains("selected = current == UiLanguage.RUSSIAN"))
    }

    @Test
    fun systemDescriptionsNeverSurfaceRawInForeignLanguage() {
        val knownRu = listOf(
            "Смотрю файлы", "Посмотрел файлы", "Вношу правки", "Внёс правки",
            "Запускаю команду", "Выполнил команду", "Смотрю в интернете", "Посмотрел в интернете",
            "Советуюсь с помощником", "Обратился к помощнику", "Открываю инструкцию", "Открыл инструкцию",
            "Составляю план", "Составил план", "Уточняю детали задачи", "Уточнил детали задачи",
            "Записываю заметку по задаче", "Записал заметку по задаче", "Отправляю ответ", "Отправил ответ",
            "Думаю над задачей…", "Подумал над задачей",
        )
        val knownEn = listOf(
            "Looking through files", "Looked through files", "Making changes", "Made changes",
            "Running a command", "Ran a command", "Looking online", "Looked online",
            "Consulting the assistant", "Consulted the assistant", "Opening instructions", "Opened instructions",
            "Making a plan", "Made a plan", "Clarifying task details", "Clarified task details",
            "Saving a note about the task", "Saved a note about the task", "Sending the answer", "Sent the answer",
            "Thinking about the task…", "Thought about the task",
        )
        val kinds = listOf(
            StepKind.READ, StepKind.EDIT, StepKind.COMMAND, StepKind.WEB, StepKind.AGENT,
            StepKind.SKILL, StepKind.PLAN, StepKind.CONTEXT, StepKind.NOTE, StepKind.ANSWER, StepKind.THOUGHT,
        )
        fun resFor(text: String, kind: StepKind): Int = descriptionResFor(text, kind)
        // Every known phrase in either source language maps to the step resource.
        knownRu.forEachIndexed { i, phrase ->
            val res = resFor(phrase, kinds[i % kinds.size])
            assertTrue("Russian phrase must resolve to a resource: " + phrase, res != 0)
        }
        knownEn.forEachIndexed { i, phrase ->
            val res = resFor(phrase, kinds[i % kinds.size])
            assertTrue("English phrase must resolve to a resource: " + phrase, res != 0)
        }
        assertEquals(R.string.step_read_present, resFor("Looking through files", StepKind.READ))
        assertEquals(R.string.step_read_present, resFor("Смотрю файлы", StepKind.READ))
        assertEquals(R.string.step_read_present, resFor("Looked through files", StepKind.READ))
        assertEquals(R.string.step_read_present, resFor("Посмотрел файлы", StepKind.READ))
        assertEquals(R.string.step_edit_present, resFor("Making changes", StepKind.EDIT))
        assertEquals(R.string.step_command_present, resFor("Команда обновить зависимости", StepKind.COMMAND))
        assertEquals(R.string.step_web_present, resFor("Проверяю сайт в интернете", StepKind.WEB))
        // Fallbacks by meaning in both languages.
        assertEquals(StepKind.READ.presentRes, resFor("Читаю документы проекта", StepKind.READ))
        assertEquals(StepKind.READ.presentRes, resFor("Reading project documents", StepKind.READ))
        assertEquals(StepKind.OTHER.presentRes, resFor("Что-то новое и неизвестное", StepKind.OTHER))
        assertEquals(StepKind.OTHER.presentRes, resFor("Something new and unknown", StepKind.OTHER))
        // Technical-looking text is rejected entirely (no raw leak).
        assertEquals(0, resFor("Вызов tools.bash нужно заменить", StepKind.OTHER))
        assertEquals(0, resFor("const value = await fetch(url)", StepKind.OTHER))
        // Visible steps are built from descriptionResFor() in ActivitySummary.stepFor;
        // the raw server phrase is never stored as a visible detail (wiring checked below).
        val summary = File(moduleDir, "src/main/java/ru/thepirate/bunny/ui/ActivitySummary.kt").readText()
        assertTrue(summary.contains("descriptionResFor(args"))
        assertTrue(summary.contains("step.descriptionRes != 0"))
        assertFalse(summary.contains("descriptionBased"))
    }

    @Test
    fun waitSeparatorKeepsSpacesInBothLocales() {
        val en = entries(enFile)["chat_wait_separator"].orEmpty()
        val ru = entries(ruFile)["chat_wait_separator"].orEmpty()
        assertEquals(" · ", en.trim('"'))
        assertEquals(" · ", ru.trim('"'))
        // The built APK must contain the same spaced separator; checked again in aapt2 audit.
        val joined = waitMetricsLine("Elapsed 0:12", "Usually 0:15", en.trim('"'))
        assertEquals("Elapsed 0:12 · Usually 0:15", joined)
        val joinedRu = waitMetricsLine("Идёт 0:12", "Обычно 38 с", ru.trim('"'))
        assertEquals("Идёт 0:12 · Обычно 38 с", joinedRu)
    }

    @Test
    fun timestampFollowsSelectedLanguage() {
        val epoch = Instant.parse("2026-12-23T09:05:00Z").toEpochMilli()
        val en = formatTimestamp(epoch, UiLanguage.ENGLISH)
        val ru = formatTimestamp(epoch, UiLanguage.RUSSIAN)
        assertFalse("English date must not contain Russian month: " + en, en.contains("дек"))
        assertFalse("English date must not contain Russian month: " + en, en.contains("Дек"))
        assertTrue("Russian date must contain Russian month: " + ru, ru.contains("дек"))
        assertFalse("Russian date must differ from English: " + ru, ru == en)
        assertTrue(en.contains("2026"))
        assertTrue(ru.contains("2026"))
    }
}

