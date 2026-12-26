package ru.thepirate.bunny.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.onAllNodesWithText
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import ru.thepirate.bunny.R
import ru.thepirate.bunny.ui.theme.BunnyTheme

/**
 * Подсказки о новых элементах на настоящем экране игры: упёрся в ворота, шлагбаум или яму - видно почему,
 * взял ключ, нажал рычаг или шагнул в норку - видно, что произошло. Обычный шаг подсказку снимает.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w400dp-h1000dp-xhdpi")
class GameHintsTest {
    @get:Rule
    val host = composeHostRule()

    private fun start(level: GameLevelGenerator.Level, x: Int, y: Int) {
        host.compose.mainClock.autoAdvance = false
        host.compose.setContent {
            BunnyTheme {
                var round by remember { mutableStateOf(roundAt(level, x, y)) }
                GameContent(
                    round = round,
                    onMove = { dir -> round = GameRules.move(round, dir) },
                    onClose = {},
                    onAgain = {},
                    swipeEnabled = false,
                )
            }
        }
        host.compose.waitForIdle()
        host.settle()
    }

    private fun shown(resId: Int): Boolean =
        host.compose.onAllNodesWithText(host.text(resId)).fetchSemanticsNodes().isNotEmpty()

    @Test
    fun blockedStepsAndEventsShowTheirHints() {
        val level = levelOf(
            0, 0,
            Triple(1, 0, GameCell.GATE),
            Triple(0, 1, GameCell.KEY),
            Triple(0, 2, GameCell.LEVER),
            Triple(0, 3, GameCell.BRIDGE_PIT),
            Triple(0, 4, GameCell.HOLE),
            Triple(0, 5, GameCell.HOLE),
            Triple(6, 5, GameCell.GOAL),
        )
        start(level, 0, 0)
        assertFalse("до шага подсказки нет", shown(R.string.chat_game_hint_gate_locked))
        host.tapPad(GameDir.RIGHT)
        assertTrue("упёрся в ворота", shown(R.string.chat_game_hint_gate_locked))
        host.tapPad(GameDir.DOWN)
        assertTrue("взял ключ", shown(R.string.chat_game_hint_key_taken))
        assertFalse("прежняя подсказка снята", shown(R.string.chat_game_hint_gate_locked))
        host.tapPad(GameDir.DOWN)
        assertTrue("нажал рычаг", shown(R.string.chat_game_hint_bridge_open))
        host.tapPad(GameDir.DOWN)
        assertFalse("шаг по мосту подсказки не даёт", shown(R.string.chat_game_hint_bridge_open))
        host.tapPad(GameDir.DOWN)
        assertTrue("шаг в норку", shown(R.string.chat_game_hint_teleport))
    }

    @Test
    fun barrierShowsHintOnBothBlockedWays() {
        val level = levelOf(0, 1, Triple(1, 1, GameCell.BARRIER_RIGHT), Triple(6, 5, GameCell.GOAL))
        start(level, 0, 1)
        host.tapPad(GameDir.RIGHT)
        assertFalse("вход по направлению подсказки не даёт", shown(R.string.chat_game_hint_barrier))
        host.tapPad(GameDir.LEFT)
        assertTrue("обратно через шлагбаум нельзя", shown(R.string.chat_game_hint_barrier))
    }

    @Test
    fun pitShowsHintUntilBridgeIsDown() {
        val level = levelOf(0, 0, Triple(1, 0, GameCell.BRIDGE_PIT), Triple(0, 1, GameCell.LEVER), Triple(6, 5, GameCell.GOAL))
        start(level, 0, 0)
        host.tapPad(GameDir.RIGHT)
        assertTrue("яма без моста", shown(R.string.chat_game_hint_bridge_up))
        host.tapPad(GameDir.DOWN)
        host.tapPad(GameDir.UP)
        host.tapPad(GameDir.RIGHT)
        assertFalse("по мосту шаг проходит", shown(R.string.chat_game_hint_bridge_up))
    }
}
