package ru.thepirate.bunny.ui

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import ru.thepirate.bunny.R
import ru.thepirate.bunny.data.ReplyStats
import ru.thepirate.bunny.ui.theme.BunnyTheme

/** Рекорд мини-игры через настоящую композицию: нормализация старого значения, закрытие посреди раунда, победа. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w400dp-h1000dp-xhdpi")
class GameScoreTest {
    @get:Rule
    val host = composeHostRule()

    private fun stats() = ReplyStats.get(host.compose.activity)

    @Test
    fun startNormalizesOldBestInTheSameStore() {
        resetReplyStats()
        stats().recordBest(15)
        assertEquals(15, stats().bestScore())
        host.startGame(resetStats = false)
        assertEquals(
            "старый рекорд выше числа морковок приводится к пределу в том же хранилище",
            GameLevelGenerator.CARROT_COUNT,
            stats().bestScore(),
        )
        host.play(gameSolution())
        host.compose.onNodeWithText(host.text(R.string.chat_game_best, GameLevelGenerator.CARROT_COUNT)).assertExists()
    }

    @Test
    fun closingMidRoundKeepsCollectedCarrotsAsBest() {
        host.startGame()
        host.play(gameSolution().take(movesUntilCarrots(1)))
        assertEquals(0, stats().bestScore())
        host.closeGame()
        assertEquals(1, stats().bestScore())
    }

    @Test
    fun removingGameFromScreenKeepsCollectedCarrotsAsBest() {
        resetReplyStats()
        val shown = mutableStateOf(true)
        host.compose.mainClock.autoAdvance = false
        host.compose.setContent {
            BunnyTheme {
                if (shown.value) CarrotCatchGame(onClose = {}, modifier = Modifier, seed = GAME_SEED)
            }
        }
        host.compose.waitForIdle()
        host.settle()
        host.play(gameSolution().take(movesUntilCarrots(1)))
        assertEquals(0, stats().bestScore())
        host.compose.runOnIdle { shown.value = false }
        host.settle()
        assertEquals(1, stats().bestScore())
    }

    @Test
    fun winRecordsBestAndPlayAgainKeepsIt() {
        host.startGame()
        host.play(gameSolution())
        assertEquals(GameLevelGenerator.CARROT_COUNT, stats().bestScore())
        host.compose.onNodeWithText(host.text(R.string.chat_game_again)).performClick()
        host.settle()
        assertTrue(host.compose.onAllNodesWithTag(GAME_BOARD_TAG).fetchSemanticsNodes().isNotEmpty())
        host.closeGame()
        assertEquals("новый раунд без морковок не стирает рекорд", GameLevelGenerator.CARROT_COUNT, stats().bestScore())
    }
}