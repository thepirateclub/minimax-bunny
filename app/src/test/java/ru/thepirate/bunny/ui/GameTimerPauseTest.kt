package ru.thepirate.bunny.ui

import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import ru.thepirate.bunny.R

/**
 * Пауза таймера мини-игры через настоящую композицию CarrotCatchGame.
 * Тест идёт по реальному экрану: открывает окно правил кнопкой панели цели, двигает игровое время
 * на виртуальных часах и сверяет таймер в шапке. Победа достигается решением уровня по кнопкам стрелок.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w400dp-h1000dp-xhdpi")
class GameTimerPauseTest {
    @get:Rule
    val host = composeHostRule()

    private val rulesLines = listOf(
        R.string.chat_game_rule_move,
        R.string.chat_game_rule_collect,
        R.string.chat_game_rule_block,
        R.string.chat_game_rule_arrow,
        R.string.chat_game_rule_target,
    )

    private fun assertRulesDialog(expectedOpen: Boolean) {
        rulesLines.forEach { line ->
            if (expectedOpen) {
                host.compose.onNodeWithText(host.text(line)).assertExists()
            } else {
                host.compose.onNodeWithText(host.text(line)).assertDoesNotExist()
            }
        }
        if (expectedOpen) {
            assertTrue(
                "заголовок окна правил",
                host.compose.onAllNodesWithText(host.text(R.string.chat_game_rules_title))
                    .fetchSemanticsNodes().isNotEmpty(),
            )
            host.compose.onNodeWithText(host.text(R.string.chat_game_rules_got_it)).assertExists()
        } else {
            host.compose.onNodeWithText(host.text(R.string.chat_game_rules_got_it)).assertDoesNotExist()
        }
    }

    @Test
    fun rulesDialogPausesTimerAndClosingResumesIt() {
        host.startGame()
        assertEquals("до начала таймер стоит на нуле", 0, host.timerSeconds())

        host.advance(3_500)
        assertEquals("без окна правил таймер идёт", 3, host.timerSeconds())

        host.openRules()
        assertRulesDialog(expectedOpen = true)
        host.advance(10_000)
        assertEquals("на открытом окне правил таймер не идёт", 3, host.timerSeconds())

        host.closeRules()
        assertRulesDialog(expectedOpen = false)
        host.advance(2_500)
        assertEquals("после закрытия окна таймер идёт дальше", 5, host.timerSeconds())
    }

    @Test
    fun timerStopsAfterWin() {
        host.startGame()
        host.advance(2_500)
        assertEquals("до победы таймер идёт", 2, host.timerSeconds())

        host.play(gameSolution())
        host.compose.onNodeWithText(host.text(R.string.chat_game_won_title)).assertExists()
        val atWin = host.timerSeconds()
        host.advance(10_000)
        assertEquals("после победы таймер не идёт", atWin, host.timerSeconds())
    }
}