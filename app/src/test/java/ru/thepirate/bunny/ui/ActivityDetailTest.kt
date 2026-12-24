package ru.thepirate.bunny.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.thepirate.bunny.data.ChatMessage
import ru.thepirate.bunny.data.ChatToolCall

class ActivityDetailTest {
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
    fun stepCompletionRulesDriveCollapseAndToggle() {
        val done = listOf(ActivityStatus.DONE, ActivityStatus.DONE, ActivityStatus.DONE)
        assertTrue("все шаги завершены — блок свёрнут по умолчанию", stepsCollapsedByDefault(done))
        assertTrue(stepsAllCompleted(done))
        assertFalse("есть живой шаг — блок развёрнут живо", stepsCollapsedByDefault(listOf(ActivityStatus.DONE, ActivityStatus.RUNNING)))
        assertFalse(stepsCollapsedByDefault(listOf(ActivityStatus.PENDING)))
        assertTrue(stepIsLive(ActivityStatus.PENDING))
        assertTrue(stepIsLive(ActivityStatus.RUNNING))
        assertFalse(stepIsLive(ActivityStatus.DONE))
        assertFalse(stepIsLive(ActivityStatus.FAILED))
        assertTrue("FAILED тоже завершён для сворачивания", stepsCollapsedByDefault(listOf(ActivityStatus.FAILED)))
        assertTrue(nextStepsExpanded(false))
        assertFalse("повторное нажатие сворачивает", nextStepsExpanded(true))
        assertFalse(stepsBlockVisible(0))
        assertTrue(stepsBlockVisible(3))
        assertFalse("завершённые шаги свёрнуты по чистой функции", stepsBlockInitialExpanded(collapsedByDefault = true))
        assertTrue("живые шаги развёрнуты по чистой функции", stepsBlockInitialExpanded(collapsedByDefault = false))
    }
}
