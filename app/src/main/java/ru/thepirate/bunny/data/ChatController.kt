package ru.thepirate.bunny.data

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

/** Состояние общего чата с Bunny и переписки в старых облачных чатах. */
class ChatController internal constructor(
    private val owner: BunnyController,
    private val api: CloudApi,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val historyJobs = mutableMapOf<String, Job>()
    private val olderJobs = mutableMapOf<String, Job>()
    private val sendJobs = mutableMapOf<String, Job>()
    private var modelsJob: Job? = null
    private var localCounter = 0L

    var modelsState by mutableStateOf<ModelsUiState>(ModelsUiState.Idle)
        private set
    var selectedModel by mutableStateOf<CloudModel?>(null)
        private set
    val conversations = mutableStateMapOf<String, ConversationState>()

    /** Сброс при выходе из аккаунта или истечении входа. */
    fun reset() {
        modelsJob?.cancel()
        modelsJob = null
        historyJobs.values.forEach { it.cancel() }
        historyJobs.clear()
        olderJobs.values.forEach { it.cancel() }
        olderJobs.clear()
        sendJobs.values.forEach { it.cancel() }
        sendJobs.clear()
        conversations.clear()
        modelsState = ModelsUiState.Idle
        selectedModel = null
        localCounter = 0L
    }

    fun ensureModelsLoaded() {
        if (modelsState is ModelsUiState.Idle) loadModels()
    }

    fun loadModels() {
        if (owner.authState !is AuthUiState.LoggedIn) return
        modelsJob?.cancel()
        modelsState = ModelsUiState.Loading
        modelsJob = scope.launch {
            try {
                val models = owner.authorized { token -> api.listModels(token) }
                val current = selectedModel
                val nextSelected = models.firstOrNull {
                    current != null && it.providerId == current.providerId && it.modelId == current.modelId
                } ?: models.firstOrNull { it.selected } ?: models.firstOrNull()
                selectedModel = nextSelected
                modelsState = ModelsUiState.Ready(models)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                modelsState = ModelsUiState.Failed(owner.mapError(e))
            }
        }
    }

    fun selectModel(model: CloudModel) {
        if (conversations.values.any { it.sending }) return
        selectedModel = model
    }

    fun updateDraft(key: String, text: String) {
        update(key) { it.copy(draft = text) }
    }

    fun ensureConversationLoaded(key: String, sessionId: String) {
        val state = conversations[key]
        if (state != null && (state.historyLoaded || state.loadingHistory)) return
        loadHistory(key, sessionId)
    }

    fun loadHistory(key: String, sessionId: String) {
        if (sessionId.isBlank()) {
            update(key) { it.copy(historyError = UiError.InvalidResponse, historyLoaded = true) }
            return
        }
        historyJobs[key]?.cancel()
        update(key) { it.copy(loadingHistory = true, historyError = null) }
        historyJobs[key] = scope.launch {
            try {
                val page = owner.authorized { token ->
                    api.listMessages(token, sessionId, null, HISTORY_PAGE_SIZE)
                }
                val mapped = page.items.mapNotNull { mapHistory(it) }.distinctBy { it.id }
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

    fun loadOlder(key: String, sessionId: String) {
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
                val mapped = page.items.mapNotNull { mapHistory(it) }.distinctBy { it.id }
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

    fun sendMessage(key: String, knownSessionId: String? = null) {
        val state = conversations[key] ?: ConversationState()
        if (state.sending) return
        if (knownSessionId != null && (!state.historyLoaded || state.sessionId != knownSessionId)) return
        val text = state.draft.trim()
        if (text.isEmpty()) return
        startSend(key, text, knownSessionId, null, null)
    }

    fun retry(key: String) {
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

    /** Останавливает ответ: частичный текст остаётся, пустой placeholder убирается. */
    fun stop(key: String) {
        val state = conversations[key] ?: return
        if (!state.sending) return
        sendJobs.remove(key)?.cancel()
        val fresh = conversations[key] ?: state
        val streaming = fresh.messages.lastOrNull { it.streaming }
        val messages = if (streaming == null) {
            fresh.messages
        } else if (streaming.content.isNotBlank() || streaming.toolCalls.isNotEmpty() || streaming.thinkingCount > 0) {
            fresh.messages.map {
                if (it.id == streaming.id) it.copy(streaming = false) else it
            }
        } else {
            fresh.messages.filterNot { it.id == streaming.id }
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

    private fun startSend(
        key: String,
        text: String,
        knownSessionId: String?,
        existingUserMessageId: String?,
        dropAssistantId: String?,
    ) {
        val state = conversations[key] ?: ConversationState()
        val model = selectedModel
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
        conversations[key] = state.copy(
            sessionId = state.sessionId?.takeIf { it.isNotBlank() } ?: knownSessionId,
            messages = messages,
            draft = if (existingUser != null) state.draft else "",
            sending = true,
            sendError = null,
            failedUserText = null,
            failedUserMessageId = null,
            failedAssistantMessageId = null,
        )
        sendJobs[key]?.cancel()
        val job = scope.launch {
            try {
                runSend(key, assistantId, text, model)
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
                                if (!thinkingOpen) {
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
            finishSend(key, assistantId, text, null)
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

    private fun finishSend(key: String, assistantId: String, text: String, error: UiError?) {
        val state = conversations[key] ?: return
        val assistantIndex = state.messages.indexOfLast { it.id == assistantId }
        val assistant = if (assistantIndex >= 0) state.messages[assistantIndex] else null
        val pairedUser = if (assistantIndex > 0) {
            state.messages.getOrNull(assistantIndex - 1)?.takeIf { it.role == "user" }
        } else {
            null
        }
        val hasPartial = assistant != null && (
            assistant.content.isNotBlank() || assistant.toolCalls.isNotEmpty() || assistant.thinkingCount > 0
        )
        if (error == null && hasPartial) {
            val messages = state.messages.map {
                if (it.id == assistantId) it.copy(streaming = false) else it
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
        val effectiveError = error ?: UiError.InvalidResponse
        val messages = if (hasPartial) {
            state.messages.map {
                if (it.id == assistantId) it.copy(streaming = false) else it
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

    private fun updateAssistant(key: String, id: String, transform: (ChatMessage) -> ChatMessage) {
        val state = conversations[key] ?: return
        val index = state.messages.indexOfLast { it.id == id }
        if (index < 0) return
        val messages = state.messages.toMutableList()
        messages[index] = transform(messages[index])
        conversations[key] = state.copy(messages = messages)
    }

    private fun upsertToolCall(calls: List<ChatToolCall>, update: StreamToolCall): List<ChatToolCall> {
        val id = update.id?.takeIf { it.isNotBlank() }
            ?: update.name?.takeIf { it.isNotBlank() }
            ?: return calls
        val index = calls.indexOfLast { it.id == id }
        val existing = if (index >= 0) calls[index] else null
        val args = when {
            update.argsDelta != null -> existing?.args.orEmpty() + update.argsDelta
            update.args != null -> update.args
            else -> existing?.args
        }
        val merged = ChatToolCall(
            id = id,
            name = update.name?.takeIf { it.isNotBlank() } ?: existing?.name.orEmpty(),
            status = update.status ?: existing?.status,
            args = args,
        )
        return if (index >= 0) {
            calls.toMutableList().also { it[index] = merged }
        } else {
            calls + merged
        }
    }

    private fun toChatToolCall(call: StreamToolCall, fallbackId: String): ChatToolCall {
        val id = call.id?.takeIf { it.isNotBlank() }
            ?: call.name?.takeIf { it.isNotBlank() }
            ?: fallbackId
        return ChatToolCall(
            id = id,
            name = call.name.orEmpty(),
            status = call.status,
            args = call.args,
        )
    }

    private fun mapHistory(message: CloudMessage): ChatMessage? {
        val role = message.role.lowercase()
        if (role != "user" && role != "assistant") return null
        val content = message.content.trim()
        if (role == "user") {
            if (content.isEmpty()) return null
            return ChatMessage(
                id = message.msgId,
                role = "user",
                content = content,
                timestampMs = message.timestampMs,
            )
        }
        val calls = message.toolCalls.mapIndexed { index, call ->
            ChatToolCall(
                id = call.toolCallId.ifBlank { "tc-${message.msgId}-$index" },
                name = call.toolName,
                status = normalizeToolStatus(call.status),
                args = call.args,
            )
        }
        if (content.isEmpty() && message.thinkingContent.isBlank() && calls.isEmpty()) return null
        return ChatMessage(
            id = message.msgId,
            role = "assistant",
            content = content,
            thinkingCount = if (message.thinkingContent.isNotBlank()) 1 else 0,
            toolCalls = calls,
            timestampMs = message.timestampMs,
        )
    }

    private fun streamError(message: String?, code: Int?): UiError {
        val text = message?.trim().orEmpty()
        if (text.isNotEmpty()) return UiError.Upstream(text)
        if (code != null) return UiError.Server(code)
        return UiError.Unknown
    }

    private fun update(key: String, transform: (ConversationState) -> ConversationState) {
        val current = conversations[key] ?: ConversationState()
        conversations[key] = transform(current)
    }

    private class StreamFailure(val upstreamMessage: String?, val code: Int?) : Exception()

    companion object {
        const val NEW_CHAT_KEY = "new"
        private const val HISTORY_PAGE_SIZE = 50
        private const val STREAM_TIMEOUT_MS = 300_000L
    }
}
