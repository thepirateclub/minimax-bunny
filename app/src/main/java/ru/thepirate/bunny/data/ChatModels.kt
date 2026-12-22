package ru.thepirate.bunny.data

sealed interface ModelsUiState {
    data object Idle : ModelsUiState
    data object Loading : ModelsUiState
    data class Ready(val models: List<CloudModel>) : ModelsUiState
    data class Failed(val error: UiError) : ModelsUiState
}

data class ChatToolCall(
    val id: String,
    val name: String,
    val status: String?,
    val args: String?,
)

data class ChatMessage(
    val id: String,
    val role: String,
    val content: String,
    val thinkingCount: Int = 0,
    val toolCalls: List<ChatToolCall> = emptyList(),
    val timestampMs: Long? = null,
    val durationMs: Long? = null,
    val streaming: Boolean = false,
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
    val draft: String = "",
)
