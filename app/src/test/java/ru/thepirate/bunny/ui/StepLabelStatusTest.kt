package ru.thepirate.bunny.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.thepirate.bunny.R
import java.io.File

/**
 * Подписи шагов без description и detail (путь ActivityLine -> stepLabel):
 * время подписи выводится только из статуса шага в обеих локалях.
 * PENDING и RUNNING получают форму настоящего времени, DONE и FAILED -
 * завершённую форму. Возврат веток к старому параметру present ломает
 * bare-шаги: идущий OTHER/READ/COMMAND показывал бы готовую подпись.
 */
class StepLabelStatusTest {
    private val moduleDir = listOf(File("."), File("app"))
        .firstOrNull { File(it, "src/main/res/values/strings.xml").isFile }
        ?: error("module directory with strings.xml not found")
    private val enFile = File(moduleDir, "src/main/res/values/strings.xml")
    private val ruFile = File(moduleDir, "src/main/res/values-ru/strings.xml")
    private val summaryFile = File(moduleDir, "src/main/java/ru/thepirate/bunny/ui/ActivitySummary.kt")

    private fun entries(file: File): Map<String, String> {
        val result = mutableMapOf<String, String>()
        for (line in file.readLines()) {
            val nameAt = line.indexOf("name=\"")
            if (nameAt < 0) continue
            val nameStart = nameAt + 6
            val nameEnd = line.indexOf('"', nameStart)
            val valueStart = line.indexOf('>', nameEnd) + 1
            val valueEnd = line.indexOf("</string>", valueStart)
            if (nameEnd < 0 || valueStart <= 0 || valueEnd < 0) continue
            result[line.substring(nameStart, nameEnd)] = line.substring(valueStart, valueEnd)
        }
        return result
    }

    private fun bare(kind: StepKind, status: ActivityStatus): ActivityStep =
        ActivityStep(kind = kind, detail = null, status = status)

    @Test
    fun bareOtherStepFollowsStatusInBothLocales() {
        val en = entries(enFile)
        val ru = entries(ruFile)
        assertEquals("Working on a step", en["step_other_present"])
        assertEquals("Completed a step", en["step_other_done"])
        assertEquals("Выполняю шаг", ru["step_other_present"])
        assertEquals("Выполнил шаг", ru["step_other_done"])
        for (status in listOf(ActivityStatus.PENDING, ActivityStatus.RUNNING)) {
            assertEquals(R.string.step_other_present, stepLabelRes(bare(StepKind.OTHER, status)))
        }
        for (status in listOf(ActivityStatus.DONE, ActivityStatus.FAILED)) {
            assertEquals(R.string.step_other_done, stepLabelRes(bare(StepKind.OTHER, status)))
        }
    }

    @Test
    fun bareStepsOfOtherKindsFollowStatusInBothLocales() {
        val en = entries(enFile)
        val ru = entries(ruFile)
        assertEquals("Running a command", en["step_command_present"])
        assertEquals("Ran a command", en["step_command_done"])
        assertEquals("Запускаю команду", ru["step_command_present"])
        assertEquals("Выполнил команду", ru["step_command_done"])
        assertEquals("Looking through files", en["step_read_present"])
        assertEquals("Looked through files", en["step_read_done"])
        assertEquals("Смотрю файлы", ru["step_read_present"])
        assertEquals("Посмотрел файлы", ru["step_read_done"])
        assertEquals("Thinking about the task…", en["step_thought_present"])
        assertEquals("Thought about the task", en["step_thought_done"])
        assertEquals("Думаю над задачей…", ru["step_thought_present"])
        assertEquals("Подумал над задачей", ru["step_thought_done"])
        for (status in listOf(ActivityStatus.PENDING, ActivityStatus.RUNNING)) {
            assertEquals(R.string.step_command_present, stepLabelRes(bare(StepKind.COMMAND, status)))
            assertEquals(R.string.step_read_present, stepLabelRes(bare(StepKind.READ, status)))
            assertEquals(R.string.step_thought_present, stepLabelRes(bare(StepKind.THOUGHT, status)))
        }
        for (status in listOf(ActivityStatus.DONE, ActivityStatus.FAILED)) {
            assertEquals(R.string.step_command_done, stepLabelRes(bare(StepKind.COMMAND, status)))
            assertEquals(R.string.step_read_done, stepLabelRes(bare(StepKind.READ, status)))
            assertEquals(R.string.step_thought_done, stepLabelRes(bare(StepKind.THOUGHT, status)))
        }
    }

