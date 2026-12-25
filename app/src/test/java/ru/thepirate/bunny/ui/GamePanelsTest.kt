package ru.thepirate.bunny.ui

import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import ru.thepirate.bunny.R

/**
 * Панели мини-игры через настоящую композицию CarrotCatchGame: подсказка на экране, окно правил и экран победы.
 * Тест идёт по публичной игре и видимым строкам, поэтому переименование композаблов, вынос вызовов
 * и констант в другие файлы набор не роняют, а удаление панели или всегда ложное условие роняют.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w400dp-h1000dp-xhdpi")
class GamePanelsTest {
    @get:Rule
    val host = composeHostRule()

    private fun count(resId: Int, vararg args: Any): Int =
        host.compose.onAllNodesWithText(host.text(resId, *args)).fetchSemanticsNodes().size

    private fun exists(resId: Int, vararg args: Any): Boolean = count(resId, *args) > 0

    private fun boards(): Int = host.compose.onAllNodesWithTag(GAME_BOARD_TAG).fetchSemanticsNodes().size

    private fun pads(): Int = GameDir.entries.count {
        host.compose.onAllNodesWithContentDescription(host.padLabel(it)).fetchSemanticsNodes().isNotEmpty()
    }

    private fun assertHintPanel(carrotsLeft: Int) {
        assertTrue("цель на экране", exists(R.string.chat_game_goal_title))
        assertTrue("подсказка про управление", exists(R.string.chat_game_goal_hint))
        assertTrue("сколько осталось", exists(R.string.chat_game_carrots_left, carrotsLeft))
        assertTrue("кнопка правил", exists(R.string.chat_game_rules_show))
    }

    private fun assertRulesClosed() {
        RULE_LINES.forEach { assertFalse(host.text(it), exists(it)) }
        assertFalse("кнопки Got it нет", exists(R.string.chat_game_rules_got_it))
    }

    private fun assertRulesOpen() {
        RULE_LINES.forEach { assertTrue(host.text(it), exists(it)) }
        assertTrue("кнопка Got it", exists(R.string.chat_game_rules_got_it))
        assertTrue("заголовок окна правил", exists(R.string.chat_game_rules_title))
    }

    private fun assertNoWinPanel() {
        assertFalse("экрана победы нет", exists(R.string.chat_game_won_title))
        assertFalse("экрана победы нет", exists(R.string.chat_game_won_subtitle))
        assertFalse("экрана победы нет", exists(R.string.chat_game_again))
        assertFalse("экрана победы нет", exists(R.string.chat_game_won_carrots))
        assertFalse("экрана победы нет", exists(R.string.chat_game_won_time))
    }

    private fun assertWinPanel() {
        listOf(
            R.string.chat_game_won_title,
            R.string.chat_game_won_subtitle,
            R.string.chat_game_won_carrots,
            R.string.chat_game_won_time,
            R.string.chat_game_again,
            R.string.chat_game_close,
        ).forEach { assertTrue(host.text(it), exists(it)) }
        assertTrue("рекорд на экране победы", exists(R.string.chat_game_best, GameLevelGenerator.CARROT_COUNT))
        assertFalse("подсказки нет", exists(R.string.chat_game_goal_title))
        assertFalse("подсказки нет", exists(R.string.chat_game_goal_hint))
    }

    @Test
    fun playingShowsHintBoardAndPadWithoutRulesOrWinPanels() {
        host.startGame()
        assertHintPanel(carrotsLeft = GameLevelGenerator.CARROT_COUNT)
        assertEquals("поле игры", 1, boards())
        assertEquals("четыре кнопки стрелок", 4, pads())
        assertRulesClosed()
        assertNoWinPanel()
    }

    @Test
    fun rulesDialogAppearsOnlyAfterHowToPlayAndClosesOnGotIt() {
        host.startGame()
        assertRulesClosed()
        host.openRules()
        assertRulesOpen()
        assertEquals("поле остаётся под окном", 1, boards())
        host.closeRules()
        assertRulesClosed()
    }

    @Test
    fun hintCountsDownAsCarrotsAreCollected() {
        host.startGame()
        host.play(gameSolution().take(movesUntilCarrots(2)))
        assertHintPanel(carrotsLeft = GameLevelGenerator.CARROT_COUNT - 2)
        assertFalse(
            "прежнее число не показывается",
            exists(R.string.chat_game_carrots_left, GameLevelGenerator.CARROT_COUNT),
        )
        assertTrue("счётчик в шапке", exists(R.string.chat_game_carrots, 2, GameLevelGenerator.CARROT_COUNT))
        assertEquals("поле на месте", 1, boards())
        assertEquals("стрелки на месте", 4, pads())
        assertNoWinPanel()
    }

    @Test
    fun winPanelReplacesHintBoardAndPadAndRulesCannotOpen() {
        host.startGame()
        host.play(gameSolution())
        assertWinPanel()
        assertEquals("поле убрано", 0, boards())
        assertEquals("стрелки убраны", 0, pads())
        assertEquals("кнопки правил нет", 0, count(R.string.chat_game_rules_show))
        assertRulesClosed()
    }

    @Test
    fun playAgainStartsNewRoundWithHintPanel() {
        host.startGame()
        host.play(gameSolution())
        assertWinPanel()
        host.compose.onNodeWithText(host.text(R.string.chat_game_again)).performClick()
        host.settle()
        assertHintPanel(carrotsLeft = GameLevelGenerator.CARROT_COUNT)
        assertEquals("поле нового раунда", 1, boards())
        assertEquals("стрелки нового раунда", 4, pads())
        assertTrue("счётчик нового раунда", exists(R.string.chat_game_carrots, 0, GameLevelGenerator.CARROT_COUNT))
        assertNoWinPanel()
    }

    private companion object {
        val RULE_LINES = listOf(
            R.string.chat_game_rule_move,
            R.string.chat_game_rule_collect,
            R.string.chat_game_rule_block,
            R.string.chat_game_rule_win,
        )
    }
}
