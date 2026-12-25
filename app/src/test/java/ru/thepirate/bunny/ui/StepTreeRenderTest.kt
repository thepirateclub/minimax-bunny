package ru.thepirate.bunny.ui

import android.content.Context
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import ru.thepirate.bunny.R
import ru.thepirate.bunny.ui.theme.BunnyTheme

/** Отрисовка блока шагов деревом: отступы уровней, раскрытие содержания и тёмная тема. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h800dp-xhdpi")
class StepTreeRenderTest : RoboComposeTest() {
    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    private val density: Float
        get() = context.resources.displayMetrics.density

    private fun leftDp(text: String): Float =
        compose.onNodeWithText(text, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.left / density

    private fun heightDp(text: String): Float =
        compose.onNodeWithText(text, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.height / density

    private fun widthPx(text: String): Float =
        compose.onNodeWithText(text, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.width

    private fun sampleSteps(): List<ActivityStep> = listOf(
        ActivityStep(
            kind = StepKind.READ,
            detail = "notes.txt",
            status = ActivityStatus.DONE,
            id = "s1",
            detailText = "First detail line\nSecond detail line",
        ),
        ActivityStep(
            kind = StepKind.COMMAND,
            status = ActivityStatus.DONE,
            id = "s2",
            detailText = null,
        ),
        ActivityStep(
            kind = StepKind.EDIT,
            detail = "TreeView.kt",
            status = ActivityStatus.DONE,
            id = "s3",
            children = listOf(
                ActivityStep(
                    kind = StepKind.READ,
                    detail = "nested.txt",
                    status = ActivityStatus.DONE,
                    id = "c1",
                    detailText = "Nested detail",
                ),
            ),
        ),
    )

    private fun showBlock(darkTheme: Boolean, steps: List<ActivityStep> = sampleSteps()) {
        compose.setContent {
            BunnyTheme(darkTheme = darkTheme) { StepsBlock(steps = steps, live = false) }
        }
        settle()
        compose.onNodeWithText(context.getString(R.string.steps_block_expand)).performClick()
        settle()
    }

    @Test
    fun expandedBlockShowsStepsAndDetailsOnIndentedBranches() {
        showBlock(darkTheme = false)
        compose.onNodeWithText(context.getString(R.string.steps_block_collapse)).assertExists()
        val rootLeft = leftDp(context.getString(R.string.steps_block_collapse))
        val readLabel = context.getString(R.string.step_read_file_done, "notes.txt")
        val commandLabel = context.getString(R.string.step_command_done)
        val editLabel = context.getString(R.string.step_edit_file_done, "TreeView.kt")
        val nestedLabel = context.getString(R.string.step_read_file_done, "nested.txt")
        val stepLeft = leftDp(readLabel)
        assertTrue("шаг на ветке правее корня: step=" + stepLeft + " root=" + rootLeft, stepLeft > rootLeft)
        assertTrue(
            "шаги одного уровня на одной колонке",
            kotlin.math.abs(stepLeft - leftDp(editLabel)) < 0.5f,
        )
        assertTrue(
            "вложенный шаг уходит вглубь",
            leftDp(nestedLabel) > leftDp(editLabel) + 10f,
        )
        assertTrue("подпись команды видна", leftDp(commandLabel) >= stepLeft)
        val detail = "First detail line"
        compose.onNodeWithText(detail).assertDoesNotExist()
        compose.onNodeWithText(readLabel).performClick()
        settle()
        compose.onNodeWithText(detail).assertExists()
        assertTrue("раскрытое содержание глубже шага", leftDp(detail) > stepLeft + 10f)
        compose.onNodeWithText(readLabel).performClick()
        settle()
        compose.onNodeWithText(detail).assertDoesNotExist()
    }

    @Test
    fun expandedStepWithoutDetailShowsHonestChildOnDeeperLevel() {
        showBlock(darkTheme = true, steps = listOf(
            ActivityStep(kind = StepKind.OTHER, status = ActivityStatus.DONE, id = "s1"),
            ActivityStep(kind = StepKind.READ, detail = "x.txt", status = ActivityStatus.DONE, id = "s2"),
        ))
        val label = context.getString(R.string.step_other_done)
        val secondLabel = context.getString(R.string.step_read_file_done, "x.txt")
        val none = context.getString(R.string.step_detail_none)
        compose.onNodeWithText(none).assertDoesNotExist()
        compose.onNodeWithText(label).performClick()
        settle()
        compose.onNodeWithText(none).assertExists()
        assertTrue("строка «Подробностей нет» глубже шага", leftDp(none) > leftDp(secondLabel) + 10f)
    }

    @Test
    fun longStepLabelWrapsInsideItsTreeColumn() {
        val longDetail = "a very long file name that should wrap inside the step column without running under the branch line marker.png"
        showBlock(darkTheme = false, steps = listOf(
            ActivityStep(kind = StepKind.READ, detail = longDetail, status = ActivityStatus.DONE, id = "s1"),
            ActivityStep(kind = StepKind.COMMAND, status = ActivityStatus.DONE, id = "s2"),
        ))
        val label = context.getString(R.string.step_read_file_done, longDetail)
        val singleLine = heightDp(context.getString(R.string.step_command_done))
        assertTrue("длинная подпись переносится на несколько строк: h=" + heightDp(label) + " single=" + singleLine, heightDp(label) > singleLine + 8f)
        assertTrue("текст не вылезает за ширину блока", widthPx(label) <= 360f * density)
        assertTrue("текст начинается правее ствола", leftDp(label) > 20f)
    }
}
