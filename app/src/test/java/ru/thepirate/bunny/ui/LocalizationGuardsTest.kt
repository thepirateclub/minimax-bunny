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
import ru.thepirate.bunny.appliedLocales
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
    fun appliedLocalesFollowSelectedLanguage() {
        val en = appliedLocales(UiLanguage.ENGLISH)
        val ru = appliedLocales(UiLanguage.RUSSIAN)
        assertEquals(listOf("en"), en.map { it.language })
        assertEquals(listOf("ru"), ru.map { it.language })
        assertEquals(UiLanguage.ENGLISH.locale, en.single())
        assertEquals(UiLanguage.RUSSIAN.locale, ru.single())
    }

    @Test
    fun languageOptionsSelectExactlyOneLanguageForEachChoice() {
        val enOptions = languageOptions(UiLanguage.ENGLISH)
        assertEquals(listOf(UiLanguage.ENGLISH, UiLanguage.RUSSIAN), enOptions.map { it.language })
        assertEquals(listOf(true, false), enOptions.map { it.selected })
        assertEquals(R.string.settings_language_english, enOptions[0].labelRes)
        assertEquals(R.string.settings_language_english_desc, enOptions[0].descRes)
        assertEquals(R.string.settings_language_russian, enOptions[1].labelRes)
        assertEquals(R.string.settings_language_russian_desc, enOptions[1].descRes)
        val ruOptions = languageOptions(UiLanguage.RUSSIAN)
        assertEquals(listOf(false, true), ruOptions.map { it.selected })
        assertEquals(1, ruOptions.count { it.selected })
        // Selecting the Russian option must persist Russian through the controller.
        val storage = MemoryStorage()
        val controller = LanguageSettingsController(UiLanguageStore(storage))
        controller.select(ruOptions.first { it.selected }.language)
        assertEquals(UiLanguage.RUSSIAN, controller.language)
        assertEquals("ru", storage.tag)
        controller.select(enOptions.first { it.selected }.language)
        assertEquals(UiLanguage.ENGLISH, controller.language)
        assertEquals("en", storage.tag)
    }

    @Test
    fun systemDescriptionsResolveToExactLocalizedResources() {
        fun resFor(text: String, kind: StepKind, finished: Boolean = true): Int =
            descriptionResFor(text, kind, finished)
        // Known Russian phrases -> exact done resources of their step kind.
        assertEquals(R.string.step_read_done, resFor("Посмотрел файлы", StepKind.READ))
        assertEquals(R.string.step_edit_done, resFor("Внёс правки", StepKind.EDIT))
        assertEquals(R.string.step_command_done, resFor("Выполнил команду", StepKind.COMMAND))
        assertEquals(R.string.step_web_done, resFor("Посмотрел в интернете", StepKind.WEB))
        assertEquals(R.string.step_agent_done, resFor("Обратился к помощнику", StepKind.AGENT))
        assertEquals(R.string.step_skill_done, resFor("Открыл инструкцию", StepKind.SKILL))
        assertEquals(R.string.step_plan_done, resFor("Составил план", StepKind.PLAN))
        assertEquals(R.string.step_context_done, resFor("Уточнил детали задачи", StepKind.CONTEXT))
        assertEquals(R.string.step_note_done, resFor("Записал заметку по задаче", StepKind.NOTE))
        assertEquals(R.string.step_answer_done, resFor("Отправил ответ", StepKind.ANSWER))
        assertEquals(R.string.step_thought_done, resFor("Подумал над задачей", StepKind.THOUGHT))
        // Known English phrases -> the same done resources.
        assertEquals(R.string.step_read_done, resFor("Looked through files", StepKind.READ))
        assertEquals(R.string.step_edit_done, resFor("Made changes", StepKind.EDIT))
        assertEquals(R.string.step_command_done, resFor("Ran a command", StepKind.COMMAND))
        assertEquals(R.string.step_web_done, resFor("Looked online", StepKind.WEB))
        assertEquals(R.string.step_agent_done, resFor("Consulted the assistant", StepKind.AGENT))
        assertEquals(R.string.step_skill_done, resFor("Opened instructions", StepKind.SKILL))
        assertEquals(R.string.step_plan_done, resFor("Made a plan", StepKind.PLAN))
        assertEquals(R.string.step_context_done, resFor("Clarified task details", StepKind.CONTEXT))
        assertEquals(R.string.step_note_done, resFor("Saved a note about the task", StepKind.NOTE))
        assertEquals(R.string.step_answer_done, resFor("Sent the answer", StepKind.ANSWER))
        assertEquals(R.string.step_thought_done, resFor("Thought about the task", StepKind.THOUGHT))
        // Known present-tense phrases -> exact present resources while running.
        assertEquals(R.string.step_read_present, resFor("Смотрю файлы", StepKind.READ, finished = false))
        assertEquals(R.string.step_read_present, resFor("Looking through files", StepKind.READ, finished = false))
        assertEquals(R.string.step_thought_present, resFor("Думаю над задачей…", StepKind.THOUGHT, finished = false))
        assertEquals(R.string.step_thought_present, resFor("Thinking about the task…", StepKind.THOUGHT, finished = false))
        assertEquals(R.string.step_command_present, resFor("Running a command", StepKind.COMMAND, finished = false))
        // Cross-tense known phrases still resolve inside their own kind, never to a foreign label.
        assertEquals(R.string.step_read_done, resFor("Смотрю файлы", StepKind.READ, finished = true))
        assertEquals(R.string.step_read_present, resFor("Looked through files", StepKind.READ, finished = false))
        // Unknown phrases -> concrete fallback of the step kind and tense, in both languages.
        assertEquals(R.string.step_read_done, resFor("Что-то новое и неизвестное", StepKind.READ))
        assertEquals(R.string.step_read_done, resFor("Something new and unknown", StepKind.READ))
        assertEquals(R.string.step_other_done, resFor("Что-то новое и неизвестное", StepKind.OTHER))
        assertEquals(R.string.step_other_present, resFor("Something new and unknown", StepKind.OTHER, finished = false))
        assertEquals(R.string.step_command_done, resFor("Команда обновить зависимости", StepKind.COMMAND))
        // A known phrase of a wrong kind still falls back inside the actual kind.
        assertEquals(R.string.step_read_done, resFor("Посмотрел файлы", StepKind.COMMAND))
        // Technical-looking text is rejected entirely (no raw leak).
        assertEquals(0, resFor("Вызов tools.bash нужно заменить", StepKind.OTHER))
        assertEquals(0, resFor("const value = await fetch(url)", StepKind.OTHER))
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
        assertEquals(UiLanguage.RUSSIAN, UiLanguage.fromTag("ru-RU"))
        assertEquals(UiLanguage.RUSSIAN, UiLanguage.fromTag("ru_RU"))
        assertEquals(UiLanguage.ENGLISH, UiLanguage.fromTag("en-US"))
    }
}