    @Test
    fun detailAndFileStepsFollowStatusInBothLocales() {
        val en = entries(enFile)
        val ru = entries(ruFile)
        assertEquals("Reading %1\$s", en["step_read_file_present"])
        assertEquals("Read %1\$s", en["step_read_file_done"])
        assertEquals("Читаю файл %1\$s", ru["step_read_file_present"])
        assertEquals("Прочитал файл %1\$s", ru["step_read_file_done"])
        assertEquals("Editing %1\$s", en["step_edit_file_present"])
        assertEquals("Edited %1\$s", en["step_edit_file_done"])
        assertEquals("Меняю файл %1\$s", ru["step_edit_file_present"])
        assertEquals("Изменил файл %1\$s", ru["step_edit_file_done"])
        // Generic detail branch: detail present, kind without a file template.
        assertEquals(R.string.step_command_present, stepLabelRes(ActivityStep(StepKind.COMMAND, detail = "check build", status = ActivityStatus.PENDING)))
        assertEquals(R.string.step_command_present, stepLabelRes(ActivityStep(StepKind.COMMAND, detail = "check build", status = ActivityStatus.RUNNING)))
        assertEquals(R.string.step_command_done, stepLabelRes(ActivityStep(StepKind.COMMAND, detail = "check build", status = ActivityStatus.DONE)))
        assertEquals(R.string.step_command_done, stepLabelRes(ActivityStep(StepKind.COMMAND, detail = "check build", status = ActivityStatus.FAILED)))
        // File branch for READ/EDIT kinds.
        assertEquals(R.string.step_read_file_present, stepLabelRes(ActivityStep(StepKind.READ, detail = "MainActivity.kt", status = ActivityStatus.PENDING)))
        assertEquals(R.string.step_read_file_present, stepLabelRes(ActivityStep(StepKind.READ, detail = "MainActivity.kt", status = ActivityStatus.RUNNING)))
        assertEquals(R.string.step_read_file_done, stepLabelRes(ActivityStep(StepKind.READ, detail = "MainActivity.kt", status = ActivityStatus.DONE)))
        assertEquals(R.string.step_read_file_done, stepLabelRes(ActivityStep(StepKind.READ, detail = "MainActivity.kt", status = ActivityStatus.FAILED)))
        assertEquals(R.string.step_edit_file_present, stepLabelRes(ActivityStep(StepKind.EDIT, detail = "MainActivity.kt", status = ActivityStatus.RUNNING)))
        assertEquals(R.string.step_edit_file_done, stepLabelRes(ActivityStep(StepKind.EDIT, detail = "MainActivity.kt", status = ActivityStatus.FAILED)))
    }

    @Test
    fun resolvedDescriptionStillWinsOverKindFallback() {
        for (status in ActivityStatus.entries) {
            assertEquals(
                R.string.step_read_done,
                stepLabelRes(ActivityStep(StepKind.COMMAND, detail = null, status = status, descriptionRes = R.string.step_read_done)),
            )
        }
    }

    @Test
    fun activityLinePathHasNoPresentOverride() {
        val summary = summaryFile.readText() + File(moduleDir, "src/main/java/ru/thepirate/bunny/ui/StepsBlock.kt").readText() + File(moduleDir, "src/main/java/ru/thepirate/bunny/ui/StepLogic.kt").readText()
        val lineStart = summary.indexOf("fun ActivityLine(")
        val lineEnd = summary.indexOf("fun stepFor", lineStart)
        assertTrue(lineStart >= 0 && lineEnd > lineStart)
        val lineSegment = summary.substring(lineStart, lineEnd)
        assertTrue(lineSegment.contains("stepLabel(step)"))
        assertFalse(lineSegment.contains("present"))
        val waitStart = summary.indexOf("fun waitStageTitle")
        val waitEnd = summary.indexOf("fun stepLabelRes", waitStart)
        assertTrue(waitStart >= 0 && waitEnd > waitStart)
        val waitSegment = summary.substring(waitStart, waitEnd)
        assertTrue(waitSegment.contains("stepLabel(it)"))
        assertFalse(waitSegment.contains("present"))
        val labelStart = summary.indexOf("fun stepLabel(step")
        val labelEnd = summary.indexOf("fun ActivityLines", labelStart)
        assertTrue(labelStart >= 0 && labelEnd > labelStart)
        val labelSegment = summary.substring(labelStart, labelEnd)
        assertTrue(labelSegment.contains("stepLabelRes(step)"))
        assertFalse(labelSegment.contains("present"))
        val resStart = summary.indexOf("fun stepLabelRes")
        val resEnd = summary.indexOf("fun stepLabel(step", resStart)
        assertTrue(resStart >= 0 && resEnd > resStart)
        val resSegment = summary.substring(resStart, resEnd)
        assertTrue(resSegment.contains("descriptionFinished"))
        assertFalse(resSegment.contains("if (present)"))
        assertFalse(resSegment.contains("present ||"))
        assertFalse(resSegment.contains("present:"))
    }
}
