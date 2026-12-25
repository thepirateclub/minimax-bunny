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
import kotlinx.coroutines.launch

/** Диалоги Bunny на привязанном ПК: история, отправка и потоковый ответ. */
class RcChatController internal constructor(
    context: Context,
    private val owner: BunnyController,
    private val api: RcApi = RcApi(),
    private val uploader: RcAttachmentUploader = RcAttachmentUploader(),
) : ChatUiController {
    private val appContext = context.applicationContext
    private val sessions = RcSessionsManager(context, owner, api)
    private val sentAttachments = mutableMapOf<String, List<LocalAttachment>>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val historyJobs = mutableMapOf<String, Job>()
    private val olderJobs = mutableMapOf<String, Job>()
    private val refreshJobs = mutableMapOf<String, Job>()
    private val visibility = VisibilityGate()
    private var localCounter = 0L

    private val gateway = object : RcSendGateway {
        override suspend fun sendStream(
            key: String,
            text: String,
            attachments: List<LocalAttachment>,
            onEvent: (StreamEvent) -> Unit,
        ) {
            owner.authorized { token ->
                val binding = sessions.resolveBinding(token)
                val prepared = uploadRcAttachments(appContext, uploader, token, attachments)
                api.sendMessageStream(token, sessions.deviceId(), binding, key, text, prepared)
                    .collect { onEvent(it) }
            }
        }

        override suspend fun deliverRemote(key: String, text: String) {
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
        }

        override suspend fun resumeStream(key: String, onEvent: (StreamEvent) -> Unit) {
            owner.authorized { token ->
                val binding = sessions.resolveBinding(token)
                api.resumeSessionStream(token, sessions.deviceId(), binding, key).collect { onEvent(it) }
            }
        }

        override suspend fun fetchHistory(key: String): List<CloudMessage> =
            owner.authorized { token ->
                val binding = sessions.resolveBinding(token)
                api.listMessages(token, sessions.deviceId(), binding, key, null, HISTORY_PAGE_SIZE).items
            }

        override fun mapError(e: Exception): UiError = owner.mapError(e)
    }

    private val syncGateway = object : RcSyncGateway {
        override suspend fun fetchPage(sessionId: String, before: String?): CloudPage<CloudMessage> =
            owner.authorized { token ->
                val binding = sessions.resolveBinding(token)
                api.listMessages(token, sessions.deviceId(), binding, sessionId, before, HISTORY_PAGE_SIZE)
            }

        override suspend fun fetchSession(sessionId: String): RcPcSession? =
            owner.authorized { token ->
                val binding = sessions.resolveBinding(token)
                api.getSession(token, sessions.deviceId(), binding, sessionId)
            }
    }

    private val sendFlow = RcSendFlow(
        scope = scope,
        gateway = gateway,
        stateOf = { key -> conversations[key] },
        update = { key, transform -> update(key, transform) },
        visibility = visibility,
    )

    private val sync = RcChatSync(
        scope = scope,
        gateway = syncGateway,
        stateOf = { key -> conversations[key] },
        update = { key, transform -> update(key, transform) },
        visibility = visibility,
        onSessionMeta = { _, meta -> sessions.updateSession(meta) },
        onNeedLoad = { key, sessionId -> loadHistory(key, sessionId) },
    )

    val sessionsState: RcSessionsUiState get() = sessions.state
    override val conversations = mutableStateMapOf<String, ConversationState>()
    override val supportsAttachments: Boolean = true

    fun reset() {
        sync.reset()
        sessions.reset()
        historyJobs.values.forEach { it.cancel() }
        historyJobs.clear()
        olderJobs.values.forEach { it.cancel() }
        olderJobs.clear()
        refreshJobs.values.forEach { it.cancel() }
        refreshJobs.clear()
        sendFlow.reset()
        visibility.reset()
        conversations.clear()
        sentAttachments.clear()
        localCounter = 0L
    }

    fun sessionTitle(sessionId: String?): String? = sessions.sessionTitle(sessionId)

    /** Поиск чата по ссылке из сообщения: каталог ПК, открытые диалоги и главный диалог. */
    fun findChatLink(sessionId: String): ChatLinkLookup {
        val known = buildSet {
            addAll(conversations.keys)
            owner.mainDialogId?.takeIf { it.isNotBlank() }?.let(::add)
        }
        return lookupChatLink(sessionId, sessions.state, known)
    }

    fun loadSessions() = sessions.load()

    fun loadMoreSessions() = sessions.loadMore()

    /** Обновление уже загруженного каталога без очистки списка. */
    fun refreshSessions() = sessions.refreshIfLoaded()

    /** Возврат в приложение: синхронизация открытого диалога возобновляется сразу. */
    fun onAppResumed() {
        sync.resume()
    }

    /** Уход в фон: опрос открытого диалога останавливается. */
    fun onAppBackgrounded() {
        sync.pause()
    }

    /** Сохранение проверенного главного диалога: постоянное хранилище и метка в списке. */
    fun adoptMainDialog(meta: RcPcSession) = sessions.adoptMainDialog(meta)

    override fun updateDraft(key: String, text: String) {
        update(key) { it.copy(draft = text) }
    }

    override fun ensureConversationLoaded(key: String, sessionId: String) {
        val state = conversations[key]
        if (state != null && (state.historyLoaded || state.loadingHistory)) {
            sync.requestSync(key, sessionId)
            return
        }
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
        val attachments = state.pendingAttachments
        if (text.isEmpty() && attachments.isEmpty()) return
        startSend(key, text, null, null, attachments)
    }

    override fun retry(key: String) {
        val state = conversations[key] ?: return
        if (state.sending) return
        val text = state.failedUserText ?: return
        val existingUser = state.failedUserMessageId?.takeIf { id -> state.messages.any { it.id == id } }
        val question = existingUser?.let { id -> state.messages.firstOrNull { it.id == id } }
        startSend(key, text, existingUser, state.failedAssistantMessageId, retryAttachments(key, question))
    }

    override fun stop(key: String) {
        val state = conversations[key] ?: return
        if (!state.sending) return
        sendFlow.cancel(key)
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
            pendingBusy = null,
            uploadingAttachments = false,
        )
    }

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
        val attachments = user.attachments.mapNotNull(::localAttachmentFromMessage)
        startSend(key, user.content, user.id, assistantMessageId, attachments)
    }

    override fun newChat(key: String) = Unit

    override fun setConversationVisible(key: String) {
        visibility.enter(key)
        sendFlow.resumeOnVisible(key)
        val sessionId = conversations[key]?.sessionId?.takeIf { it.isNotBlank() } ?: key
        sync.onVisible(key, sessionId)
        if (conversations[key]?.needsAnswerRefresh() == true) refreshMissingAnswer(key, "")
    }

    override fun clearConversationVisible(key: String) {
        visibility.leave(key)
        sync.onHidden(key)
        refreshJobs.remove(key)?.cancel()
        sendFlow.onHidden(key)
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
                            if (current.sending) {
                                current
                            } else {
                                current.copy(messages = mergeFetchedMessages(current.messages, fresh))
                            }
                        }
                    },
                )
                if (mapped != null) {
                    update(key) {
                        it.withFetchedHistory(resolved, mergeFetchedMessages(it.messages, mapped))
                    }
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
        existingUserId: String?,
        dropAssistantId: String?,
        attachments: List<LocalAttachment> = emptyList(),
    ) {
        val state = conversations[key] ?: ConversationState()
        sentAttachments[key] = attachments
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
                attachments = attachments.map { it.toChatAttachment() },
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
            pendingBusy = null,
            pendingAttachments = emptyList(),
            attachmentError = null,
            uploadingAttachments = attachments.isNotEmpty(),
        )
        refreshJobs.remove(key)?.cancel()
        // В занятом диалоге наш вопрос остаётся в переписке, даже если resume не пришлёт эхо.
        val baseMessages = if (newUser != null) base + newUser else base
        sendFlow.startSend(key, assistantId, text, attachments, baseMessages, baseline)
    }

    override fun addAttachment(key: String, attachment: LocalAttachment) {
        update(key) { it.withAddedAttachment(attachment) }
    }

    override fun removeAttachment(key: String, id: String) {
        update(key) { it.withoutAttachment(id) }
    }

    /** Вложение без адреса лежит на компьютере: байты читаются через шлюз по пути файла. */
    override suspend fun attachmentBytes(attachment: ChatAttachment): ByteArray? {
        val path = attachment.localPath ?: return null
        return owner.authorized { token ->
            val binding = sessions.resolveBinding(token)
            api.readFileContent(token, sessions.deviceId(), binding, path, AttachmentFiles.MAX_FILE_BYTES)
        }
    }

    /**
     * Файлы повторной отправки: из сообщения с вопросом, а если шлюз уже заменил его своим -
     * из последней отправки, пока документы телефона ещё доступны.
     */
    private fun retryAttachments(key: String, user: ChatMessage?): List<LocalAttachment> {
        val fromMessage = user?.attachments?.mapNotNull(::localAttachmentFromMessage).orEmpty()
        if (fromMessage.size == (user?.attachments?.size ?: 0)) return fromMessage
        return sentAttachments[key].orEmpty()
    }

    private fun isVisible(key: String): Boolean = visibility.isVisible(key)

    private fun elapsedSince(message: ChatMessage): Long? =
        message.timestampMs?.let { (System.currentTimeMillis() - it).coerceAtLeast(0L) }

    private fun update(key: String, transform: (ConversationState) -> ConversationState) {
        val current = conversations[key] ?: ConversationState()
        conversations[key] = transform(current)
    }

    private companion object {
        const val HISTORY_PAGE_SIZE = 50
    }
}
