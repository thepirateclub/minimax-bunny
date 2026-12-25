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
        fun resFor(text: String, kind: StepKind, status: ActivityStatus = ActivityStatus.DONE): Int =
            descriptionResFor(text, kind, status)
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
        // Every known present phrase overrides the step kind: deleting the
        // present map changes these results and fails the test.
        assertEquals(R.string.step_read_present, resFor("Смотрю файлы", StepKind.COMMAND, ActivityStatus.RUNNING))
        assertEquals(R.string.step_read_present, resFor("Looking through files", StepKind.WEB, ActivityStatus.PENDING))
        assertEquals(R.string.step_edit_present, resFor("Вношу правки", StepKind.READ, ActivityStatus.RUNNING))
        assertEquals(R.string.step_edit_present, resFor("Making changes", StepKind.COMMAND, ActivityStatus.PENDING))
        assertEquals(R.string.step_command_present, resFor("Запускаю команду", StepKind.READ, ActivityStatus.RUNNING))
        assertEquals(R.string.step_command_present, resFor("Running a command", StepKind.EDIT, ActivityStatus.PENDING))
        assertEquals(R.string.step_web_present, resFor("Смотрю в интернете", StepKind.AGENT, ActivityStatus.RUNNING))
        assertEquals(R.string.step_web_present, resFor("Looking online", StepKind.SKILL, ActivityStatus.PENDING))
        assertEquals(R.string.step_agent_present, resFor("Советуюсь с помощником", StepKind.PLAN, ActivityStatus.RUNNING))
        assertEquals(R.string.step_agent_present, resFor("Consulting the assistant", StepKind.CONTEXT, ActivityStatus.PENDING))
        assertEquals(R.string.step_skill_present, resFor("Открываю инструкцию", StepKind.NOTE, ActivityStatus.RUNNING))
        assertEquals(R.string.step_skill_present, resFor("Opening instructions", StepKind.THOUGHT, ActivityStatus.PENDING))
        assertEquals(R.string.step_plan_present, resFor("Составляю план", StepKind.WEB, ActivityStatus.RUNNING))
        assertEquals(R.string.step_plan_present, resFor("Making a plan", StepKind.AGENT, ActivityStatus.PENDING))
        assertEquals(R.string.step_context_present, resFor("Уточняю детали задачи", StepKind.EDIT, ActivityStatus.RUNNING))
        assertEquals(R.string.step_context_present, resFor("Clarifying task details", StepKind.COMMAND, ActivityStatus.PENDING))
        assertEquals(R.string.step_note_present, resFor("Записываю заметку по задаче", StepKind.READ, ActivityStatus.RUNNING))
        assertEquals(R.string.step_note_present, resFor("Saving a note about the task", StepKind.WEB, ActivityStatus.PENDING))
        assertEquals(R.string.step_answer_present, resFor("Отправляю ответ", StepKind.OTHER, ActivityStatus.RUNNING))
        assertEquals(R.string.step_answer_present, resFor("Sending the answer", StepKind.OTHER, ActivityStatus.PENDING))
        assertEquals(R.string.step_thought_present, resFor("Думаю над задачей…", StepKind.OTHER, ActivityStatus.RUNNING))
        assertEquals(R.string.step_thought_present, resFor("Thinking about the task…", StepKind.OTHER, ActivityStatus.PENDING))
        assertEquals(R.string.step_read_done, resFor("Посмотрел файлы", StepKind.COMMAND, ActivityStatus.DONE))
        assertEquals(R.string.step_read_done, resFor("Looked through files", StepKind.WEB, ActivityStatus.FAILED))
        assertEquals(R.string.step_read_present, resFor("Что-то новое и неизвестное", StepKind.READ, ActivityStatus.RUNNING))
        assertEquals(R.string.step_read_present, resFor("What is new and unknown", StepKind.READ, ActivityStatus.PENDING))
        assertEquals(R.string.step_read_done, resFor("Что-то новое и неизвестное", StepKind.READ, ActivityStatus.FAILED))
        assertEquals(R.string.step_read_done, resFor("Something new and unknown", StepKind.READ, ActivityStatus.DONE))
        assertTrue(descriptionFinished(ActivityStatus.DONE))
        assertTrue(descriptionFinished(ActivityStatus.FAILED))
        assertFalse(descriptionFinished(ActivityStatus.PENDING))
        assertFalse(descriptionFinished(ActivityStatus.RUNNING))
        assertEquals(R.string.step_other_done, resFor("Что-то новое и неизвестное", StepKind.OTHER))
        assertEquals(R.string.step_other_present, resFor("Something new and unknown", StepKind.OTHER, ActivityStatus.RUNNING))
        assertEquals(R.string.step_command_done, resFor("Команда обновить зависимости", StepKind.COMMAND))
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
    @Test
    fun gameStringsExistInBothLocalesWithoutEmoji() {
        val en = enFile.readText()
        val ru = ruFile.readText()
        val debugEn = File(moduleDir, "src/debug/res/values/strings.xml").takeIf { it.isFile }?.readText().orEmpty()
        val debugRu = File(moduleDir, "src/debug/res/values-ru/strings.xml").takeIf { it.isFile }?.readText().orEmpty()
        val enAll = en + debugEn
        val ruAll = ru + debugRu
        listOf(
            "chat_game_carrots",
            "chat_game_up",
            "chat_game_down",
            "chat_game_left",
            "chat_game_right",
            "icon_check_section_game",
        ).forEach { name ->
            assertTrue("$name must exist in English", enAll.contains("name=\"$name\""))
            assertTrue("$name must exist in Russian", ruAll.contains("name=\"$name\""))
        }
        assertFalse("icon check strings must stay debug-only", en.contains("name=\"icon_check_section_game\""))
        assertFalse("icon check strings must stay debug-only", ru.contains("name=\"icon_check_section_game\""))
        // Эмодзи в интерфейсе запрещены: морковка интерфейса - готовая картинка game_carrot.png.
        assertFalse("no carrot emoji anywhere", (enAll + ruAll).contains("\uD83E\uDD55"))
        assertFalse("no emoji anywhere", Regex("[\\uD83C-\\uDBFF][\\uDC00-\\uDFFF]").containsMatchIn(enAll + ruAll))
    }

    @Test
    fun noCarrotEmojiInUiResourcesOrSources() {
        val roots = listOf(File(moduleDir, "src/main/res"), File(moduleDir, "src/main/java"))
        val files = roots.filter { it.isDirectory }.flatMap { root ->
            root.walkTopDown()
                .filter { it.isFile && (it.extension == "xml" || it.extension == "kt") }
                .toList()
        }
        assertTrue("ui resource and source files found", files.size > 20)
        files.forEach { file ->
            val text = file.readText()
            assertFalse(
                "carrot emoji in " + file.name,
                text.contains("\uD83E\uDD55"),
            )
            if (file.extension == "xml") {
                assertFalse(
                    "emoji in string resource " + file.name,
                    Regex("[\\uD83C-\\uDBFF][\\uDC00-\\uDFFF]").containsMatchIn(text),
                )
            }
        }
    }
}

