package ru.thepirate.bunny.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RcSendFlowTest {
    private class FakeGateway : RcSendGateway {
        var sendError: Exception? = null
        var deliverError: Exception? = null
        var history: List<CloudMessage> = emptyList()
        var historyCalls = 0
        var resumeCalls = 0
        var deliverCalls = 0
        var resumeHandler: suspend (String, (StreamEvent) -> Unit) -> Unit = { _, _ -> }

        var lastAttachments: List<LocalAttachment> = emptyList()

        override suspend fun sendStream(
            key: String,
            text: String,
            attachments: List<LocalAttachment>,
            onEvent: (StreamEvent) -> Unit,
        ) {
            lastAttachments = attachments
            sendError?.let { throw it }
        }

        override suspend fun deliverRemote(key: String, text: String) {
            deliverCalls++
            deliverError?.let { throw it }
        }

        override suspend fun resumeStream(key: String, onEvent: (StreamEvent) -> Unit) {
            resumeCalls++
            resumeHandler(key, onEvent)
        }

        override suspend fun fetchHistory(key: String): List<CloudMessage> {
            historyCalls++
            return history
        }

        override fun mapError(e: Exception): UiError = UiError.Unknown
    }

    private fun newFlow(
        scope: CoroutineScope,
        gateway: FakeGateway,
        conversations: MutableMap<String, ConversationState>,
        visibility: VisibilityGate,
        attempts: Int = 2,
    ): RcSendFlow = RcSendFlow(
        scope = scope,
        gateway = gateway,
        stateOf = { conversations[it] },
        update = { key, transform ->
            val current = conversations[key] ?: ConversationState()
            conversations[key] = transform(current)
        },
        visibility = visibility,
        attempts = attempts,
        retryDelayMs = 0L,
        waitTimeoutMs = 5_000L,
        followAttempts = 1,
        followDelayMs = 0L,
    )

    private fun past(): List<ChatMessage> = listOf(
        ChatMessage("old-u", "user", "Старый вопрос", timestampMs = 1_000L),
        ChatMessage("old-a", "assistant", "Старый ответ", timestampMs = 2_000L, outcome = MessageOutcome.DONE),
    )

    private fun startBusy(conversations: MutableMap<String, ConversationState>, flow: RcSendFlow) {
        val past = past()
        val baseline = sendBaseline(past, TEXT, startedAtMs = NOW)
        val question = ChatMessage("local-u-9", "user", TEXT, timestampMs = NOW)
        val placeholder = ChatMessage("local-a-9", "assistant", "", timestampMs = NOW, streaming = true)
        conversations[KEY] = ConversationState(
            historyLoaded = true,
            sessionId = KEY,
            sending = true,
            messages = past + question + placeholder,
        )
        flow.startSend(KEY, "local-a-9", TEXT, emptyList(), past + question, baseline)
    }

    private fun busyError() = CloudApiException(
        status = 409,
        upstreamCode = "local_session_busy",
        baseCode = 0,
        serverMessage = "busy",
    )

    private fun historyWithoutAnswer(): List<CloudMessage> = listOf(
        CloudMessage("old-u", "user", 1_000L, "Старый вопрос", 1, "", emptyList()),
        CloudMessage("old-a", "assistant", 2_000L, "Старый ответ", 1, "", emptyList()),
        CloudMessage("srv-u-2", "user", NOW + 1_000L, TEXT, 1, "", emptyList()),
    )

    private fun historyWithAnswer(): List<CloudMessage> = historyWithoutAnswer() + CloudMessage(
        "srv-a-2",
        "assistant",
        NOW + 2_000L,
        "Ответ после возврата",
        1,
        "",
        emptyList(),
    )

    private suspend fun awaitUntil(what: String, condition: () -> Boolean) {
        repeat(10_000) {
            if (condition()) return
            yield()
        }
        error("waiting too long: $what")
    }

    private suspend fun CoroutineScope.pauseBusy(
        gateway: FakeGateway,
        conversations: MutableMap<String, ConversationState>,
        visibility: VisibilityGate,
        attempts: Int = 2,
    ): RcSendFlow {
        gateway.sendError = busyError()
        gateway.resumeHandler = { _, _ -> awaitCancellation() }
        visibility.enter(KEY)
        val flow = newFlow(this, gateway, conversations, visibility, attempts)
        startBusy(conversations, flow)
        awaitUntil("busy resume started") {
            gateway.resumeCalls == 1 && conversations.getValue(KEY).pendingBusy?.delivered == true
        }
        visibility.leave(KEY)
        flow.onHidden(KEY)
        awaitUntil("paused after leaving") { !conversations.getValue(KEY).sending }
        return flow
    }

    @Test
    fun busyLeaveAndReturnShowsAnswerThatCameWhileHidden() = runBlocking {
        val gateway = FakeGateway()
        val conversations = mutableMapOf<String, ConversationState>()
        val visibility = VisibilityGate()
        val flow = pauseBusy(gateway, conversations, visibility)
        val paused = conversations.getValue(KEY)
        assertNull(paused.sendError)
        assertNull(paused.failedUserText)
        assertTrue("paused wait is waiting for return", paused.hasPausedBusyWait())
        assertEquals("local-u-9", paused.messages.last().id)
        assertEquals("user", paused.messages.last().role)
        val callsAtHide = gateway.resumeCalls
        repeat(20) { yield() }
        assertEquals("no background resume while hidden", callsAtHide, gateway.resumeCalls)
        gateway.history = historyWithAnswer()
        visibility.enter(KEY)
        flow.resumeOnVisible(KEY)
        awaitUntil("answer from history is shown") {
            !conversations.getValue(KEY).sending && conversations.getValue(KEY).pendingBusy == null
        }
        val shown = conversations.getValue(KEY)
        assertEquals("srv-a-2", shown.messages.last().id)
        assertEquals("Ответ после возврата", shown.messages.last().content)
        assertEquals(MessageOutcome.DONE, shown.messages.last().outcome)
        assertNull(shown.sendError)
        assertNull(shown.failedUserText)
        assertEquals("history is refreshed once on return", 1, gateway.historyCalls)
        assertEquals("no resume needed when history already has the answer", callsAtHide, gateway.resumeCalls)
    }

    @Test
    fun busyReturnResumesDialogAndShowsLiveAnswerWithoutEcho() = runBlocking {
        val gateway = FakeGateway()
        val conversations = mutableMapOf<String, ConversationState>()
        val visibility = VisibilityGate()
        val flow = pauseBusy(gateway, conversations, visibility)
        val callsAtHide = gateway.resumeCalls
        gateway.history = historyWithoutAnswer()
        gateway.resumeHandler = { _, onEvent ->
            onEvent(
                StreamEvent.CompleteMessage(
                    "assistant",
                    "srv-a-2",
                    "Живой ответ",
                    "",
                    emptyList(),
                    "stop",
                    1,
                )
            )
        }
        visibility.enter(KEY)
        flow.resumeOnVisible(KEY)
        awaitUntil("live answer shown after return") {
            !conversations.getValue(KEY).sending && conversations.getValue(KEY).pendingBusy == null
        }
        val shown = conversations.getValue(KEY)
        assertEquals("Живой ответ", shown.messages.last().content)
        assertEquals(MessageOutcome.DONE, shown.messages.last().outcome)
        assertNull(shown.sendError)
        assertNull(shown.failedUserText)
        assertEquals("history checked once before resume", 1, gateway.historyCalls)
        assertEquals("answered resume stops without extra attempts", callsAtHide + 1, gateway.resumeCalls)
    }

    @Test
    fun busyReturnWithoutAnswerShowsTimeoutWithRetryAndQuestion() = runBlocking {
        val gateway = FakeGateway()
        val conversations = mutableMapOf<String, ConversationState>()
        val visibility = VisibilityGate()
        val flow = pauseBusy(gateway, conversations, visibility)
        val callsAtHide = gateway.resumeCalls
        gateway.history = historyWithoutAnswer()
        gateway.resumeHandler = { _, _ -> }
        visibility.enter(KEY)
        flow.resumeOnVisible(KEY)
        awaitUntil("timeout after return") {
            !conversations.getValue(KEY).sending && conversations.getValue(KEY).pendingBusy == null
        }
        val failed = conversations.getValue(KEY)
        assertEquals(UiError.Timeout, failed.sendError)
        assertEquals(TEXT, failed.failedUserText)
        assertEquals("local-u-9", failed.failedUserMessageId)
        assertNull(failed.failedAssistantMessageId)
        assertTrue("repeat is offered with the saved question", failed.failedUserText != null && !failed.sending)
        assertEquals("local-u-9", failed.messages.last().id)
        assertEquals(TEXT, failed.messages.last().content)
        assertEquals("return uses limited resume attempts", callsAtHide + 2, gateway.resumeCalls)
        assertEquals("history checked once before resume", 1, gateway.historyCalls)
    }

    @Test
    fun busyHiddenDialogDoesNotFetchResumeAndPauses() = runBlocking {
        val gateway = FakeGateway()
        gateway.sendError = busyError()
        val conversations = mutableMapOf<String, ConversationState>()
        val visibility = VisibilityGate()
        val flow = newFlow(this, gateway, conversations, visibility)
        startBusy(conversations, flow)
        awaitUntil("paused without resume") { !conversations.getValue(KEY).sending }
        val paused = conversations.getValue(KEY)
        assertEquals("no resume requests for a hidden dialog", 0, gateway.resumeCalls)
        assertEquals(1, gateway.deliverCalls)
        assertTrue(paused.hasPausedBusyWait())
        assertTrue(paused.pendingBusy?.delivered == true)
        assertNull(paused.sendError)
        assertNull(paused.failedUserText)
    }

    @Test
    fun pausedBusyDoesNotResumeWhileScreenHidden() = runBlocking {
        val gateway = FakeGateway()
        val conversations = mutableMapOf<String, ConversationState>()
        val visibility = VisibilityGate()
        val flow = pauseBusy(gateway, conversations, visibility)
        val callsAtHide = gateway.resumeCalls
        gateway.history = historyWithAnswer()
        flow.resumeOnVisible(KEY)
        repeat(20) { yield() }
        val state = conversations.getValue(KEY)
        assertFalse(state.sending)
        assertTrue(state.hasPausedBusyWait())
        assertEquals("state changes only when screen is visible", 0, gateway.historyCalls)
        assertEquals(callsAtHide, gateway.resumeCalls)
    }

    @Test
    fun busyHiddenCancelsRunningResumeStream() = runBlocking {
        val gateway = FakeGateway()
        val conversations = mutableMapOf<String, ConversationState>()
        val visibility = VisibilityGate()
        var cancelled = false
        gateway.sendError = busyError()
        gateway.resumeHandler = { _, _ ->
            try {
                awaitCancellation()
            } finally {
                cancelled = true
            }
        }
        visibility.enter(KEY)
        val flow = newFlow(this, gateway, conversations, visibility)
        startBusy(conversations, flow)
        awaitUntil("resume stream is running") {
            gateway.resumeCalls == 1 && conversations.getValue(KEY).pendingBusy?.delivered == true
        }
        visibility.leave(KEY)
        flow.onHidden(KEY)
        awaitUntil("paused and cancelled") { cancelled && !conversations.getValue(KEY).sending }
        val paused = conversations.getValue(KEY)
        assertTrue("running stream is cancelled on hide", cancelled)
        assertTrue(paused.hasPausedBusyWait())
        assertNull(paused.sendError)
        assertNull(paused.failedUserText)
        assertEquals(1, gateway.resumeCalls)
    }

    @Test
    fun busyReturnDoesNotAcceptChangedOldServerAnswerAsOurs() = runBlocking {
        val gateway = FakeGateway()
        val conversations = mutableMapOf<String, ConversationState>()
        val visibility = VisibilityGate()
        val flow = pauseBusy(gateway, conversations, visibility)
        gateway.history = historyWithoutAnswer()
        gateway.resumeHandler = { _, onEvent ->
            onEvent(
                StreamEvent.CompleteMessage(
                    "assistant",
                    "old-a",
                    "Старый ответ длиннее",
                    "",
                    emptyList(),
                    "stop",
                    1,
                )
            )
        }
        visibility.enter(KEY)
        flow.resumeOnVisible(KEY)
        awaitUntil("timeout after old answer replay") {
            !conversations.getValue(KEY).sending && conversations.getValue(KEY).pendingBusy == null
        }
        val failed = conversations.getValue(KEY)
        assertEquals("old server answer is not our answer", UiError.Timeout, failed.sendError)
        assertEquals(TEXT, failed.failedUserText)
        assertEquals("local-u-9", failed.failedUserMessageId)
        assertEquals(TEXT, failed.messages.last().content)
    }

    private companion object {
        const val KEY = "pc-session"
        const val TEXT = "Новый вопрос"
        const val NOW = 10_000L
    }
}
