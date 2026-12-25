package ru.thepirate.bunny.ui

import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import ru.thepirate.bunny.R
import ru.thepirate.bunny.data.ChatMessage
import ru.thepirate.bunny.data.ChatToolCall
import ru.thepirate.bunny.data.ConversationState
import ru.thepirate.bunny.data.MessageOutcome
import ru.thepirate.bunny.data.ReplyStats
import ru.thepirate.bunny.ui.theme.BunnyTheme

/**
 * Behavioral checks of the chat cleanup wiring, rendered by real composables on Robolectric.
 * Every check drives the public composable and observes UI state or callbacks, never source text.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ChatCleanupBehaviorTest : RoboComposeTest() {
    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    @Before
    fun resetReplyStats() {
        ReplyStats.resetForTests(context)
    }

    private fun setChatContent(content: @androidx.compose.runtime.Composable () -> Unit) {
        compose.setContent { BunnyTheme(darkTheme = false) { content() } }
    }

    private fun setClockContent(clock: FakeBunnyTimeSource, content: @androidx.compose.runtime.Composable () -> Unit) {
        compose.setContent {
            CompositionLocalProvider(LocalBunnyTimeSource provides clock) {
                BunnyTheme(darkTheme = false) { content() }
            }
        }
    }

    private fun chatScreen(chat: FakeChatUiController, clock: FakeBunnyTimeSource? = null, key: () -> String) {
        compose.setContent {
            val screen: @androidx.compose.runtime.Composable () -> Unit = {
                BunnyTheme(darkTheme = false) {
                    ConversationScreen(
                        chat = chat,
                        loggedIn = true,
                        chatKey = key(),
                        sessionId = null,
                        onNewChat = null,
                        onSessionExpired = {},
                    )
                }
            }
            if (clock == null) {
                screen()
            } else {
                CompositionLocalProvider(LocalBunnyTimeSource provides clock) { screen() }
            }
        }
    }

    private fun advanceClock(clock: FakeBunnyTimeSource, deltaMs: Long) {
        clock.advanceBy(deltaMs)
        compose.mainClock.advanceTimeBy(600L)
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(400L)
        compose.waitForIdle()
    }

    private fun assistantStreaming(content: String, timestampMs: Long?) = ChatMessage(
        id = "a1",
        role = "assistant",
        content = content,
        streaming = true,
        timestampMs = timestampMs,
    )

    private fun toolCallMessage(streaming: Boolean, content: String) = ChatMessage(
        id = "a1",
        role = "assistant",
        content = content,
        streaming = streaming,
        outcome = if (streaming) null else MessageOutcome.NO_ANSWER,
        toolCalls = listOf(ChatToolCall("t1", "read", "done", "{\"file_path\":\"notes.txt\"}")),
    )

    @Test
    fun switchingChatResetsTurnStateAndClosesOpenGame() {
        val clock = FakeBunnyTimeSource(1_000_000L)
        val chat = FakeChatUiController()
        chat.conversations["a"] = ConversationState(
            messages = listOf(
                ChatMessage(id = "u1", role = "user", content = "hello"),
                assistantStreaming("Partial", clock.nowMs() - 25_000L),
            ),
        )
        chat.conversations["b"] = ConversationState()
        var key by mutableStateOf("a")
        chatScreen(chat, clock) { key }
        settle()
        compose.onNodeWithText(context.getString(R.string.chat_game_play)).assertExists().performClick()
        settle()
        val gameTitle = context.getString(R.string.chat_game_title)
        compose.onNodeWithText(gameTitle).assertExists()
        key = "b"
        settle()
        compose.onNodeWithText(gameTitle).assertDoesNotExist()
        compose.onNodeWithText(context.getString(R.string.chat_game_offer_title)).assertDoesNotExist()
    }

    // Продукт передаёт в StepsBlock live = message.streaming:
    // завершённый пустой ответ не живой, а потоковый ответ с текстом живой.
    @Test
    fun completedAssistantWithEmptyTextKeepsStepsCollapsed() {
        val chat = FakeChatUiController()
        chat.conversations["c"] = ConversationState(messages = listOf(toolCallMessage(streaming = false, content = "")))
        chatScreen(chat) { "c" }
        settle()
        compose.onNodeWithText(context.getString(R.string.steps_block_expand)).assertExists()
        compose.onNodeWithText(context.getString(R.string.steps_block_collapse)).assertDoesNotExist()
    }

    @Test
    fun streamingAssistantWithTextKeepsStepsExpanded() {
        val chat = FakeChatUiController()
        chat.conversations["c"] = ConversationState(messages = listOf(toolCallMessage(streaming = true, content = "Partial")))
        chatScreen(chat) { "c" }
        settle()
        compose.onNodeWithText(context.getString(R.string.steps_block_collapse)).assertExists()
        compose.onNodeWithText(context.getString(R.string.steps_block_expand)).assertDoesNotExist()
    }

    @Test
    fun waitOfferUsesStreamingMessageTimestamp() {
        val clock = FakeBunnyTimeSource(1_000_000L)
        val state = ConversationState(
            messages = listOf(assistantStreaming("Partial answer", clock.nowMs() - 25_000L)),
        )
        setClockContent(clock) { ChatGameEasterEgg(chatKey = "c", state = state, enabled = true) }
        settle()
        compose.onNodeWithText(context.getString(R.string.chat_game_offer_title)).assertExists()
    }

    @Test
    fun waitStartedAtResetsAfterWaitingEnds() {
        val clock = FakeBunnyTimeSource(1_000_000L)
        val state = mutableStateOf(ConversationState(sending = true))
        setClockContent(clock) { ChatGameEasterEgg(chatKey = "c", state = state.value, enabled = true) }
        compose.waitForIdle()
        state.value = ConversationState(messages = listOf(ChatMessage("u1", "user", "hello")))
        compose.waitForIdle()
        clock.advanceBy(20_500L)
        state.value = ConversationState(messages = listOf(assistantStreaming("Partial", null)))
        compose.waitForIdle()
        advanceClock(clock, 0L)
        compose.onNodeWithText(context.getString(R.string.chat_game_offer_title)).assertDoesNotExist()
    }

    @Test
    fun idleActivitySignatureClosesIdleGameWhenDraftChanges() {
        val calls = mutableListOf<Pair<Boolean, Boolean>>()
        val state = mutableStateOf(ConversationState(messages = listOf(ChatMessage("u1", "user", "hello"))))
        setChatContent {
            ChatGameEasterEgg(
                chatKey = "c",
                state = state.value,
                enabled = true,
                turnUi = TurnUi(gameOpen = true, gameInWait = false),
                onGameOpenChange = { open, inWait -> calls += open to inWait },
            )
        }
        settle()
        calls.clear()
        state.value = state.value.copy(draft = "typing")
        settle()
        assertEquals("draft activity must re-run idle effect and close idle game", listOf(false to false), calls)
    }

    @Test
    fun hostNoticeFollowsTickingTime() {
        val clock = FakeBunnyTimeSource(1_000_000L)
        val turnUi = mutableStateOf(TurnUi())
        val state = ConversationState(messages = listOf(ChatMessage("u1", "user", "hello")))
        setClockContent(clock) {
            ChatGameEasterEgg(chatKey = "c", state = state, enabled = true, turnUi = turnUi.value)
        }
        settle()
        val deadline = clock.nowMs() + 3_000L
        turnUi.value = TurnUi(noticeUntilMs = deadline)
        settle()
        val arrived = context.getString(R.string.chat_answer_arrived_title)
        compose.onNodeWithText(arrived).assertExists()
        advanceClock(clock, 3_001L)
        compose.onNodeWithText(arrived).assertDoesNotExist()
    }

    @Test
    fun hostShowsNoticeOwnedByTurnUi() {
        val state = ConversationState(messages = listOf(ChatMessage("u1", "user", "hello")))
        setChatContent {
            ChatGameEasterEgg(
                chatKey = "c",
                state = state,
                enabled = true,
                turnUi = TurnUi(noticeUntilMs = Long.MAX_VALUE),
            )
        }
        settle()
        compose.onNodeWithText(context.getString(R.string.chat_answer_arrived_title)).assertExists()
    }

    @Test
    fun waitCardOfferAppearsAtTwentySecondsWithoutStartedText() {
        val clock = FakeBunnyTimeSource(1_000_000L)
        val chat = FakeChatUiController()
        chat.conversations["c"] = ConversationState(
            messages = listOf(assistantStreaming("", clock.nowMs())),
        )
        chatScreen(chat, clock) { "c" }
        settle()
        val offer = context.getString(R.string.chat_game_offer_title)
        compose.onNodeWithText(offer).assertDoesNotExist()
        advanceClock(clock, 19_000L)
        compose.onNodeWithText(offer).assertDoesNotExist()
        advanceClock(clock, 1_000L)
        compose.onNodeWithText(offer).assertExists()
    }

    @Test
    fun idleOfferAppearsAfterFortyFiveSecondsOfQuietChat() {
        val clock = FakeBunnyTimeSource(1_000_000L)
        val chat = FakeChatUiController()
        chat.conversations["c"] = ConversationState(messages = listOf(ChatMessage("u1", "user", "hello")))
        chatScreen(chat, clock) { "c" }
        settle()
        val idle = context.getString(R.string.chat_game_idle_title)
        compose.onNodeWithText(idle).assertDoesNotExist()
        advanceClock(clock, 44_000L)
        compose.onNodeWithText(idle).assertDoesNotExist()
        advanceClock(clock, 1_000L)
        compose.onNodeWithText(idle).assertExists()
    }

    @Test
    @Config(qualifiers = "w400dp-h1000dp-xhdpi")
    fun answerArrivalClosesGameShowsNoticeAndSavesBest() {
        assertEquals("record must be reset before the test", 0, ReplyStats.get(context).bestScore())
        val clock = FakeBunnyTimeSource(1_000_000L)
        var observedLevel: GameLevelGenerator.Level? = null
        val chat = FakeChatUiController()
        chat.conversations["c"] = ConversationState(
            messages = listOf(
                ChatMessage(id = "u1", role = "user", content = "hello"),
                assistantStreaming("Partial", clock.nowMs() - 25_000L),
            ),
        )
        compose.setContent {
            CompositionLocalProvider(
                LocalBunnyTimeSource provides clock,
                LocalGameLevelObserver provides { level: GameLevelGenerator.Level -> observedLevel = level },
            ) {
                BunnyTheme(darkTheme = false) {
                    ConversationScreen(
                        chat = chat,
                        loggedIn = true,
                        chatKey = "c",
                        sessionId = null,
                        onNewChat = null,
                        onSessionExpired = {},
                    )
                }
            }
        }
        settle()
        compose.onNodeWithText(context.getString(R.string.chat_game_play)).assertExists().performClick()
        settle()
        compose.onNodeWithText(context.getString(R.string.chat_game_title)).assertExists()
        val level = observedLevel ?: error("CarrotCatchGame must report started level")
        val solution = GameSolver.shortestSolution(level) ?: error("generated level must be solvable")
        var simulated = GameRound(level = level, x = level.startX, y = level.startY)
        val prefix = mutableListOf<GameDir>()
        for (dir in solution) {
            simulated = GameRules.move(simulated, dir)
            prefix += dir
            if (simulated.carrotsGot >= 1) break
        }
        assertEquals("prefix must collect a carrot", 1, simulated.carrotsGot)
        val labels = mapOf(
            GameDir.UP to R.string.chat_game_up,
            GameDir.DOWN to R.string.chat_game_down,
            GameDir.LEFT to R.string.chat_game_left,
            GameDir.RIGHT to R.string.chat_game_right,
        )
        prefix.forEach { dir ->
            compose.onNodeWithContentDescription(context.getString(labels.getValue(dir))).performClick()
            compose.waitForIdle()
        }
        // Счётчик морковок в новой шапке игры стоит и в шапке, и в панели цели: проверяем, что он показывает 1.
        val counter = context.getString(R.string.chat_game_carrots, 1, level.carrotTotal)
        assertTrue(
            "счётчик морковок должен показать 1 из " + level.carrotTotal,
            compose.onAllNodesWithText(counter).fetchSemanticsNodes().isNotEmpty(),
        )
        val before = chat.conversations.getValue("c")
        chat.conversations["c"] = before.copy(
            sending = false,
            messages = before.messages.map {
                if (it.id == "a1") {
                    it.copy(content = "All done", streaming = false, outcome = MessageOutcome.DONE, durationMs = 5_000L)
                } else {
                    it
                }
            },
        )
        settle(1_200L)
        compose.onNodeWithText(context.getString(R.string.chat_game_title)).assertDoesNotExist()
        compose.onNodeWithText(context.getString(R.string.chat_answer_arrived_title)).assertExists()
        assertEquals("closing the game on answer must save the record", 1, ReplyStats.get(context).bestScore())
    }
}
