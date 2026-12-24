package ru.thepirate.bunny.data

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class RcChatControllerBehaviorTest {
    private lateinit var context: Context
    private lateinit var api: FakeRcApi
    private lateinit var owner: BunnyController
    private lateinit var chat: RcChatController

    private val key = "mvs_main"
    private val binding = RcDeviceBinding(21L, "Workstation", "windows", online = true)

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        api = FakeRcApi()
        owner = loggedInBunnyController(context, api)
        chat = RcChatController(context.applicationContext, owner, api)
    }

    private fun seedLoadedConversation() {
        chat.conversations[key] = ConversationState(
            sessionId = key,
            historyLoaded = true,
            messages = listOf(
                chatMessage("u1", "user", "Old question", 1_000L),
                chatMessage("a1", "assistant", "Old answer", 2_000L),
            ),
        )
    }

    private fun pcMeta(running: Boolean, updatedAtMs: Long = 5_000L) = RcPcSession(
        sessionId = key,
        title = "Main",
        updatedAtMs = updatedAtMs,
        running = running,
        isMain = true,
        statusType = if (running) 1 else 0,
        statusMessage = if (running) "running" else null,
    )

    @Test
    fun openingConversationStartsSyncThroughRealControllerAndGateway() {
        seedLoadedConversation()
        api.bindingsHandler = { listOf(binding) }
        api.sessionHandler = { pcMeta(running = true) }
        api.messagesHandler = { _, _ ->
            CloudPage(
                listOf(
                    cloudMessage("u1", "user", "Old question", 1_000L),
                    cloudMessage("a1", "assistant", "Old answer", 2_000L),
                    cloudMessage("a2", "assistant", "Arrived while away", 4_000L),
                ),
                null,
                false,
            )
        }

        chat.setConversationVisible(key)
        idleMainLooper()

        assertEquals(listOf(key), api.sessionCalls)
        assertTrue("sync fetches history page", api.messageCalls.any { it.sessionId == key })
        val state = chat.conversations.getValue(key)
        assertEquals(listOf("u1", "a1", "a2"), state.messages.map { it.id })
        assertTrue("dialog status is refreshed on open", state.remoteRunning)
        assertEquals(1, state.remoteStatusType)
        assertEquals("running", state.remoteStatusMessage)
        assertEquals(5_000L, state.remoteUpdatedAtMs)

        chat.clearConversationVisible(key)
    }

    @Test
    fun closingConversationCancelsInFlightSyncAndStopsUpdates() {
        seedLoadedConversation()
        api.bindingsHandler = { listOf(binding) }
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<RcPcSession?>()
        api.sessionHandler = {
            started.complete(Unit)
            release.await()
        }

        chat.setConversationVisible(key)
        assertTrue("sync requested dialog metadata on open", started.isCompleted)
        chat.clearConversationVisible(key)

        release.complete(pcMeta(running = true))
        idleMainLooper()
        advanceMainLooper(6)

        assertFalse(
            "hidden dialog must not apply metadata fetched after close",
            chat.conversations.getValue(key).remoteRunning,
        )
        assertEquals("closed dialog is not polled again", 1, api.sessionCalls.size)
        assertTrue("closed dialog does not fetch history after close", api.messageCalls.isEmpty())
    }

    @Test
    fun ensureConversationLoadedRequestsSyncWhenLoopIsInactive() {
        seedLoadedConversation()
        api.bindingsHandler = { listOf(binding) }
        var calls = 0
        api.sessionHandler = {
            calls++
            if (calls == 1) throw CancellationException("first sync cancelled")
            pcMeta(running = true)
        }
        api.messagesHandler = { _, _ ->
            CloudPage(
                listOf(
                    cloudMessage("u1", "user", "Old question", 1_000L),
                    cloudMessage("a1", "assistant", "Old answer", 2_000L),
                    cloudMessage("a2", "assistant", "Recovered", 4_000L),
                ),
                null,
                false,
            )
        }

        chat.setConversationVisible(key)
        idleMainLooper()
        assertEquals("first sync attempt happened", 1, api.sessionCalls.size)
        assertFalse(chat.conversations.getValue(key).remoteRunning)

        chat.ensureConversationLoaded(key, key)
        idleMainLooper()

        assertEquals("ensureConversationLoaded restarts sync", 2, api.sessionCalls.size)
        val state = chat.conversations.getValue(key)
        assertTrue(state.remoteRunning)
        assertEquals("a2", state.messages.last().id)

        chat.clearConversationVisible(key)
    }

    @Test
    fun ensureConversationLoadedLoadsHistoryWhenConversationIsMissing() {
        api.bindingsHandler = { listOf(binding) }
        api.messagesHandler = { sessionId, before ->
            assertEquals(key, sessionId)
            assertEquals("first history request has no cursor", null, before)
            CloudPage(
                listOf(
                    cloudMessage("u1", "user", "Question", 1_000L),
                    cloudMessage("a1", "assistant", "Answer", 2_000L),
                ),
                null,
                false,
            )
        }

        chat.ensureConversationLoaded(key, key)
        idleMainLooper()

        assertTrue("history request went through the controller", api.messageCalls.isNotEmpty())
        val state = chat.conversations.getValue(key)
        assertTrue(state.historyLoaded)
        assertEquals(listOf("u1", "a1"), state.messages.map { it.id })
    }

    @Test
    fun resetCancelsInFlightSyncAndClearsConversations() {
        seedLoadedConversation()
        api.bindingsHandler = { listOf(binding) }
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<RcPcSession?>()
        api.sessionHandler = {
            started.complete(Unit)
            release.await()
        }

        chat.setConversationVisible(key)
        assertTrue(started.isCompleted)
        chat.reset()

        release.complete(pcMeta(running = true))
        idleMainLooper()
        advanceMainLooper(6)

        assertTrue("reset clears conversations", chat.conversations.isEmpty())
        assertEquals("reset stops the sync loop", 1, api.sessionCalls.size)
        assertTrue("reset cancels pending history fetch", api.messageCalls.isEmpty())
    }

    @Test
    fun repeatDoesNotStartSendForCompletedAnswer() {
        chat.conversations[key] = ConversationState(
            sessionId = key,
            historyLoaded = true,
            messages = listOf(
                chatMessage("u1", "user", "Question", 1_000L),
                chatMessage("a1", "assistant", "Completed answer", 2_000L),
            ),
        )

        chat.repeat(key, "a1")
        idleMainLooper()

        assertEquals("completed answer is not repeated", 0, api.sendStreamCalls)
        assertFalse(chat.conversations.getValue(key).sending)
    }

    @Test
    fun repeatDoesNotStartSendForCompletedAnswerEvenWhenSendWouldSucceed() {
        chat.conversations[key] = ConversationState(
            sessionId = key,
            historyLoaded = true,
            messages = listOf(
                chatMessage("u1", "user", "Question", 1_000L),
                chatMessage("a1", "assistant", "Completed answer", 2_000L),
            ),
        )
        api.bindingsHandler = { listOf(binding) }
        api.sendStreamHandler = {
            flowOf(StreamEvent.TextDelta("Repeated answer", "a2"), StreamEvent.Done)
        }

        chat.repeat(key, "a1")
        idleMainLooper()

        assertEquals("completed answer is not sent again", 0, api.sendStreamCalls)
        assertTrue("no send call at all", api.sendCalls.isEmpty())
        val state = chat.conversations.getValue(key)
        assertFalse("send is not started", state.sending)
        assertEquals(
            "completed answer stays in the conversation",
            listOf("u1" to "Question", "a1" to "Completed answer"),
            state.messages.map { it.id to it.content },
        )
        assertEquals(MessageOutcome.DONE, state.messages.last().outcome)
    }

    @Test
    fun sendMessageStartsSendFlowAndShowsQuestionInConversation() {
        seedLoadedConversation()
        api.bindingsHandler = { listOf(binding) }
        api.sendStreamHandler = {
            flowOf(StreamEvent.TextDelta("Answer from the PC", "a2"), StreamEvent.Done)
        }
        chat.updateDraft(key, "New question")

        chat.sendMessage(key)
        idleMainLooper()

        assertEquals("sending starts the PC stream once", 1, api.sendStreamCalls)
        assertEquals(listOf(FakeRcApi.SendCall(key, "New question")), api.sendCalls)
        val state = chat.conversations.getValue(key)
        assertEquals("", state.draft)
        assertEquals(
            "question appears in the conversation before the answer",
            listOf(
                "Old question" to "user",
                "Old answer" to "assistant",
                "New question" to "user",
                "Answer from the PC" to "assistant",
            ),
            state.messages.map { it.content to it.role },
        )
        val answer = state.messages.last()
        assertEquals(MessageOutcome.DONE, answer.outcome)
        assertFalse(answer.streaming)
        assertFalse("send is settled", state.sending)
        assertNull(state.sendError)
    }

    @Test
    fun repeatStartsNewSendForFailedAnswer() {
        chat.conversations[key] = ConversationState(
            sessionId = key,
            historyLoaded = true,
            messages = listOf(
                chatMessage("u1", "user", "Question", 1_000L),
                ChatMessage("a1", "assistant", "", timestampMs = 2_000L, outcome = MessageOutcome.FAILED),
            ),
        )
        api.bindingsHandler = { listOf(binding) }
        api.sendStreamHandler = {
            flowOf(StreamEvent.TextDelta("Repeated answer", "a2"), StreamEvent.Done)
        }

        chat.repeat(key, "a1")
        idleMainLooper()

        assertEquals("failed answer is sent again", 1, api.sendStreamCalls)
        assertEquals(listOf(FakeRcApi.SendCall(key, "Question")), api.sendCalls)
        val state = chat.conversations.getValue(key)
        assertEquals(
            "question is kept once",
            listOf("u1"),
            state.messages.filter { it.role == "user" }.map { it.id },
        )
        val answer = state.messages.last()
        assertEquals("assistant", answer.role)
        assertEquals("Repeated answer", answer.content)
        assertEquals(MessageOutcome.DONE, answer.outcome)
        assertFalse(state.sending)
        assertNull(state.sendError)
    }

    @Test
    fun repeatStartsNewSendForStoppedAnswer() {
        chat.conversations[key] = ConversationState(
            sessionId = key,
            historyLoaded = true,
            messages = listOf(
                chatMessage("u1", "user", "Question", 1_000L),
                ChatMessage(
                    "a1",
                    "assistant",
                    "Partial answer",
                    timestampMs = 2_000L,
                    outcome = MessageOutcome.STOPPED,
                ),
            ),
        )
        api.bindingsHandler = { listOf(binding) }
        api.sendStreamHandler = {
            flowOf(StreamEvent.TextDelta("Repeated answer", "a2"), StreamEvent.Done)
        }

        chat.repeat(key, "a1")
        idleMainLooper()

        assertEquals("stopped answer is sent again", 1, api.sendStreamCalls)
        assertEquals(listOf(FakeRcApi.SendCall(key, "Question")), api.sendCalls)
        val state = chat.conversations.getValue(key)
        assertEquals(
            "question is kept once",
            listOf("u1"),
            state.messages.filter { it.role == "user" }.map { it.id },
        )
        assertFalse("stopped answer is replaced", state.messages.any { it.content == "Partial answer" })
        val answer = state.messages.last()
        assertEquals("Repeated answer", answer.content)
        assertEquals(MessageOutcome.DONE, answer.outcome)
        assertFalse(state.sending)
        assertNull(state.sendError)
    }

    @Test
    fun wakingSleepingLoopWithRequestSyncKeepsSinglePollingLoop() {
        seedLoadedConversation()
        api.bindingsHandler = { listOf(binding) }
        api.sessionHandler = { pcMeta(running = true) }
        api.messagesHandler = { _, _ ->
            CloudPage(
                listOf(
                    cloudMessage("u1", "user", "Old question", 1_000L),
                    cloudMessage("a1", "assistant", "Old answer", 2_000L),
                ),
                null,
                false,
            )
        }

        chat.setConversationVisible(key)
        idleMainLooper()
        assertEquals(1, api.sessionCalls.size)

        chat.ensureConversationLoaded(key, key)
        idleMainLooper()
        assertEquals("requestSync syncs immediately", 2, api.sessionCalls.size)

        advanceMainLooper(6)
        assertEquals("one loop polls once per interval", 3, api.sessionCalls.size)
        chat.clearConversationVisible(key)
    }

    @Test
    fun appBackgroundAndResumeControlSyncThroughBunnyController() {
        val rcChat = owner.rcChat
        rcChat.conversations[key] = ConversationState(
            sessionId = key,
            historyLoaded = true,
            messages = listOf(
                chatMessage("u1", "user", "Old question", 1_000L),
                chatMessage("a1", "assistant", "Old answer", 2_000L),
            ),
        )
        api.bindingsHandler = { listOf(binding) }
        api.sessionHandler = { pcMeta(running = true) }
        api.messagesHandler = { _, _ ->
            CloudPage(
                listOf(
                    cloudMessage("u1", "user", "Old question", 1_000L),
                    cloudMessage("a1", "assistant", "Old answer", 2_000L),
                ),
                null,
                false,
            )
        }

        rcChat.setConversationVisible(key)
        idleMainLooper()
        assertTrue(rcChat.conversations.getValue(key).remoteRunning)
        val sessionsBeforeBackground = api.sessionCalls.size
        val bindingsBeforeResume = api.bindingCalls.size

        owner.onAppBackgrounded()
        advanceMainLooper(6)
        assertEquals("backgrounded app does not poll dialog", sessionsBeforeBackground, api.sessionCalls.size)

        api.bindingsHandler = { listOf(binding) }
        api.sessionHandler = { pcMeta(running = false, updatedAtMs = 7_000L) }
        api.messagesHandler = { _, _ ->
            CloudPage(
                listOf(
                    cloudMessage("u1", "user", "Old question", 1_000L),
                    cloudMessage("a1", "assistant", "Old answer", 2_000L),
                    cloudMessage("m2", "assistant", "Arrived in background", 3_000L),
                ),
                null,
                false,
            )
        }
        owner.onAppResumed()
        idleMainLooper()

        assertTrue("resume syncs visible dialog immediately", api.sessionCalls.size > sessionsBeforeBackground)
        assertTrue("resume refreshes PC bindings", api.bindingCalls.size > bindingsBeforeResume)
        val state = rcChat.conversations.getValue(key)
        assertFalse(state.remoteRunning)
        assertEquals(7_000L, state.remoteUpdatedAtMs)
        assertEquals("m2", state.messages.last().id)
        rcChat.reset()
    }
}
