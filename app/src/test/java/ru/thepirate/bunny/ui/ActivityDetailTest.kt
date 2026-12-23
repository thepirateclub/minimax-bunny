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

        val summary = File(uiDir, "ActivitySummary.kt").readText() + File(uiDir, "StepsBlock.kt").readText() + File(uiDir, "StepLogic.kt").readText()
        assertTrue(summary.contains("fun ActivityLine"))
        assertTrue(summary.contains("rememberSaveable(key)"))
        assertTrue(summary.contains("R.string.step_detail_none"))
        assertTrue(summary.contains("ChatIcons.ChevronDown"))
        assertTrue(summary.contains("ChatIcons.ChevronRight"))

        val conversation = File(uiDir, "ConversationScreen.kt").readText()
        assertTrue("разговор использует общий сворачиваемый блок шагов", conversation.contains("StepsBlock"))
        assertFalse("разговор не показывает завершённые шаги постоянным списком", conversation.contains("ActivityLines(steps = steps"))
        val wait = File(uiDir, "WaitCard.kt").readText()
        assertTrue(wait.contains("ActivityLine"))
        val icons = File(uiDir, "ChatIcons.kt").readText()
        assertTrue(icons.contains("ChevronDown"))
        val check = File(uiDir, "IconCheckScreen.kt").readText()
        assertTrue(check.contains("ActivityLines"))
        assertTrue(check.contains("ChevronDown"))
    }

    @Test
    fun completedStepsCollapseToOneToggleRowAndExpandOnTap() {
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

        val summary = File(uiDir, "ActivitySummary.kt").readText() + File(uiDir, "StepsBlock.kt").readText() + File(uiDir, "StepLogic.kt").readText()
        assertTrue(summary.contains("fun StepsBlock("))
        assertTrue("live steps keep one sync key on a new done step", stepsSyncKey(listOf(ActivityStatus.DONE)) == stepsSyncKey(listOf(ActivityStatus.DONE, ActivityStatus.DONE)))
        assertFalse("sync key changes only when completion changes", stepsSyncKey(listOf(ActivityStatus.RUNNING)) == stepsSyncKey(listOf(ActivityStatus.DONE)))
        assertTrue(stepsVisibleOnStepsSync(live = true, collapsedByDefault = true))
        assertTrue(stepsVisibleOnStepsSync(live = true, collapsedByDefault = false))
        assertFalse(stepsVisibleOnStepsSync(live = false, collapsedByDefault = true))
        assertTrue(summary.contains("stepsCollapsedByDefault"))
        assertTrue(summary.contains("nextStepsExpanded(expanded)"))
        assertTrue(summary.contains("R.string.steps_block_expand"))
        assertTrue(summary.contains("R.string.steps_block_collapse"))
        val blockStart = summary.indexOf("fun StepsBlock(")
        val blockEnd = summary.indexOf("fun ActivityLine(", blockStart)
        val block = summary.substring(blockStart, blockEnd)
        assertTrue("блок показывает детали только когда развёрнут", block.contains("if (shownExpanded)"))
        assertTrue("внутри блока те же строки ActivityLine с ручным раскрытием", block.contains("ActivityLine(step = step, key = key, modifier = Modifier)"))
        assertFalse("строка внутри блока не раскрыта принудительно", block.contains("expanded = true"))
        assertFalse("строка внутри блока не сворачивает весь блок", block.contains("onExpandedChange"))
        assertTrue("ключ rememberSaveable блока основан на чистой сигнатуре шагов", block.contains("rememberSaveable(stepsSyncKey(steps.map { it.status }))"))
        assertFalse("блок не сбрасывает раскрытие по первому шагу и размеру", block.contains("rememberSaveable(steps.firstOrNull()"))
        assertFalse("блок не сбрасывает раскрытие по размеру списка", block.contains("steps.size) {"))
        assertTrue("live синхронизирует видимое состояние блока", block.contains("LaunchedEffect(live, stepsSyncKey(steps.map { it.status }))"))
        assertTrue("блок синхронизируется по чистой сигнатуре шагов", block.contains("stepsVisibleOnStepsSync(live, collapsedByDefault)"))
        assertTrue("показанное состояние одно на заголовок и тело", block.contains("val shownExpanded = expanded"))
        assertFalse("нет принудительного внешнего expanded Boolean", block.contains("expanded: Boolean? = null"))
        assertFalse("видимое состояние не подменяется внешним аргументом", block.contains("expanded ?:"))
        assertTrue("заголовок пишет то же видимое состояние, что читает тело", block.contains("expanded = nextStepsExpanded(expanded)"))
        assertTrue("StepsBlock синхронизирует видимое состояние через чистую функцию", block.contains("stepsVisibleOnStepsSync(live, collapsedByDefault)"))
        assertTrue("начальное состояние завершённого блока свёрнуто, не развёрнуто", block.contains("mutableStateOf(stepsBlockInitialExpanded(collapsedByDefault))"))
        assertFalse("завершённые шаги свёрнуты по чистой функции", stepsBlockInitialExpanded(collapsedByDefault = true))
        assertTrue("живые шаги развёрнуты по чистой функции", stepsBlockInitialExpanded(collapsedByDefault = false))
        assertFalse("нет принудительного разворачивания завершённых шагов", block.contains("mutableStateOf(true)"))
        assertTrue("live разворачивает блок при старте работы и сворачивает по завершённым шагам", block.contains("stepsVisibleOnStepsSync(live, collapsedByDefault)"))
        assertTrue("во время live блок виден развёрнутым", stepsVisibleOnSync(live = true, collapsedByDefault = true))
        assertTrue("во время live с живыми шагами блок виден развёрнутым", stepsVisibleOnSync(live = true, collapsedByDefault = false))
        assertFalse("после завершения блок виден свёрнутым", stepsVisibleOnSync(live = false, collapsedByDefault = true))
        assertTrue("ручное раскрытие после завершения меняет видимое состояние", nextStepsExpanded(stepsVisibleOnSync(live = false, collapsedByDefault = true)))
        assertFalse("ручное сворачивание во время live меняет видимое состояние", nextStepsExpanded(stepsVisibleOnSync(live = true, collapsedByDefault = false)))
        assertTrue("заголовок блока кликабелен", block.contains("clickable(role = Role.Button)"))

        val conversation = File(uiDir, "ConversationScreen.kt").readText()
        assertTrue(conversation.contains("StepsBlock(steps = steps"))
        assertTrue("разговор передаёт живой режим блока из streaming сообщения", conversation.contains("live = message.streaming"))
        assertFalse("разговор не передаёт принудительный expanded в StepsBlock", conversation.contains("expanded = message.streaming"))
        val wait = File(uiDir, "WaitCard.kt").readText()
        assertTrue("живой список во время работы остаётся в карточке ожидания", wait.contains("ActivityLine(step = step"))
        assertTrue("карточка ожидания строит презентацию по тикающему времени", wait.contains("waitCardUi(turnUi, liveNowMs, standaloneGamePanel)"))
        assertTrue("карточка использует общий тикер", wait.contains("nowOverrideMs ?: rememberTickingNowMs()"))
        assertFalse("карточка не принимает замороженный offerSuppressed", wait.contains("offerSuppressed: Boolean"))
        assertTrue("пауза в карточке истекает по дедлайну", offerSuppressedAt(nowMs = 60_000L, noticeUntilMs = 0L, pauseUntilMs = 60_000L) == false)
        val lineFile = File(uiDir, "StepsBlock.kt").readText()
        assertFalse("у ActivityLine нет внешнего expanded", lineFile.contains("expanded: Boolean?"))
        assertFalse("у ActivityLine нет внешнего onExpandedChange", lineFile.contains("onExpandedChange"))
        assertFalse("ActivityLine не подмешивает внешний expanded", lineFile.contains("expanded ?:"))
        val activityLineMethods = Class.forName("ru.thepirate.bunny.ui.StepsBlockKt").methods.filter { it.name == "ActivityLine" }
        val lineMethod = activityLineMethods.minByOrNull { it.parameterCount } ?: error("ActivityLine method not found")
        assertEquals("у ActivityLine ровно одна сигнатура без перегрузок", 1, activityLineMethods.size)
        assertEquals("ActivityLine принимает только шаг, ключ, модификатор и служебные параметры composable", 6, lineMethod.parameterCount)
        assertFalse("у ActivityLine нет внешнего Boolean", lineMethod.parameterTypes.any { it == java.lang.Boolean.TYPE })
        assertFalse("у ActivityLine нет внешнего callback раскрытия", lineMethod.parameterTypes.any { it.name.startsWith("kotlin.jvm.functions.Function") })
    }
}
