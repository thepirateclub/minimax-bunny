package ru.thepirate.bunny.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Поток отправки с файлами: свободный диалог принимает файлы, занятый отвечает честным отказом. */
class RcSendFlowAttachmentsTest {
    private class Gateway : RcSendGateway {
        var busy = false
        var answer: String? = "Ответ"
        var sendCalls = 0
        var deliverCalls = 0
        var resumeCalls = 0
        var lastAttachments: List<LocalAttachment> = emptyList()
        var onSend: (() -> Unit)? = null

        override suspend fun sendStream(
            key: String,
            text: String,
            attachments: List<LocalAttachment>,
            onEvent: (StreamEvent) -> Unit,
        ) {
            sendCalls++
            lastAttachments = attachments
            onSend?.invoke()
            if (busy) throw CloudApiException(409, "local_session_busy", 0, "busy")
            val reply = answer ?: return
            onEvent(StreamEvent.TextDelta(reply, "a1"))
            onEvent(StreamEvent.Done)
        }

        override suspend fun deliverRemote(key: String, text: String) {
            deliverCalls++
        }

        override suspend fun resumeStream(key: String, onEvent: (StreamEvent) -> Unit) {
            resumeCalls++
        }

        override suspend fun fetchHistory(key: String): List<CloudMessage> = emptyList()

        override fun mapError(e: Exception): UiError = toUiError(e)
    }

    private fun newFlow(
        scope: CoroutineScope,
        gateway: Gateway,
        conversations: MutableMap<String, ConversationState>,
        visibility: VisibilityGate,
    ): RcSendFlow = RcSendFlow(
        scope = scope,
        gateway = gateway,
        stateOf = { conversations[it] },
        update = { key, transform ->
            val current = conversations[key] ?: ConversationState()
            conversations[key] = transform(current)
        },
        visibility = visibility,
        attempts = 2,
        retryDelayMs = 0L,
        waitTimeoutMs = 5_000L,
        followAttempts = 1,
        followDelayMs = 0L,
    )

    private fun start(
        conversations: MutableMap<String, ConversationState>,
        flow: RcSendFlow,
        attachments: List<LocalAttachment>,
    ) {
        val past = listOf(
            ChatMessage("old-u", "user", "Старый вопрос", timestampMs = 1_000L),
            ChatMessage("old-a", "assistant", "Старый ответ", timestampMs = 2_000L, outcome = MessageOutcome.DONE),
        )
        val baseline = sendBaseline(past, TEXT, startedAtMs = NOW)
        val question = ChatMessage("local-u-9", "user", TEXT, timestampMs = NOW, attachments = attachments.map { it.toChatAttachment() })
        val placeholder = ChatMessage("local-a-9", "assistant", "", timestampMs = NOW, streaming = true)
        conversations[KEY] = ConversationState(
            historyLoaded = true,
            sessionId = KEY,
            sending = true,
            messages = past + question + placeholder,
        )
        flow.startSend(KEY, "local-a-9", TEXT, attachments, past + question, baseline)
    }

    private suspend fun awaitUntil(what: String, condition: () -> Boolean) {
        repeat(10_000) {
            if (condition()) return
            yield()
        }
        error("waiting too long: $what")
    }

    private fun file() = LocalAttachment("content://test/a.pdf", "a.pdf", "application/pdf", 10L, "content://test/a.pdf")

    @Test
    fun freeDialogSendsFilesAndClearsUploadingState() = runBlocking {
        val gateway = Gateway()
        val conversations = mutableMapOf<String, ConversationState>()
        val visibility = VisibilityGate()
        visibility.enter(KEY)
        val flow = newFlow(this, gateway, conversations, visibility)
        val files = listOf(file())

        start(conversations, flow, files)
        awaitUntil("send settled") { !conversations.getValue(KEY).sending }

        val state = conversations.getValue(KEY)
        assertEquals(1, gateway.sendCalls)
        assertEquals(files, gateway.lastAttachments)
        assertEquals(0, gateway.deliverCalls)
        assertFalse("uploading state is cleared after the stream", state.uploadingAttachments)
        assertNull(state.sendError)
        assertEquals(MessageOutcome.DONE, state.messages.last().outcome)
        assertEquals(listOf("a.pdf"), state.messages.last { it.role == "user" }.attachments.map { it.name })
    }

    @Test
    fun uploadingStateIsVisibleWhileFilesAreSent() = runBlocking {
        val gateway = Gateway()
        val conversations = mutableMapOf<String, ConversationState>()
        val visibility = VisibilityGate()
        visibility.enter(KEY)
        val flow = newFlow(this, gateway, conversations, visibility)
        var uploadingDuringSend: Boolean? = null
        gateway.onSend = { uploadingDuringSend = conversations.getValue(KEY).uploadingAttachments }

        start(conversations, flow, listOf(file()))
        awaitUntil("send settled") { !conversations.getValue(KEY).sending }

        assertTrue("uploading state is shown while the gateway is called", uploadingDuringSend == true)
        assertFalse(conversations.getValue(KEY).uploadingAttachments)
    }

    @Test
    fun busyDialogRefusesFilesWithAnHonestError() = runBlocking {
        val gateway = Gateway()
        gateway.busy = true
        val conversations = mutableMapOf<String, ConversationState>()
        val visibility = VisibilityGate()
        visibility.enter(KEY)
        val flow = newFlow(this, gateway, conversations, visibility)

        start(conversations, flow, listOf(file()))
        awaitUntil("send settled") { !conversations.getValue(KEY).sending }

        val state = conversations.getValue(KEY)
        assertEquals(UiError.AttachmentBusy, state.sendError)
        assertEquals("files are never delivered as plain text", 0, gateway.deliverCalls)
        assertEquals(0, gateway.resumeCalls)
        assertNull(state.pendingBusy)
        assertFalse(state.uploadingAttachments)
        assertEquals(TEXT, state.failedUserText)
        assertEquals("local-u-9", state.failedUserMessageId)
        assertEquals("local-u-9", state.messages.last().id)
        assertEquals(listOf("a.pdf"), state.messages.last().attachments.map { it.name })
    }

    @Test
    fun textOnlyBusyDialogStillUsesRemoteDelivery() = runBlocking {
        val gateway = Gateway()
        gateway.busy = true
        val conversations = mutableMapOf<String, ConversationState>()
        val visibility = VisibilityGate()
        visibility.enter(KEY)
        val flow = newFlow(this, gateway, conversations, visibility)

        start(conversations, flow, emptyList())
        awaitUntil("send settled") { !conversations.getValue(KEY).sending }

        val state = conversations.getValue(KEY)
        assertEquals("text still goes through the busy dialog", 1, gateway.deliverCalls)
        assertTrue(gateway.resumeCalls > 0)
        assertEquals(UiError.Timeout, state.sendError)
    }

    private companion object {
        const val KEY = "pc-session"
        const val TEXT = "Новый вопрос"
        const val NOW = 10_000L
    }
}
