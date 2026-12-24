package ru.thepirate.bunny.ui

import android.content.Context
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import ru.thepirate.bunny.R
import ru.thepirate.bunny.ui.theme.BunnyTheme

/**
 * Steps block saveable state: changing the completion signature must reset expansion
 * before the live-sync effect runs, so a new completion class starts from its rule state.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class StepsKeyResetBehaviorTest {
    private val compose = createComposeRule()

    @get:Rule
    val rules: RuleChain = RuleChain.outerRule(RegisterComponentActivityRule()).around(compose)

    private fun step(status: ActivityStatus) = ActivityStep(
        kind = StepKind.READ,
        detail = "notes.txt",
        status = status,
        id = "s1",
    )

    private fun nodes(text: String): Int =
        compose.onAllNodesWithText(text).fetchSemanticsNodes().size

    private fun counts(expand: String, collapse: String): String =
        "expand=" + nodes(expand) + " collapse=" + nodes(collapse)

    @Test
    fun completionSignatureResetsSaveableStateBeforeLiveSync() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val expand = context.getString(R.string.steps_block_expand)
        val collapse = context.getString(R.string.steps_block_collapse)
        val steps = mutableStateOf(listOf(step(ActivityStatus.RUNNING)))
        compose.mainClock.autoAdvance = false
        compose.setContent {
            BunnyTheme(darkTheme = false) { StepsBlock(steps = steps.value, live = true) }
        }
        compose.mainClock.advanceTimeByFrame()
        compose.mainClock.advanceTimeBy(100L)
        assertTrue(collapse, nodes(collapse) == 1)
        steps.value = listOf(step(ActivityStatus.DONE))
        nodes(expand)
        compose.waitForIdle()
        compose.mainClock.advanceTimeByFrame()
        assertTrue("expanded before effect: " + counts(expand, collapse), nodes(expand) == 1)
        assertTrue("collapsed before effect: " + counts(expand, collapse), nodes(collapse) == 0)
        compose.mainClock.advanceTimeBy(100L)
        assertTrue("collapsed after effect: " + counts(expand, collapse), nodes(collapse) == 1)
        assertTrue("not expanded after effect: " + counts(expand, collapse), nodes(expand) == 0)
    }
}
