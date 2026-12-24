package ru.thepirate.bunny.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import ru.thepirate.bunny.ui.theme.BunnyTheme

/**
 * Витрина морковки на экране проверки иконок: шесть образцов от 16 до 96 dp,
 * светлая и тёмная тема, ни одного эмодзи в видимом тексте.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w400dp-h1000dp-xhdpi")
class CarrotIconTest {
    @get:Rule
    val host = composeHostRule()

    private fun renderIconCheck(darkTheme: Boolean) {
        host.compose.mainClock.autoAdvance = false
        host.compose.setContent {
            BunnyTheme(darkTheme = darkTheme) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    IconCheckScreen()
                }
            }
        }
        host.compose.mainClock.advanceTimeBy(100)
    }

    private fun assertCarrotShowcase() {
        assertEquals(
            "на витрине шесть образцов морковки: 16, 24, 32, 48, 64 и 96 dp",
            6,
            host.compose.onAllNodesWithTag(CARROT_SAMPLE_TAG).fetchSemanticsNodes().size,
        )
        listOf("16 dp", "24 dp", "32 dp", "48 dp", "64 dp", "96 dp").forEach { label ->
            assertEquals(
                "образец «" + label + "»",
                1,
                host.compose.onAllNodesWithText(label).fetchSemanticsNodes().size,
            )
        }
        assertEquals(
            "в видимом тексте нет эмодзи-морковки",
            0,
            host.compose.onAllNodes(
                SemanticsMatcher("visible text with carrot emoji") { node ->
                    node.config.getOrNull(SemanticsProperties.Text)
                        ?.any { it.text.contains("\uD83E\uDD55") } == true
                },
            ).fetchSemanticsNodes().size,
        )
    }

    @Test
    fun iconCheckShowsCartoonCarrotInLightTheme() {
        renderIconCheck(darkTheme = false)
        assertCarrotShowcase()
    }

    @Test
    fun iconCheckShowsCartoonCarrotInDarkTheme() {
        renderIconCheck(darkTheme = true)
        assertCarrotShowcase()
    }
}
