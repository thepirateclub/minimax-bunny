package ru.thepirate.bunny.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import ru.thepirate.bunny.R
import ru.thepirate.bunny.ui.theme.BunnyTheme

/** Экран проверки иконок: все секции и витрина игры с превью поля и экрана победы. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w400dp-h1000dp-xhdpi")
class IconCheckScreenTest {
    @get:Rule
    val host = composeHostRule()

    private fun start() {
        host.compose.mainClock.autoAdvance = true
        host.compose.setContent { BunnyTheme { IconCheckScreen() } }
        host.compose.waitForIdle()
    }

    private fun count(resId: Int): Int =
        host.compose.onAllNodesWithText(host.text(resId)).fetchSemanticsNodes().size

    @Test
    fun iconCheckShowsEverySectionAndTheGameShowcase() {
        start()
        listOf(
            R.string.icon_check_hint,
            R.string.icon_check_section_carrot,
            R.string.icon_check_section_menu,
            R.string.icon_check_section_actions,
            R.string.icon_check_section_activity,
            R.string.icon_check_section_sizes,
            R.string.icon_check_section_game,
            R.string.icon_check_section_states,
            R.string.icon_name_lock,
            R.string.icon_name_help,
            R.string.icon_check_game_icon_title,
            R.string.icon_check_game_hero_title,
            R.string.icon_check_game_hero_note,
            R.string.icon_check_game_tiles_title,
            R.string.icon_check_game_carrot_title,
            R.string.icon_check_game_preview_start,
            R.string.icon_check_game_preview_open,
            R.string.icon_check_game_preview_won,
            R.string.icon_check_empty_title,
            R.string.icon_check_error_text,
            R.string.icon_check_inline_error,
            R.string.icon_check_demo_wait,
        ).forEach { resId ->
            assertTrue("нет строки «" + host.text(resId) + "»", count(resId) > 0)
        }
        assertEquals(
            "превью поля: сбор и открытая мишень",
            2,
            host.compose.onAllNodesWithTag(GAME_BOARD_TAG).fetchSemanticsNodes().size,
        )
        assertEquals("экран победы в превью", 1, count(R.string.chat_game_won_title))
        assertEquals("экран победы в превью", 1, count(R.string.chat_game_won_subtitle))
        assertEquals("экран победы в превью", 1, count(R.string.chat_game_again))
    }

    @Test
    fun previewBoardLetsTheScreenScroll() {
        start()
        val board = host.compose.onAllNodesWithTag(GAME_BOARD_TAG)[0]
        board.performScrollTo()
        host.compose.waitForIdle()
        val before = board.fetchSemanticsNode().boundsInRoot.top
        board.performTouchInput {
            swipe(Offset(center.x, center.y), Offset(center.x, center.y - 300f), 300L)
        }
        host.compose.waitForIdle()
        val after = board.fetchSemanticsNode().boundsInRoot.top
        assertTrue(
            "прокрутка экрана должна проходить по превью поля: до " + before + ", после " + after,
            after < before - 100f,
        )
    }
}