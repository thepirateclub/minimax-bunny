package ru.thepirate.bunny.ui

import androidx.compose.ui.test.onAllNodesWithContentDescription
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import ru.thepirate.bunny.R
import ru.thepirate.bunny.ui.theme.BunnyTheme

/**
 * Объекты на настоящем поле: каждый тип клетки рисуется своим тайлом, грядка остаётся под морковкой
 * и после сбора, мишень нарисована закрытой до сбора всех морковок и открытой после.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w400dp-h1000dp-xhdpi")
class GameBoardObjectsTest {
    @get:Rule
    val host = composeHostRule()

    private fun render(round: GameRound) {
        host.compose.mainClock.autoAdvance = false
        host.compose.setContent {
            BunnyTheme {
                GameContent(
                    round = round,
                    onMove = {},
                    onClose = {},
                    onAgain = {},
                    swipeEnabled = false,
                )
            }
        }
        host.compose.waitForIdle()
        host.settle()
    }

    private fun count(resId: Int): Int =
        host.compose.onAllNodesWithContentDescription(host.text(resId)).fetchSemanticsNodes().size

    @Test
    fun everyObjectTypeIsDrawnOnTheBoard() {
        val level = levelOf(
            0, 0,
            Triple(1, 0, GameCell.STONE),
            Triple(2, 0, GameCell.FENCE),
            Triple(3, 0, GameCell.GRASS),
            Triple(4, 0, GameCell.PIT),
            Triple(5, 0, GameCell.ARROW_RIGHT),
            Triple(6, 0, GameCell.GOAL),
            Triple(0, 1, GameCell.CARROT),
        )
        render(GameRound(level = level, x = 0, y = 0))
        assertEquals("камень", 1, count(R.string.chat_game_place_stone))
        assertEquals("забор", 1, count(R.string.chat_game_place_fence))
        assertEquals("куст", 1, count(R.string.chat_game_place_hedge))
        assertEquals("яма", 1, count(R.string.chat_game_place_pit))
        assertEquals("плита со стрелкой", 1, count(R.string.chat_game_place_arrow))
        assertEquals("закрытая мишень", 1, count(R.string.chat_game_place_goal_locked))
        assertEquals("грядка", 1, count(R.string.chat_game_place_bed))
        assertEquals("морковка на грядке", 1, count(R.string.chat_game_place_carrot))
        assertEquals("герой", 1, count(R.string.chat_game_place_hero))
    }

    @Test
    fun bedStaysAfterCarrotIsCollected() {
        val level = levelOf(0, 0, Triple(1, 0, GameCell.CARROT))
        render(GameRules.move(GameRound(level = level, x = 0, y = 0), GameDir.RIGHT))
        assertEquals("грядка остаётся на месте", 1, count(R.string.chat_game_place_bed))
        assertEquals("морковка снята", 0, count(R.string.chat_game_place_carrot))
    }

    @Test
    fun targetIsDrawnLockedBeforeCarrots() {
        val level = levelOf(0, 0, Triple(1, 0, GameCell.CARROT), Triple(2, 0, GameCell.GOAL))
        render(GameRound(level = level, x = 0, y = 0))
        assertEquals("закрытая мишень", 1, count(R.string.chat_game_place_goal_locked))
        assertEquals("открытой мишени нет", 0, count(R.string.chat_game_place_goal_open))
    }

    @Test
    fun targetIsDrawnOpenAfterAllCarrots() {
        val level = levelOf(0, 0, Triple(1, 0, GameCell.CARROT), Triple(2, 0, GameCell.GOAL))
        render(GameRules.move(GameRound(level = level, x = 0, y = 0), GameDir.RIGHT))
        assertEquals("закрытой мишени нет", 0, count(R.string.chat_game_place_goal_locked))
        assertEquals("открытая мишень", 1, count(R.string.chat_game_place_goal_open))
    }
}
