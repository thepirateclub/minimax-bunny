package ru.thepirate.bunny.data

data class ChatToolCall(
    val id: String,
    val name: String,
    val status: String?,
    val args: String?,
    val result: String? = null,
)

/** Чем закончился ответ Bunny: итог, понятный человеку. */
enum class MessageOutcome { DONE, FAILED, STOPPED, NO_ANSWER }

data class ChatMessage(
    val id: String,
    val role: String,
    val content: String,
    val thinkingCount: Int = 0,
    val thinkingContent: String = "",
    val toolCalls: List<ChatToolCall> = emptyList(),
    val timestampMs: Long? = null,
    val durationMs: Long? = null,
    val streaming: Boolean = false,
    val outcome: MessageOutcome? = null,
    val attachments: List<ChatAttachment> = emptyList(),
)

/** Ожидание ответа в занятом диалоге ПК, приостановленное уходом с экрана. */
data class PendingBusyWait(
    val text: String,
    val baseline: SendBaseline,
    val delivered: Boolean = false,
    val sawOurUser: Boolean = false,
)

/** Отправка в облачный чат, остановленная выбранной моделью ПК. */
data class BlockedModelSend(
    val text: String,
    val knownSessionId: String?,
    val existingUserMessageId: String?,
    val dropAssistantId: String?,
)

data class ConversationState(
    val sessionId: String? = null,
    val messages: List<ChatMessage> = emptyList(),
    val historyLoaded: Boolean = false,
    val loadingHistory: Boolean = false,
    val historyError: UiError? = null,
    val nextCursor: String? = null,
    val hasMore: Boolean = false,
    val loadingOlder: Boolean = false,
    val olderError: UiError? = null,
    val sending: Boolean = false,
    val sendError: UiError? = null,
    val failedUserText: String? = null,
    val failedUserMessageId: String? = null,
    val failedAssistantMessageId: String? = null,
    val refreshingAnswer: Boolean = false,
    val pendingBusy: PendingBusyWait? = null,
    val draft: String = "",
    val pendingAttachments: List<LocalAttachment> = emptyList(),
    val attachmentError: UiError? = null,
    val uploadingAttachments: Boolean = false,
    val blockedModel: CloudModel? = null,
    val blockedSend: BlockedModelSend? = null,
    val remoteRunning: Boolean = false,
    val remoteStatusType: Int? = null,
    val remoteStatusMessage: String? = null,
    val remoteUpdatedAtMs: Long? = null,
)
