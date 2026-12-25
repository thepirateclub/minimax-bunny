package ru.thepirate.bunny.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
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
import ru.thepirate.bunny.data.ChatMessage
import ru.thepirate.bunny.data.ConversationState
import ru.thepirate.bunny.data.MessageOutcome
import ru.thepirate.bunny.ui.theme.BunnyTheme

/**
 * Хост пасхалки над полем ввода через настоящую композицию: предложение игры после 20 секунд ожидания,
 * открытие игры, закрытие игры и плашка «Ответ пришёл» после прихода ответа.
 * Состояние игры держит владелец хода (TurnOwnedGameHost), дедлайны плашки и паузы считаются по управляемым часам.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w400dp-h1000dp-xhdpi")
class ChatGameEasterEggTest {
    @get:Rule
    val host = composeHostRule()

    private fun waiting(nowMs: Long, elapsedMs: Long) = ConversationState(
        messages = listOf(
            ChatMessage(id = "u1", role = "user", content = "Plan a trip", timestampMs = nowMs - elapsedMs - 1_000),
            ChatMessage(
                id = "a1",
                role = "assistant",
                content = "Looking at the map",
                timestampMs = nowMs - elapsedMs,
                streaming = true,
            ),
        ),
        historyLoaded = true,
    )

    private fun answered() = ConversationState(
        messages = listOf(
            ChatMessage(id = "u1", role = "user", content = "Plan a trip"),
            ChatMessage(
                id = "a1",
                role = "assistant",
                content = "Here is the plan",
                streaming = false,
                outcome = MessageOutcome.DONE,
            ),
        ),
        historyLoaded = true,
    )

    private fun exists(resId: Int): Boolean =
        host.compose.onAllNodesWithText(host.text(resId)).fetchSemanticsNodes().isNotEmpty()

    private fun boards(): Int = host.compose.onAllNodesWithTag(GAME_BOARD_TAG).fetchSemanticsNodes().size

    private fun start(clock: FakeBunnyTimeSource, state: ConversationState): MutableState<ConversationState> {
        val holder = mutableStateOf(state)
        host.compose.mainClock.autoAdvance = true
        host.compose.setContent {
            CompositionLocalProvider(LocalBunnyTimeSource provides clock) {
                BunnyTheme {
                    TurnOwnedGameHost(chatKey = "k", state = holder.value)
                }
            }
        }
        host.compose.waitForIdle()
        return holder
    }

    private fun play() {
        host.compose.onNodeWithText(host.text(R.string.chat_game_play)).performClick()
        host.compose.waitForIdle()
    }

    @Test
    fun longWaitOffersGameAndPlayOpensIt() {
        val clock = FakeBunnyTimeSource(NOW_MS)
        start(clock, waiting(clock.nowMs(), 21_000))
        assertTrue("плашка предложения", exists(R.string.chat_game_offer_title))
        assertEquals("игры ещё нет", 0, boards())
        play()
        assertEquals("игра открыта", 1, boards())
        assertFalse("плашка предложения ушла", exists(R.string.chat_game_offer_title))
    }

    @Test
    fun answerArrivalClosesOpenGameAndShowsNotice() {
        val clock = FakeBunnyTimeSource(NOW_MS)
        val holder = start(clock, waiting(clock.nowMs(), 21_000))
        play()
        assertEquals(1, boards())
        host.compose.runOnIdle { holder.value = answered() }
        host.compose.waitForIdle()
        assertEquals("игра закрыта", 0, boards())
        assertTrue("плашка прихода", exists(R.string.chat_answer_arrived_title))
        assertTrue("плашка прихода", exists(R.string.chat_answer_arrived_text))
        clock.advanceBy(5_500)
        host.compose.mainClock.advanceTimeBy(5_500)
        host.compose.waitForIdle()
        assertFalse("плашка прихода гаснет через 5 секунд", exists(R.string.chat_answer_arrived_title))
    }

    @Test
    fun shortWaitShowsNoOfferAndAnswerWithoutGameShowsNoNotice() {
        val clock = FakeBunnyTimeSource(NOW_MS)
        val holder = start(clock, waiting(clock.nowMs(), 5_000))
        assertFalse("до 20 секунд предложения нет", exists(R.string.chat_game_offer_title))
        assertEquals(0, boards())
        host.compose.runOnIdle { holder.value = answered() }
        host.compose.waitForIdle()
        assertFalse("без открытой игры плашки нет", exists(R.string.chat_answer_arrived_title))
    }

    @Test
    fun closingGameDuringWaitKeepsOfferDismissedAndShowsNoNotice() {
        val clock = FakeBunnyTimeSource(NOW_MS)
        val holder = start(clock, waiting(clock.nowMs(), 21_000))
        play()
        host.compose.onNodeWithContentDescription(host.text(R.string.chat_game_close)).performClick()
        host.compose.waitForIdle()
        assertEquals("игра закрыта крестиком", 0, boards())
        assertFalse("предложение не повторяется в том же ожидании", exists(R.string.chat_game_offer_title))
        host.compose.runOnIdle { holder.value = answered() }
        host.compose.waitForIdle()
        assertFalse("игра была закрыта, плашки нет", exists(R.string.chat_answer_arrived_title))
    }

    private companion object {
        /** Начало отсчёта управляемых часов: от него отсчитываются 20 секунд ожидания и 5 секунд плашки. */
        const val NOW_MS = 1_700_000_000_000L
    }
}
