package ru.thepirate.bunny.ui

import android.content.Context
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import ru.thepirate.bunny.R
import ru.thepirate.bunny.ui.theme.BunnyTheme

/** Behavioral checks of the expandable step row and honest empty detail. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class StepRowBehaviorTest : RoboComposeTest() {
    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    @Test
    fun clickingStepRowExpandsAndCollapsesDetail() {
        val detail = "Read the notes file"
        compose.setContent {
            BunnyTheme(darkTheme = false) {
                ActivityLine(
                    step = ActivityStep(
                        kind = StepKind.READ,
                        detail = "notes.txt",
                        status = ActivityStatus.DONE,
                        id = "s1",
                        detailText = detail,
                    ),
                    key = "s1",
                )
            }
        }
        settle()
        compose.onNodeWithText(detail).assertDoesNotExist()
        compose.onNode(hasClickAction()).performClick()
        settle()
        compose.onNodeWithText(detail).assertExists()
        compose.onNode(hasClickAction()).performClick()
        settle()
        compose.onNodeWithText(detail).assertDoesNotExist()
    }

    @Test
    fun emptyStepDetailShowsHonestNoDetails() {
        compose.setContent {
            BunnyTheme(darkTheme = false) {
                ActivityLine(
                    step = ActivityStep(
                        kind = StepKind.OTHER,
                        status = ActivityStatus.DONE,
                        id = "s2",
                        detailText = null,
                    ),
                    key = "s2",
                )
            }
        }
        settle()
        val none = context.getString(R.string.step_detail_none)
        compose.onNodeWithText(none).assertDoesNotExist()
        compose.onNode(hasClickAction()).performClick()
        settle()
        compose.onNodeWithText(none).assertExists()
        compose.onNode(hasClickAction()).performClick()
        settle()
        compose.onNodeWithText(none).assertDoesNotExist()
    }
}
