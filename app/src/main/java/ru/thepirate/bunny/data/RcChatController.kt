package ru.thepirate.bunny.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout

/** Диалоги Bunny на привязанном ПК: история, отправка и потоковый ответ. */
class RcChatController internal constructor(
    context: Context,
    private val owner: BunnyController,
    private val api: RcApi = RcApi(),
) : ChatUiController {
    private val sessions = RcSessionsManager(context, owner, api)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val historyJobs = mutableMapOf<String, Job>()
    private val olderJobs = mutableMapOf<String, Job>()
    private val sendJobs = mutableMapOf<String, Job>()
    private var localCounter = 0L

    val sessionsState: RcSessionsUiState get() = sessions.state
    override val conversations = mutableStateMapOf<String, ConversationState>()
    override val supportsRegenerate: Boolean = false

    fun reset() {
        sessions.reset()
        historyJobs.values.forEach { it.cancel() }
        historyJobs.clear()
        olderJobs.values.forEach { it.cancel() }
        olderJobs.clear()
        sendJobs.values.forEach { it.cancel() }
        sendJobs.clear()
        conversations.clear()
        localCounter = 0L
    }

    fun sessionTitle(sessionId: String?): String? = sessions.sessionTitle(sessionId)

    fun loadSessions() = sessions.load()

    fun loadMoreSessions() = sessions.loadMore()

    /** Сохранение проверенного главного диалога: постоянное хранилище и метка в списке. */
    fun adoptMainDialog(meta: RcPcSession) = sessions.adoptMainDialog(meta)

    override fun updateDraft(key: String, text: String) {
        update(key) { it.copy(draft = text) }
    }

    override fun ensureConversationLoaded(key: String, sessionId: String) {
        val state = conversations[key]
        if (state != null && (state.historyLoaded || state.loadingHistory)) return
        loadHistory(key, sessionId)
    }

    override fun loadHistory(key: String, sessionId: String) {
        if (sessionId.isBlank()) {
            update(key) { it.copy(historyError = UiError.InvalidResponse, historyLoaded = true) }
            return
        }
        historyJobs[key]?.cancel()
        update(key) { it.copy(loadingHistory = true, historyError = null) }
        historyJobs[key] = scope.launch {
            try {
                val page = owner.authorized { token ->
                    val binding = sessions.resolveBinding(token)
                    api.listMessages(token, sessions.deviceId(), binding, sessionId, null, HISTORY_PAGE_SIZE)
                }
                val mapped = page.items.mapNotNull { mapHistoryMessage(it) }.distinctBy { it.id }
                update(key) {
                    it.copy(
                        sessionId = sessionId,
                        messages = mapped,
                        nextCursor = page.nextCursor,
                        hasMore = page.hasMore,
                        loadingHistory = false,
                        historyLoaded = true,
                        historyError = null,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                update(key) { it.copy(loadingHistory = false, historyError = owner.mapError(e)) }
            }
        }
    }

    override fun loadOlder(key: String, sessionId: String) {
        val current = conversations[key] ?: return
        if (current.loadingOlder || !current.hasMore) return
        val cursor = current.nextCursor ?: return
        if (olderJobs[key]?.isActive == true) return
        update(key) { it.copy(loadingOlder = true, olderError = null) }
        olderJobs[key] = scope.launch {
            try {
                val page = owner.authorized { token ->
                    val binding = sessions.resolveBinding(token)
                    api.listMessages(token, sessions.deviceId(), binding, sessionId, cursor, HISTORY_PAGE_SIZE)
                }
                val mapped = page.items.mapNotNull { mapHistoryMessage(it) }.distinctBy { it.id }
                update(key) { base ->
                    base.copy(
                        messages = (mapped + base.messages).distinctBy { it.id },
                        nextCursor = page.nextCursor,
                        hasMore = page.hasMore,
                        loadingOlder = false,
                        olderError = null,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                update(key) { it.copy(loadingOlder = false, olderError = owner.mapError(e)) }
            }
        }
    }

    override fun sendMessage(key: String, knownSessionId: String?) {
        val state = conversations[key] ?: ConversationState()
        if (state.sending) return
        if (knownSessionId != null && (!state.historyLoaded || state.sessionId != knownSessionId)) return
        val text = state.draft.trim()
        if (text.isEmpty()) return
        startSend(key, text, null, null)
    }

    override fun retry(key: String) {
        val state = conversations[key] ?: return
        if (state.sending) return
        val text = state.failedUserText ?: return
        val existingUser = state.failedUserMessageId?.takeIf { id -> state.messages.any { it.id == id } }
        startSend(key, text, existingUser, state.failedAssistantMessageId)
    }

    override fun stop(key: String) {
        val state = conversations[key] ?: return
        if (!state.sending) return
        sendJobs.remove(key)?.cancel()
        val fresh = conversations[key] ?: state
        val streaming = fresh.messages.lastOrNull { it.streaming }
        val messages = if (streaming == null) {
            fresh.messages
        } else {
            fresh.messages.map {
                if (it.id == streaming.id) {
                    it.copy(
                        streaming = false,
                        durationMs = elapsedSince(it),
                        outcome = MessageOutcome.STOPPED,
                    )
                } else {
                    it
                }
            }
        }
        conversations[key] = fresh.copy(
            messages = messages,
            sending = false,
            sendError = null,
            failedUserText = null,
            failedUserMessageId = null,
            failedAssistantMessageId = null,
        )
    }

    override fun regenerate(key: String, assistantMessageId: String) = Unit

    /** Повтор остановленного или сорвавшегося ответа: тот же вопрос без дубля сообщения. */
    override fun repeat(key: String, assistantMessageId: String) {
        val state = conversations[key] ?: return
        if (state.sending) return
        val index = state.messages.indexOfLast { it.id == assistantMessageId }
        if (index <= 0) return
        val target = state.messages[index]
        if (target.role != "assistant" || target.streaming) return
        if (target.outcome != MessageOutcome.FAILED && target.outcome != MessageOutcome.STOPPED) return
        val user = state.messages.getOrNull(index - 1)?.takeIf { it.role == "user" } ?: return
        startSend(key, user.content, user.id, assistantMessageId)
    }

    override fun newChat(key: String) = Unit

    private fun startSend(key: String, text: String, existingUserId: String?, dropAssistantId: String?) {
        val state = conversations[key] ?: ConversationState()
        val base = if (dropAssistantId != null) {
            state.messages.filterNot { it.id == dropAssistantId }
        } else {
            state.messages
        }
        val existingUser = existingUserId?.let { id -> base.firstOrNull { it.id == id } }
        val now = System.currentTimeMillis()
        val assistantId = "local-a-${++localCounter}"
        val newUser = if (existingUser == null) {
            ChatMessage(
                id = "local-u-${++localCounter}",
                role = "user",
                content = text,
                timestampMs = now,
            )
        } else {
            null
        }
        val assistant = ChatMessage(
            id = assistantId,
            role = "assistant",
            content = "",
            timestampMs = now,
            streaming = true,
        )
        val messages = if (newUser != null) base + newUser + assistant else base + assistant
        conversations[key] = state.copy(
            sessionId = state.sessionId?.takeIf { it.isNotBlank() } ?: key,
            messages = messages,
            draft = if (existingUser != null) state.draft else "",
            sending = true,
            sendError = null,
            failedUserText = null,
            failedUserMessageId = null,
            failedAssistantMessageId = null,
        )
        sendJobs[key]?.cancel()
        val baseline = base
        val job = scope.launch {
            try {
                runSend(key, assistantId, text, baseline)
            } finally {
                if (sendJobs[key] === coroutineContext[Job]) sendJobs.remove(key)
            }
        }
        sendJobs[key] = job
    }

    private suspend fun runSend(key: String, assistantId: String, text: String, baseline: List<ChatMessage>) {
        val applier = RcStreamApplier(text)
        try {
            withTimeout(STREAM_TIMEOUT_MS) {
                owner.authorized { token ->
                    val binding = sessions.resolveBinding(token)
                    api.sendMessageStream(token, sessions.deviceId(), binding, key, text).collect { event ->
                        update(key) { state -> applier.applyDirect(state, assistantId, event) }
                    }
                }
            }
            val answer = conversations[key]?.messages?.lastOrNull { it.id == assistantId }
            if (answer != null && hasAnswerText(answer.content)) {
                finishSend(key, assistantId, text, null)
            } else if (!followAnswer(key, text, baseline.map { it.id }.toSet())) {
                finishSend(key, assistantId, text, null)
            }
        } catch (e: TimeoutCancellationException) {
            finishSend(key, assistantId, text, UiError.Timeout)
        } catch (e: CancellationException) {
            throw e
        } catch (e: CloudApiException) {
            if (e.status == 409 && e.upstreamCode == BUSY_CODE) {
                // Диалог занят на ПК: доставляем сообщение через remote-message и читаем ход потоком resume.
                val state = conversations[key]
                if (state != null) conversations[key] = state.copy(messages = baseline)
                runBusySend(key, text)
            } else {
                finishSend(key, assistantId, text, owner.mapError(e))
            }
        } catch (e: StreamFailure) {
            finishSend(key, assistantId, text, streamError(e.upstreamMessage, e.code))
        } catch (e: Exception) {
            finishSend(key, assistantId, text, owner.mapError(e))
        }
    }

    private suspend fun runBusySend(key: String, text: String) {
        val applier = RcStreamApplier(text)
        var delivered = false
        try {
            withTimeout(STREAM_TIMEOUT_MS) {
                owner.authorized { token ->
                    api.sendRemoteMessage(
                        accessToken = token,
                        deviceId = sessions.deviceId(),
                        bindingId = sessions.resolveBinding(token),
                        sessionId = key,
                        content = text,
                        senderSessionId = "rc-phone:" + sessions.deviceId(),
                        senderDeviceName = RcIdentity.deviceName(),
                    )
                }
                delivered = true
                var attempt = 0
                while (attempt < RESUME_ATTEMPTS && !applier.answered) {
                    attempt++
                    owner.authorized { token ->
                        val binding = sessions.resolveBinding(token)
                        api.resumeSessionStream(token, sessions.deviceId(), binding, key).collect { event ->
                            update(key) { state -> applier.applyResume(state, event) }
                        }
                    }
                    if (!applier.answered && attempt < RESUME_ATTEMPTS) delay(RESUME_RETRY_DELAY_MS)
                }
            }
            val hasAnswer = conversations[key]?.messages?.any {
                it.role == "assistant" && hasAnswerText(it.content)
            } == true
            if (applier.answered || hasAnswer) {
                finishBusySend(key, text, null, delivered, applier.sawOurUser)
            } else {
                finishBusySend(key, text, UiError.Timeout, delivered, applier.sawOurUser)
            }
        } catch (e: TimeoutCancellationException) {
            finishBusySend(key, text, UiError.Timeout, delivered, applier.sawOurUser)
        } catch (e: CancellationException) {
            throw e
        } catch (e: StreamFailure) {
            finishBusySend(key, text, streamError(e.upstreamMessage, e.code), delivered, applier.sawOurUser)
        } catch (e: Exception) {
            val error = owner.mapError(e)
            val partial = conversations[key]?.messages?.any {
                it.role == "assistant" && it.streaming && it.content.isNotBlank()
            } == true
            val effective = if (error == UiError.Network && partial) UiError.Interrupted else error
            finishBusySend(key, text, effective, delivered, applier.sawOurUser)
        }
    }

    private suspend fun followAnswer(key: String, text: String, baselineIds: Set<String>): Boolean {
        val mapped = followAnswerInHistory(
            fetch = {
                owner.authorized { token ->
                    val binding = sessions.resolveBinding(token)
                    api.listMessages(token, sessions.deviceId(), binding, key, null, HISTORY_PAGE_SIZE).items
                }
            },
            sentText = text,
            baselineIds = baselineIds,
        ) ?: return false
        update(key) { state -> state.withFetchedHistory(key, mapped) }
        return true
    }

    private fun finishSend(key: String, assistantId: String, text: String, error: UiError?) {
        val state = conversations[key] ?: return
        val assistantIndex = state.messages.indexOfLast { it.id == assistantId }
        val assistant = if (assistantIndex >= 0) state.messages[assistantIndex] else null
        val pairedUser = if (assistantIndex > 0) {
            state.messages.getOrNull(assistantIndex - 1)?.takeIf { it.role == "user" }
        } else {
            null
        }
        if (error == null && assistant != null && !hasAnswerText(assistant.content)) {
            val messages = state.messages.map {
                if (it.id == assistantId) {
                    it.copy(
                        streaming = false,
                        durationMs = elapsedSince(it),
                        outcome = MessageOutcome.NO_ANSWER,
                    )
                } else {
                    it
                }
            }
            conversations[key] = state.copy(
                messages = messages,
                sending = false,
                sendError = null,
                failedUserText = null,
                failedUserMessageId = null,
                failedAssistantMessageId = null,
            )
            return
        }
        val hasPartial = assistant != null && (
            assistant.content.isNotBlank() || assistant.toolCalls.isNotEmpty() || assistant.thinkingCount > 0
            )
        val effectiveError = finalSendError(error, hasPartial)
        if (effectiveError == null) {
            val messages = state.messages.map {
                if (it.id == assistantId) {
                    it.copy(
                        streaming = false,
                        durationMs = elapsedSince(it),
                        outcome = MessageOutcome.DONE,
                    )
                } else {
                    it
                }
            }
            conversations[key] = state.copy(
                messages = messages,
                sending = false,
                sendError = null,
                failedUserText = null,
                failedUserMessageId = null,
                failedAssistantMessageId = null,
            )
            return
        }
        val messages = if (hasPartial) {
            state.messages.map {
                if (it.id == assistantId) {
                    it.copy(
                        streaming = false,
                        durationMs = elapsedSince(it),
                        outcome = MessageOutcome.FAILED,
                    )
                } else {
                    it
                }
            }
        } else {
            state.messages.filterNot { it.id == assistantId }
        }
        conversations[key] = state.copy(
            messages = messages,
            sending = false,
            sendError = effectiveError,
            failedUserText = text,
            failedUserMessageId = pairedUser?.id,
            failedAssistantMessageId = if (hasPartial) assistantId else null,
        )
    }

    private fun finishBusySend(key: String, text: String, error: UiError?, delivered: Boolean, sawOurUser: Boolean) {
        val state = conversations[key] ?: return
        val streamingIndex = state.messages.indexOfLast { it.streaming }
        val hasPrecedingUser = streamingIndex > 0 && state.messages[streamingIndex - 1].role == "user"
        val attachedFailure = if ((delivered || sawOurUser) && hasPrecedingUser) {
            state.messages[streamingIndex].id
        } else {
            null
        }
        val messages = state.messages.map { message ->
            when {
                message.streaming -> message.copy(
                    streaming = false,
                    durationMs = elapsedSince(message),
                    outcome = when {
                        error != null -> MessageOutcome.FAILED
                        hasAnswerText(message.content) -> MessageOutcome.DONE
                        else -> null
                    },
                )
                message.role == "assistant" && message.outcome == MessageOutcome.DONE &&
                    !hasAnswerText(message.content) -> message.copy(outcome = null)
                message.role == "assistant" && error != null &&
                    (message.outcome == null || message.outcome == MessageOutcome.NO_ANSWER) ->
                    message.copy(outcome = MessageOutcome.FAILED)
                message.role == "assistant" && message.outcome == null && hasAnswerText(message.content) ->
                    message.copy(outcome = MessageOutcome.DONE)
                else -> message
            }
        }
        if (error == null) {
            conversations[key] = state.copy(
                messages = messages,
                sending = false,
                sendError = null,
                failedUserText = null,
                failedUserMessageId = null,
                failedAssistantMessageId = null,
            )
        } else {
            conversations[key] = state.copy(
                messages = messages,
                sending = false,
                sendError = error,
                failedUserText = if (delivered || sawOurUser) null else text,
                failedUserMessageId = null,
                failedAssistantMessageId = attachedFailure,
            )
        }
    }

    private fun elapsedSince(message: ChatMessage): Long? =
        message.timestampMs?.let { (System.currentTimeMillis() - it).coerceAtLeast(0L) }

    private fun update(key: String, transform: (ConversationState) -> ConversationState) {
        val current = conversations[key] ?: ConversationState()
        conversations[key] = transform(current)
    }

    private companion object {
        const val HISTORY_PAGE_SIZE = 50
        const val STREAM_TIMEOUT_MS = 300_000L
        const val RESUME_ATTEMPTS = 60
        const val RESUME_RETRY_DELAY_MS = 2_000L
        const val BUSY_CODE = "local_session_busy"
    }
}
