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

internal class NotBoundException : Exception("no_pc_binding")

sealed interface RcSessionsUiState {
    data object Idle : RcSessionsUiState
    data object Loading : RcSessionsUiState
    data class Ready(
        val sessions: List<RcPcSession>,
        val nextCursor: String?,
        val hasMore: Boolean,
        val loadingMore: Boolean = false,
        val moreError: UiError? = null,
    ) : RcSessionsUiState
    data class Failed(val error: UiError) : RcSessionsUiState
}

/** Диалоги Bunny на привязанном ПК: список, история, отправка и потоковый ответ. */
class RcChatController internal constructor(
    context: Context,
    private val owner: BunnyController,
    private val api: RcApi = RcApi(),
) : ChatUiController {
    private val appContext = context.applicationContext
    private val catalog = RcSessionCatalog(api)

    /** Ручной выбор ID главного диалога ПК (запасной путь без ссылок на назначения). */
    val mainDialog = RcMainDialogController(appContext, owner, api)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val historyJobs = mutableMapOf<String, Job>()
    private val olderJobs = mutableMapOf<String, Job>()
    private val sendJobs = mutableMapOf<String, Job>()
    private var sessionsJob: Job? = null
    private var localCounter = 0L

    @Volatile
    private var bindingId: Long? = null

    var sessionsState by mutableStateOf<RcSessionsUiState>(RcSessionsUiState.Idle)
        private set
    override val conversations = mutableStateMapOf<String, ConversationState>()
    override val supportsRegenerate: Boolean = false

    fun reset() {
        sessionsJob?.cancel()
        sessionsJob = null
        historyJobs.values.forEach { it.cancel() }
        historyJobs.clear()
        olderJobs.values.forEach { it.cancel() }
        olderJobs.clear()
        sendJobs.values.forEach { it.cancel() }
        sendJobs.clear()
        conversations.clear()
        sessionsState = RcSessionsUiState.Idle
        bindingId = null
        localCounter = 0L
        mainDialog.reset()
    }

    fun sessionTitle(sessionId: String?): String? {
        if (sessionId == null) return null
        val state = sessionsState as? RcSessionsUiState.Ready ?: return null
        return state.sessions.firstOrNull { it.sessionId == sessionId }?.title?.takeIf { it.isNotBlank() }
    }

    fun loadSessions() {
        if (owner.authState !is AuthUiState.LoggedIn) return
        sessionsJob?.cancel()
        sessionsState = RcSessionsUiState.Loading
        sessionsJob = scope.launch {
            try {
                val page = owner.authorized { token -> fetchSessions(token, null) }
                sessionsState = RcSessionsUiState.Ready(page.items, page.nextCursor, page.hasMore)
                owner.rcCheck.onSessionsLoaded(page.items)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                sessionsState = RcSessionsUiState.Failed(owner.mapError(e))
            }
        }
    }

    fun loadMoreSessions() {
        val current = sessionsState as? RcSessionsUiState.Ready ?: return
        if (current.loadingMore || !current.hasMore || current.nextCursor == null) return
        sessionsJob?.cancel()
        sessionsState = current.copy(loadingMore = true, moreError = null)
        sessionsJob = scope.launch {
            try {
                val page = owner.authorized { token -> fetchSessions(token, current.nextCursor) }
                val merged = (current.sessions + page.items).distinctBy { it.sessionId }
                val advanced = merged.size > current.sessions.size
                sessionsState = current.copy(
                    sessions = merged,
                    nextCursor = if (advanced) page.nextCursor else null,
                    hasMore = page.hasMore && advanced,
                    loadingMore = false,
                    moreError = null,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                sessionsState = current.copy(loadingMore = false, moreError = owner.mapError(e))
            }
        }
    }

    /** Проверка и сохранение ID главного диалога из ручного ввода. */
    fun checkManualMainId(rawId: String) {
        mainDialog.check(rawId) { meta -> adoptMainDialog(meta) }
    }

    private fun adoptMainDialog(meta: RcPcSession) {
        val current = sessionsState as? RcSessionsUiState.Ready
        if (current == null) {
            loadSessions()
            return
        }
        val merged = (current.sessions.filterNot { it.sessionId == meta.sessionId } + meta)
            .map { if (it.sessionId == meta.sessionId) it.copy(isMain = true) else it.copy(isMain = false) }
            .sortedWith(
                compareByDescending<RcPcSession> { it.isMain }
                    .thenByDescending { it.updatedAtMs ?: Long.MIN_VALUE }
                    .thenBy { it.title.lowercase() },
            )
        sessionsState = current.copy(sessions = merged)
        owner.rcCheck.onSessionsLoaded(merged)
    }

    private suspend fun fetchSessions(token: String, cursor: String?): CloudPage<RcPcSession> {
        val binding = resolveBinding(token)
        if (cursor != null) return api.listSessions(token, deviceId(), binding, cursor)
        val sessions = catalog.load(token, deviceId(), binding, mainDialog.manualMainId)
        return CloudPage(sessions, null, false)
    }

    private suspend fun resolveBinding(token: String): Long {
        bindingId?.let { return it }
        val bindings = api.listConsumerBindings(token, deviceId(), RcController.CONSUMER_TYPE)
        val chosen = bindings.firstOrNull { it.online == true } ?: bindings.firstOrNull()
        val id = chosen?.bindingId ?: throw NotBoundException()
        bindingId = id
        return id
    }

    private fun deviceId(): String = RcIdentity.deviceId(appContext)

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
                    val binding = resolveBinding(token)
                    api.listMessages(token, deviceId(), binding, sessionId, null, HISTORY_PAGE_SIZE)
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
                    val binding = resolveBinding(token)
                    api.listMessages(token, deviceId(), binding, sessionId, cursor, HISTORY_PAGE_SIZE)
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
        val hasPartial = streaming != null && (
            streaming.content.isNotBlank() || streaming.toolCalls.isNotEmpty() || streaming.thinkingCount > 0
            )
        val messages = when {
            streaming == null -> fresh.messages
            hasPartial -> fresh.messages.map {
                if (it.id == streaming.id) it.copy(streaming = false, durationMs = elapsedSince(it)) else it
            }
            else -> fresh.messages.filterNot { it.id == streaming.id }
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
                    val binding = resolveBinding(token)
                    api.sendMessageStream(token, deviceId(), binding, key, text).collect { event ->
                        update(key) { state -> applier.applyDirect(state, assistantId, event) }
                    }
                }
            }
            finishSend(key, assistantId, text, null)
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
                        deviceId = deviceId(),
                        bindingId = resolveBinding(token),
                        sessionId = key,
                        content = text,
                        senderSessionId = "rc-phone:" + deviceId(),
                        senderDeviceName = RcIdentity.deviceName(),
                    )
                }
                delivered = true
                var attempt = 0
                while (attempt < RESUME_ATTEMPTS && !applier.answered) {
                    attempt++
                    owner.authorized { token ->
                        val binding = resolveBinding(token)
                        api.resumeSessionStream(token, deviceId(), binding, key).collect { event ->
                            update(key) { state -> applier.applyResume(state, event) }
                        }
                    }
                    if (!applier.answered && attempt < RESUME_ATTEMPTS) delay(RESUME_RETRY_DELAY_MS)
                }
            }
            if (applier.answered) {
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
            finishBusySend(key, text, owner.mapError(e), delivered, applier.sawOurUser)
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
                if (it.id == assistantId) {
                    it.copy(streaming = false, durationMs = elapsedSince(it))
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
        val effectiveError = error ?: UiError.InvalidResponse
        val messages = if (hasPartial) {
            state.messages.map {
                if (it.id == assistantId) {
                    it.copy(streaming = false, durationMs = elapsedSince(it))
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
        val messages = state.messages.map {
            if (it.streaming) it.copy(streaming = false, durationMs = elapsedSince(it)) else it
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
                failedAssistantMessageId = null,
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
