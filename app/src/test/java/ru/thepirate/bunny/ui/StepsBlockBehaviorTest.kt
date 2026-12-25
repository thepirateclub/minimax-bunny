package ru.thepirate.bunny.ui

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import ru.thepirate.bunny.R
import ru.thepirate.bunny.ui.theme.BunnyTheme

/** Behavioral checks of the steps block: live flag, sync signature and toggle state. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class StepsBlockBehaviorTest : RoboComposeTest() {
    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    private fun step(id: String, status: ActivityStatus) = ActivityStep(
        kind = StepKind.READ,
        detail = "notes.txt",
        status = status,
        id = id,
    )

    private fun setSteps(steps: List<ActivityStep>, live: Boolean) {
        compose.setContent {
            BunnyTheme(darkTheme = false) { StepsBlock(steps = steps, live = live) }
        }
    }

    @Test
    fun completedStepsCollapseWhenMessageIsNotLive() {
        setSteps(listOf(step("s1", ActivityStatus.DONE)), live = false)
        settle()
        compose.onNodeWithText(context.getString(R.string.steps_block_expand)).assertExists()
        compose.onNodeWithText(context.getString(R.string.steps_block_collapse)).assertDoesNotExist()
    }

    @Test
    fun liveStepsStayExpandedWhileWorkIsRunning() {
        setSteps(listOf(step("s1", ActivityStatus.RUNNING)), live = true)
        settle()
        compose.onNodeWithText(context.getString(R.string.steps_block_collapse)).assertExists()
        compose.onNodeWithText(context.getString(R.string.steps_block_expand)).assertDoesNotExist()
    }

    @Test
    fun manualExpansionSurvivesAnotherCompletedStep() {
        val steps = mutableStateOf(listOf(step("s1", ActivityStatus.DONE)))
        compose.setContent {
            BunnyTheme(darkTheme = false) { StepsBlock(steps = steps.value, live = false) }
        }
        settle()
        compose.onNodeWithText(context.getString(R.string.steps_block_expand)).performClick()
        settle()
        compose.onNodeWithText(context.getString(R.string.steps_block_collapse)).assertExists()
        steps.value = listOf(step("s1", ActivityStatus.DONE), step("s2", ActivityStatus.DONE))
        settle()
        compose.onNodeWithText(context.getString(R.string.steps_block_collapse)).assertExists()
    }
}
