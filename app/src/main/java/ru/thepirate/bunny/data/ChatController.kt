package ru.thepirate.bunny.data

import androidx.compose.runtime.mutableStateMapOf
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout

/** Состояние общего чата с Bunny и переписки в старых облачных чатах. */
class ChatController internal constructor(
    private val owner: BunnyController,
    private val api: CloudApi,
) : ChatUiController {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val historyJobs = mutableMapOf<String, Job>()
    private val olderJobs = mutableMapOf<String, Job>()
    private val sendJobs = mutableMapOf<String, Job>()
    private val refreshJobs = mutableMapOf<String, Job>()
    private var visibleKey: String? = null
    private var localCounter = 0L

    override val conversations = mutableStateMapOf<String, ConversationState>()
    private val modelBlock = CloudSendBlock(owner.models, { key -> conversations[key] }, { key, transform -> update(key, transform) }, { key, pending -> startSend(key, pending.text, pending.knownSessionId, pending.existingUserMessageId, pending.dropAssistantId) })

    /** Сброс при выходе из аккаунта или истечении входа. */
    fun reset() {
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
                    api.listMessages(token, sessionId, null, HISTORY_PAGE_SIZE)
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
                    api.listMessages(token, sessionId, cursor, HISTORY_PAGE_SIZE)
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
        startSend(key, text, knownSessionId, null, null)
    }

    override fun sendWithAccountModel(key: String, knownSessionId: String?) = modelBlock.sendWithAccountModel(key, knownSessionId)

    override fun dismissBlockedModel(key: String) = modelBlock.dismiss(key)

    override fun retry(key: String) {
        val state = conversations[key] ?: return
        if (state.sending) return
        val text = state.failedUserText ?: return
        val existingUser = state.failedUserMessageId?.takeIf { id -> state.messages.any { it.id == id } }
        startSend(
            key = key,
            text = text,
            knownSessionId = state.sessionId,
            existingUserMessageId = existingUser,
            dropAssistantId = state.failedAssistantMessageId,
        )
    }

    /** Останавливает ответ по просьбе пользователя: частичный текст и итог «Остановлено» остаются. */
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

    /** Перезапрос ответа: последний ответ Bunny заменяется новым на тот же вопрос. */
    fun regenerate(key: String, assistantMessageId: String) {
        val state = conversations[key] ?: return
        if (state.sending) return
        val index = state.messages.indexOfLast { it.id == assistantMessageId }
        if (index <= 0) return
        if (state.messages[index].role != "assistant") return
        val user = state.messages.getOrNull(index - 1)?.takeIf { it.role == "user" } ?: return
        startSend(
            key = key,
            text = user.content,
            knownSessionId = state.sessionId,
            existingUserMessageId = user.id,
            dropAssistantId = assistantMessageId,
        )
    }

    /** Повтор остановленного или сорвавшегося ответа: тот же вопрос без дубля сообщения. */
    override fun repeat(key: String, assistantMessageId: String) {
        regenerate(key, assistantMessageId)
    }

    /** Новый общий чат: текущая переписка очищается, выбранная модель остаётся. */
    override fun newChat(key: String) {
        sendJobs.remove(key)?.cancel()
        historyJobs.remove(key)?.cancel()
        olderJobs.remove(key)?.cancel()
        refreshJobs.remove(key)?.cancel()
        conversations.remove(key)
    }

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
            ?: return
        conversations[key] = state.copy(refreshingAnswer = true)
        refreshJobs[key] = scope.launch {
            try {
                val mapped = refreshAnswerInHistory(
                    fetch = {
                        owner.authorized { token ->
                            api.listMessages(token, resolved, null, HISTORY_PAGE_SIZE).items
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

    private fun startSend(
        key: String,
        text: String,
        knownSessionId: String?,
        existingUserMessageId: String?,
        dropAssistantId: String?,
    ) {
        val state = conversations[key] ?: ConversationState()
        if (modelBlock.block(key, text, knownSessionId, existingUserMessageId, dropAssistantId)) return
        val model = owner.models.state.assistant
        val base = if (dropAssistantId != null) {
            state.messages.filterNot { it.id == dropAssistantId }
        } else {
            state.messages
        }
        val existingUser = existingUserMessageId?.let { id -> base.firstOrNull { it.id == id } }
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
            sessionId = state.sessionId?.takeIf { it.isNotBlank() } ?: knownSessionId,
            messages = messages,
            draft = if (existingUser != null) state.draft else "",
            sending = true,
            sendError = null,
            failedUserText = null,
            failedUserMessageId = null,
            failedAssistantMessageId = null,
            refreshingAnswer = false,
            blockedModel = null,
            blockedFallback = null,
            blockedSend = null,
        )
        refreshJobs.remove(key)?.cancel()
        sendJobs[key]?.cancel()
        val job = scope.launch {
            try {
                runSend(key, assistantId, text, model, baseline)
            } finally {
                if (sendJobs[key] === coroutineContext[Job]) sendJobs.remove(key)
            }
        }
        sendJobs[key] = job
    }

    private suspend fun ensureSession(key: String, model: CloudModel?): String {
        val existing = conversations[key]?.sessionId
        if (!existing.isNullOrBlank()) return existing
        val sessionId = owner.authorized { token ->
            val agent = owner.resolveAgent(token)
            api.createSession(token, agent, model)
        }
        update(key) { it.copy(sessionId = sessionId) }
        return sessionId
    }

    private suspend fun runSend(
        key: String,
        assistantId: String,
        text: String,
        model: CloudModel?,
        baseline: SendBaseline,
    ) {
        try {
            val sessionId = ensureSession(key, model)
            var thinkingOpen = false
            withTimeout(STREAM_TIMEOUT_MS) {
                owner.authorized { token ->
                    api.sendMessageStream(token, sessionId, text, model).collect { event ->
                        when (event) {
                            is StreamEvent.TextDelta -> {
                                thinkingOpen = false
                                updateAssistant(key, assistantId) { it.copy(content = it.content + event.text) }
                            }

                            is StreamEvent.ThinkingDelta -> {
                                if (event.text.isNotBlank()) {
                                    updateAssistant(key, assistantId) {
                                        it.copy(
                                            thinkingCount = if (thinkingOpen) it.thinkingCount else it.thinkingCount + 1,
                                            thinkingContent = it.thinkingContent + event.text,
                                        )
                                    }
                                    thinkingOpen = true
                                } else if (!thinkingOpen) {
                                    thinkingOpen = true
                                    updateAssistant(key, assistantId) {
                                        it.copy(thinkingCount = it.thinkingCount + 1)
                                    }
                                }
                            }

                            is StreamEvent.ToolCallUpdate -> {
                                thinkingOpen = false
                                updateAssistant(key, assistantId) { message ->
                                    message.copy(toolCalls = upsertToolCall(message.toolCalls, event.call))
                                }
                            }

                            is StreamEvent.CompleteMessage -> {
                                thinkingOpen = false
                                if (event.role == "assistant") {
                                    updateAssistant(key, assistantId) { message ->
                                        val content = stripFinalTags(event.content)
                                        val calls = if (event.toolCalls.isNotEmpty()) {
                                            event.toolCalls.mapIndexed { index, call ->
                                                toChatToolCall(call, "stream-$index")
                                            }
                                        } else {
                                            message.toolCalls
                                        }
                                        message.copy(
                                            content = content.takeIf { it.isNotBlank() } ?: message.content,
                                            thinkingCount = if (event.thinkingContent.isNotBlank() && message.thinkingCount == 0) {
                                                1
                                            } else {
                                                message.thinkingCount
                                            },
                                            thinkingContent = if (event.thinkingContent.isNotBlank() && message.thinkingContent.isBlank()) {
                                                event.thinkingContent
                                            } else {
                                                message.thinkingContent
                                            },
                                            toolCalls = calls,
                                        )
                                    }
                                }
                            }

                            is StreamEvent.SessionStatus -> {
                                if (event.type == "error") throw StreamFailure(event.message, event.errorCode)
                            }

                            is StreamEvent.Failure -> throw StreamFailure(event.message, event.errorCode)

                            StreamEvent.Done, StreamEvent.Heartbeat, is StreamEvent.MessageFinished,
                            is StreamEvent.UserMessage -> Unit
                        }
                    }
                }
            }
            val answer = conversations[key]?.messages?.lastOrNull { it.id == assistantId }
            if (answer != null && hasAnswerText(answer.content)) {
                finishSend(key, assistantId, text, null)
            } else {
                when (followAnswer(key, text, baseline)) {
                    FollowAnswerResult.FOUND -> Unit
                    FollowAnswerResult.TIMEOUT -> finishSend(key, assistantId, text, null)
                    FollowAnswerResult.HIDDEN -> pauseSend(key, assistantId)
                }
            }
        } catch (e: TimeoutCancellationException) {
            finishSend(key, assistantId, text, UiError.Timeout)
        } catch (e: CancellationException) {
            throw e
        } catch (e: StreamFailure) {
            finishSend(key, assistantId, text, streamError(e.upstreamMessage, e.code))
        } catch (e: Exception) {
            finishSend(key, assistantId, text, owner.mapError(e))
        }
    }

    private suspend fun followAnswer(key: String, text: String, baseline: SendBaseline): FollowAnswerResult {
        val sessionId = conversations[key]?.sessionId?.takeIf { it.isNotBlank() }
            ?: return FollowAnswerResult.TIMEOUT
        val mapped = followAnswerInHistory(
            fetch = {
                owner.authorized { token ->
                    api.listMessages(token, sessionId, null, HISTORY_PAGE_SIZE).items
                }
            },
            sentText = text,
            baseline = baseline,
            isVisible = { isVisible(key) },
        )
        if (mapped != null) {
            update(key) { state -> state.withFetchedHistory(sessionId, mapped) }
            return FollowAnswerResult.FOUND
        }
        return if (isVisible(key)) FollowAnswerResult.TIMEOUT else FollowAnswerResult.HIDDEN
    }

    private fun pauseSend(key: String, assistantId: String) {
        val state = conversations[key] ?: return
        conversations[key] = pauseSendState(state, assistantId)
    }

    private fun finishSend(key: String, assistantId: String, text: String, error: UiError?) {
        val state = conversations[key] ?: return
        conversations[key] = finishSendState(state, assistantId, text, error)
    }

    private fun isVisible(key: String): Boolean = visibleKey == key

    private fun updateAssistant(key: String, id: String, transform: (ChatMessage) -> ChatMessage) {
        val state = conversations[key] ?: return
        val index = state.messages.indexOfLast { it.id == id }
        if (index < 0) return
        val messages = state.messages.toMutableList()
        messages[index] = transform(messages[index])
        conversations[key] = state.copy(messages = messages)
    }

    private fun elapsedSince(message: ChatMessage): Long? =
        message.timestampMs?.let { (System.currentTimeMillis() - it).coerceAtLeast(0L) }

    private fun update(key: String, transform: (ConversationState) -> ConversationState) {
        val current = conversations[key] ?: ConversationState()
        conversations[key] = transform(current)
    }

    companion object {
        const val NEW_CHAT_KEY = "new"
        private const val HISTORY_PAGE_SIZE = 50
        private const val STREAM_TIMEOUT_MS = 300_000L
    }
}
