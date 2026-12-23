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
    private val refreshJobs = mutableMapOf<String, Job>()
    private var visibleKey: String? = null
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
        refreshJobs.values.forEach { it.cancel() }
        refreshJobs.clear()
        visibleKey = null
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
        refreshJobs.remove(key)?.cancel()
        update(key) { it.copy(loadingHistory = true, historyError = null, refreshingAnswer = false) }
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
        val userIndex = (index - 1 downTo 0).firstOrNull { state.messages[it].role == "user" } ?: return
        val user = state.messages[userIndex]
        startSend(key, user.content, user.id, assistantMessageId)
    }

    override fun newChat(key: String) = Unit

    override fun setConversationVisible(key: String) {
        visibleKey = key
        if (conversations[key]?.needsAnswerRefresh() == true) refreshMissingAnswer(key, "")
    }

    override fun clearConversationVisible(key: String) {
        if (visibleKey == key) visibleKey = null
        refreshJobs.remove(key)?.cancel()
        val state = conversations[key] ?: return
        if (state.refreshingAnswer) conversations[key] = state.copy(refreshingAnswer = false)
    }

    override fun refreshMissingAnswer(key: String, sessionId: String) {
        val state = conversations[key] ?: return
        if (!state.needsAnswerRefresh() || !isVisible(key)) return
        if (refreshJobs[key]?.isActive == true) return
        val resolved = sessionId.takeIf { it.isNotBlank() }
            ?: state.sessionId?.takeIf { it.isNotBlank() }
            ?: key.takeIf { it.isNotBlank() }
            ?: return
        conversations[key] = state.copy(refreshingAnswer = true)
        refreshJobs[key] = scope.launch {
            try {
                val mapped = refreshAnswerInHistory(
                    fetch = {
                        owner.authorized { token ->
                            val binding = sessions.resolveBinding(token)
                            api.listMessages(
                                token,
                                sessions.deviceId(),
                                binding,
                                resolved,
                                null,
                                HISTORY_PAGE_SIZE,
                            ).items
                        }
                    },
                    isVisible = { isVisible(key) },
                    onProgress = { fresh ->
                        update(key) { current ->
                            if (current.sending) current else current.copy(messages = fresh)
                        }
                    },
                )
                if (mapped != null) {
                    update(key) { it.withFetchedHistory(resolved, mapped) }
                } else if (isVisible(key)) {
                    val lastId = conversations[key]?.messages?.lastOrNull()?.id
                    update(key) { current ->
                        if (lastId == null) current.copy(refreshingAnswer = false) else current.withNoAnswer(lastId)
                    }
                } else {
                    update(key) { it.copy(refreshingAnswer = false) }
                }
            } catch (e: CancellationException) {
                throw e
            } finally {
                if (refreshJobs[key] === coroutineContext[Job]) refreshJobs.remove(key)
            }
        }
    }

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
        val baseline = sendBaseline(
            messages = base,
            sentText = text,
            anchorId = existingUser?.id,
            startedAtMs = now,
            extraIds = setOfNotNull(dropAssistantId),
        )
        conversations[key] = state.copy(
            sessionId = state.sessionId?.takeIf { it.isNotBlank() } ?: key,
            messages = messages,
            draft = if (existingUser != null) state.draft else "",
            sending = true,
            sendError = null,
            failedUserText = null,
            failedUserMessageId = null,
            failedAssistantMessageId = null,
            refreshingAnswer = false,
        )
        refreshJobs.remove(key)?.cancel()
        sendJobs[key]?.cancel()
        // В занятом диалоге наш вопрос остаётся в переписке, даже если resume не пришлёт эхо.
        val baseMessages = if (newUser != null) base + newUser else base
        val job = scope.launch {
            try {
                runSend(key, assistantId, text, baseMessages, baseline)
            } finally {
                if (sendJobs[key] === coroutineContext[Job]) sendJobs.remove(key)
            }
        }
        sendJobs[key] = job
    }

    private suspend fun runSend(
        key: String,
        assistantId: String,
        text: String,
        baseMessages: List<ChatMessage>,
        question: SendBaseline,
    ) {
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
            } else {
                when (followAnswer(key, text, question)) {
                    FollowAnswerResult.FOUND -> Unit
                    FollowAnswerResult.TIMEOUT -> finishSend(key, assistantId, text, null)
                    FollowAnswerResult.HIDDEN -> pauseSend(key, assistantId)
                }
            }
        } catch (e: TimeoutCancellationException) {
            finishSend(key, assistantId, text, UiError.Timeout)
        } catch (e: CancellationException) {
            throw e
        } catch (e: CloudApiException) {
            if (e.status == 409 && e.upstreamCode == BUSY_CODE) {
                // Диалог занят на ПК: доставляем сообщение через remote-message и читаем ход потоком resume.
                val state = conversations[key]
                if (state != null) conversations[key] = state.copy(messages = baseMessages)
                runBusySend(key, text, question)
            } else {
                finishSend(key, assistantId, text, owner.mapError(e))
            }
        } catch (e: StreamFailure) {
            finishSend(key, assistantId, text, streamError(e.upstreamMessage, e.code))
        } catch (e: Exception) {
            finishSend(key, assistantId, text, owner.mapError(e))
        }
    }

    private suspend fun runBusySend(key: String, text: String, question: SendBaseline) {
        val applier = RcStreamApplier(text, question.ids)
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
                applier.markSent()
                resumeBusyDialog(
                    attempts = RESUME_ATTEMPTS,
                    delayMs = RESUME_RETRY_DELAY_MS,
                    isVisible = { isVisible(key) },
                    isAnswered = { applier.answered },
                    fetch = {
                        owner.authorized { token ->
                            val binding = sessions.resolveBinding(token)
                            api.resumeSessionStream(token, sessions.deviceId(), binding, key).collect { event ->
                                update(key) { state -> applier.applyResume(state, event) }
                            }
                        }
                    },
                )
            }
            if (!applier.answered && !isVisible(key)) {
                pauseBusySend(key)
                return
            }
            val error = busySendError(
                messages = conversations[key]?.messages.orEmpty(),
                sentText = text,
                baseline = question,
                applierAnswered = applier.answered,
            )
            finishBusySend(key, text, error, delivered, applier.sawOurUser, question)
        } catch (e: TimeoutCancellationException) {
            finishBusySend(key, text, UiError.Timeout, delivered, applier.sawOurUser, question)
        } catch (e: CancellationException) {
            throw e
        } catch (e: StreamFailure) {
            finishBusySend(key, text, streamError(e.upstreamMessage, e.code), delivered, applier.sawOurUser, question)
        } catch (e: Exception) {
            val error = owner.mapError(e)
            val partial = conversations[key]?.messages?.any {
                it.role == "assistant" && it.streaming && it.content.isNotBlank()
            } == true
            val effective = if (error == UiError.Network && partial) UiError.Interrupted else error
            finishBusySend(key, text, effective, delivered, applier.sawOurUser, question)
        }
    }

    private suspend fun followAnswer(key: String, text: String, baseline: SendBaseline): FollowAnswerResult {
        val mapped = followAnswerInHistory(
            fetch = {
                owner.authorized { token ->
                    val binding = sessions.resolveBinding(token)
                    api.listMessages(token, sessions.deviceId(), binding, key, null, HISTORY_PAGE_SIZE).items
                }
            },
            sentText = text,
            baseline = baseline,
            isVisible = { isVisible(key) },
        )
        if (mapped != null) {
            update(key) { state -> state.withFetchedHistory(key, mapped) }
            return FollowAnswerResult.FOUND
        }
        return if (isVisible(key)) FollowAnswerResult.TIMEOUT else FollowAnswerResult.HIDDEN
    }

    private fun pauseSend(key: String, assistantId: String) {
        val state = conversations[key] ?: return
        conversations[key] = pauseSendState(state, assistantId)
    }

    private fun pauseBusySend(key: String) {
        val state = conversations[key] ?: return
        conversations[key] = pauseBusySendState(state)
    }

    private fun finishSend(key: String, assistantId: String, text: String, error: UiError?) {
        val state = conversations[key] ?: return
        conversations[key] = finishSendState(state, assistantId, text, error)
    }

    private fun finishBusySend(
        key: String,
        text: String,
        error: UiError?,
        delivered: Boolean,
        sawOurUser: Boolean,
        baseline: SendBaseline,
    ) {
        val state = conversations[key] ?: return
        conversations[key] = finishBusySendState(state, text, error, delivered, sawOurUser, baseline)
    }

    private fun isVisible(key: String): Boolean = visibleKey == key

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
