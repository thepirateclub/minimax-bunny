package ru.thepirate.bunny.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.thepirate.bunny.data.ChatMessage
import ru.thepirate.bunny.data.ChatToolCall
import java.io.File

class ActivityDetailTest {
    private val moduleDir = listOf(File("."), File("app"))
        .firstOrNull { File(it, "src/main/res/values-ru/strings.xml").isFile }
        ?: error("strings.xml not found")
    private val stringsFile = File(moduleDir, "src/main/res/values-ru/strings.xml")
    private val uiDir = File(moduleDir, "src/main/java/ru/thepirate/bunny/ui")

    private fun entries(): Map<String, String> {
        val xml = stringsFile.readText()
        return Regex("<string name=\"([^\"]+)\">([^<]*)</string>")
            .findAll(xml)
            .associate { it.groupValues[1] to it.groupValues[2] }
    }

    @Test
    fun detailKeepsRealResultAndThinkingWithoutTechnicalIds() {
        assertEquals("Прочитал правила проекта.", cleanStepDetail("Прочитал правила проекта."))
        assertEquals("Помощник проверил сборку.", cleanStepDetail("Помощник проверил сборку."))
        assertEquals(
            listOf("Первая строка", "Вторая строка"),
            stepDetailLines(ActivityStep(StepKind.READ, detailText = "Первая строка\nВторая строка")),
        )
        val thought = activitySteps(
            ChatMessage(
                id = "a2",
                role = "assistant",
                content = "Ответ",
                thinkingCount = 1,
                thinkingContent = "Сначала посмотрел файлы, затем проверил сборку.",
            ),
        )
        assertEquals(1, thought.size)
        assertEquals(StepKind.THOUGHT, thought[0].kind)
        assertEquals(listOf("Сначала посмотрел файлы, затем проверил сборку."), stepDetailLines(thought[0]))
        val step = ActivityStep(StepKind.AGENT, detailText = cleanStepDetail("Помощник проверил сборку."))
        assertEquals(listOf("Помощник проверил сборку."), stepDetailLines(step))
    }

    @Test
    fun detailEmptyWhenNoRealDetail() {
        assertNull(cleanStepDetail(null))
        assertNull(cleanStepDetail(""))
        assertNull(cleanStepDetail("   "))
        assertNull(cleanStepDetail("null"))
        assertNull(cleanStepDetail(" Null "))
        val noDetail = ActivityStep(StepKind.OTHER, detailText = cleanStepDetail(null))
        assertTrue(stepDetailLines(noDetail).isEmpty())
        val thoughtCountOnly = activitySteps(
            ChatMessage(id = "a4", role = "assistant", content = "Ответ", thinkingCount = 2),
        )
        assertEquals(1, thoughtCountOnly.size)
        assertTrue(stepDetailLines(thoughtCountOnly[0]).isEmpty())
        assertEquals("tool-call-1", ChatToolCall("tool-call-1", "custom_step", "done", "{}", "Готово").id)
    }

    @Test
    fun detailKeepsTextAroundIdsAndDoesNotMistakeNumbersForIds() {
        assertEquals("Длина файла 12345678901234567890 байт.", cleanStepDetail("Длина файла 12345678901234567890 байт."))
        assertEquals(
            "Собрал коммит 0123456789xyz. Подробнее: проверь лог.",
            cleanStepDetail("Собрал коммит 0123456789xyz. Подробнее: проверь лог."),
        )
        assertEquals(
            "Файл сохранён. Размер 13796530 байт. Время 1766400000000.",
            cleanStepDetail("Файл сохранён. Размер 13796530 байт. Время 1766400000000."),
        )
        val surgical = cleanStepDetail("Собрал коммит abcdef0123456789abcdef0123 и проверил сборку.")
        assertTrue(surgical != null && surgical.contains("Собрал коммит"))
        assertTrue(surgical != null && surgical.contains("проверил сборку"))
        assertFalse(surgical != null && surgical.contains("abcdef0123456789abcdef0123"))
        val session = cleanStepDetail("Сессия mvs_0123456789abcdef0123456789abcdef завершена, проверь список задач.")
        assertTrue(session != null && session.contains("завершена"))
        assertTrue(session != null && session.contains("проверь список задач"))
        assertFalse(session != null && session.contains("mvs_"))
        assertEquals("Вызов tools.bash нужно заменить на обычную команду.", cleanStepDetail("Вызов tools.bash нужно заменить на обычную команду."))
        assertEquals("OK", cleanStepDetail("OK"))
        assertEquals("ab", cleanStepDetail("ab"))
        assertEquals("Done.", cleanStepDetail("Done."))
    }


    @Test
    fun descriptionTenseFollowsStepStatusInBothLanguages() {
        assertEquals(ru.thepirate.bunny.R.string.step_read_present, descriptionResFor("Смотрю файлы", StepKind.READ, ActivityStatus.RUNNING))
        assertEquals(ru.thepirate.bunny.R.string.step_read_present, descriptionResFor("Looking through files", StepKind.READ, ActivityStatus.PENDING))
        assertEquals(ru.thepirate.bunny.R.string.step_read_done, descriptionResFor("Посмотрел файлы", StepKind.READ, ActivityStatus.DONE))
        assertEquals(ru.thepirate.bunny.R.string.step_read_done, descriptionResFor("Looked through files", StepKind.READ, ActivityStatus.FAILED))
        assertEquals(ru.thepirate.bunny.R.string.step_edit_present, descriptionResFor("Вношу правки", StepKind.EDIT, ActivityStatus.RUNNING))
        assertEquals(ru.thepirate.bunny.R.string.step_edit_done, descriptionResFor("Made changes", StepKind.EDIT, ActivityStatus.FAILED))
        assertTrue(descriptionFinished(ActivityStatus.FAILED))
        assertFalse(descriptionFinished(ActivityStatus.RUNNING))
    }

    @Test
    fun expandableWiringAndHonestEmptyString() {
        val all = entries()
        assertEquals("Подробностей нет", all["step_detail_none"])
        assertTrue(all.containsKey("step_detail_expand"))
        assertTrue(all.containsKey("step_detail_collapse"))
        assertTrue(all.containsKey("icon_name_chevron_down"))

        val summary = File(uiDir, "ActivitySummary.kt").readText()
        assertTrue(summary.contains("fun ActivityLine"))
        assertTrue(summary.contains("rememberSaveable(key)"))
        assertTrue(summary.contains("R.string.step_detail_none"))
        assertTrue(summary.contains("ChatIcons.ChevronDown"))
        assertTrue(summary.contains("ChatIcons.ChevronRight"))

        val conversation = File(uiDir, "ConversationScreen.kt").readText()
        assertTrue(conversation.contains("ActivityLines"))
        val wait = File(uiDir, "WaitCard.kt").readText()
        assertTrue(wait.contains("ActivityLine"))
        val icons = File(uiDir, "ChatIcons.kt").readText()
        assertTrue(icons.contains("ChevronDown"))
        val check = File(uiDir, "IconCheckScreen.kt").readText()
        assertTrue(check.contains("ActivityLines"))
        assertTrue(check.contains("ChevronDown"))
    }
}
