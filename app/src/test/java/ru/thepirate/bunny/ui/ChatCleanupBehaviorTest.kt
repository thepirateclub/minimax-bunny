package ru.thepirate.bunny.ui

import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.LocalSaveableStateRegistry
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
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

    private fun setChatContent(content: @androidx.compose.runtime.Composable () -> Unit) {
        compose.setContent { BunnyTheme(darkTheme = false) { content() } }
    }

    private fun chatScreen(chat: FakeChatUiController, key: (() -> String)) {
        compose.setContent {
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
        val chat = FakeChatUiController()
        chat.conversations["a"] = ConversationState(
            messages = listOf(
                ChatMessage(id = "u1", role = "user", content = "hello"),
                assistantStreaming("Partial", System.currentTimeMillis() - 25_000L),
            ),
        )
        chat.conversations["b"] = ConversationState()
        var key by mutableStateOf("a")
        chatScreen(chat) { key }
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
        val state = ConversationState(
            messages = listOf(assistantStreaming("Partial answer", System.currentTimeMillis() - 25_000L)),
        )
        setChatContent { ChatGameEasterEgg(chatKey = "c", state = state, enabled = true) }
        settle()
        compose.onNodeWithText(context.getString(R.string.chat_game_offer_title)).assertExists()
    }

    @Test
    fun waitStartedAtResetsAfterWaitingEnds() {
        val state = mutableStateOf(ConversationState(sending = true))
        setChatContent { ChatGameEasterEgg(chatKey = "c", state = state.value, enabled = true) }
        compose.waitForIdle()
        state.value = ConversationState(messages = listOf(ChatMessage("u1", "user", "hello")))
        compose.waitForIdle()
        Thread.sleep(20_500L)
        state.value = ConversationState(messages = listOf(assistantStreaming("Partial", null)))
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(700L)
        settle()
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
        val turnUi = mutableStateOf(TurnUi())
        val state = ConversationState(messages = listOf(ChatMessage("u1", "user", "hello")))
        setChatContent {
            ChatGameEasterEgg(chatKey = "c", state = state, enabled = true, turnUi = turnUi.value)
        }
        settle()
        val deadline = System.currentTimeMillis() + 3_000L
        turnUi.value = TurnUi(noticeUntilMs = deadline)
        settle()
        val arrived = context.getString(R.string.chat_answer_arrived_title)
        compose.onNodeWithText(arrived).assertExists()
        val remaining = deadline - System.currentTimeMillis() + 150L
        if (remaining > 0L) Thread.sleep(remaining)
        compose.mainClock.advanceTimeBy(1_200L)
        compose.waitForIdle()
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
    fun answerArrivalClosesGameShowsNoticeAndSavesBest() {
        val registry = CapturingSaveableRegistry()
        val chat = FakeChatUiController()
        chat.conversations["c"] = ConversationState(
            messages = listOf(
                ChatMessage(id = "u1", role = "user", content = "hello"),
                assistantStreaming("Partial", System.currentTimeMillis() - 25_000L),
            ),
        )
        compose.setContent {
            BunnyTheme(darkTheme = false) {
                CompositionLocalProvider(LocalSaveableStateRegistry provides registry) {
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
        val level = savedGameLevel(registry)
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
        compose.onNodeWithText(
            context.getString(R.string.chat_game_carrots, 1, level.carrotTotal),
        ).assertExists()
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

    private fun savedGameLevel(registry: CapturingSaveableRegistry): GameLevelGenerator.Level {
        val cellCount = GameLevelGenerator.COLS * GameLevelGenerator.ROWS
        val expectedSize = 11 + cellCount
        val round = registry.performSave().values
            .mapNotNull { entry ->
                when (val raw = entry.firstOrNull()) {
                    is List<*> -> raw
                    is androidx.compose.runtime.State<*> -> raw.value as? List<*>
                    else -> null
                }
            }
            .firstOrNull { list ->
                list.size >= expectedSize &&
                    list.all { it is Int } &&
                    list[10] == cellCount
            }
            ?: error("game round not found in saveable state")
        val cells = (11 until expectedSize).map { index ->
            GameCell.entries[round[index] as Int]
        }
        return GameLevelGenerator.Level(cells = cells, startX = round[0] as Int, startY = round[1] as Int)
    }
}
