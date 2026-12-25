package ru.thepirate.bunny.data

/** Преобразования сообщений и вызовов инструментов облачного чата в состояние экрана. */
internal fun upsertToolCall(calls: List<ChatToolCall>, update: StreamToolCall): List<ChatToolCall> {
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
        result = update.result ?: existing?.result,
    )
    return if (index >= 0) {
        calls.toMutableList().also { it[index] = merged }
    } else {
        calls + merged
    }
}

internal fun toChatToolCall(call: StreamToolCall, fallbackId: String): ChatToolCall {
    val id = call.id?.takeIf { it.isNotBlank() }
        ?: call.name?.takeIf { it.isNotBlank() }
        ?: fallbackId
    return ChatToolCall(
        id = id,
        name = call.name.orEmpty(),
        status = call.status,
        args = call.args,
        result = call.result,
    )
}

internal fun mapHistoryMessage(message: CloudMessage): ChatMessage? {
    val role = message.role.lowercase()
    if (role != "user" && role != "assistant") return null
    val content = message.content.trim()
    if (role == "user") {
        if (content.isEmpty() && message.attachments.isEmpty()) return null
        return ChatMessage(
            id = message.msgId,
            role = "user",
            content = content,
            timestampMs = message.timestampMs,
            attachments = message.attachments,
        )
    }
    val calls = message.toolCalls.mapIndexed { index, call ->
        ChatToolCall(
            id = call.toolCallId.ifBlank { "tc-${message.msgId}-$index" },
            name = call.toolName,
            status = normalizeToolStatus(call.status),
            args = call.args,
            result = call.result,
        )
    }
    if (content.isEmpty() && message.thinkingContent.isBlank() && calls.isEmpty() &&
        message.attachments.isEmpty()
    ) {
        return null
    }
    return ChatMessage(
        id = message.msgId,
        role = "assistant",
        content = content,
        thinkingCount = if (message.thinkingContent.isNotBlank()) 1 else 0,
        thinkingContent = message.thinkingContent,
        toolCalls = calls,
        timestampMs = message.timestampMs,
        outcome = if (hasAnswerText(content)) MessageOutcome.DONE else null,
        attachments = message.attachments,
    )
}

internal fun streamError(message: String?, code: Int?): UiError {
    val text = message?.trim().orEmpty()
    if (text.isNotEmpty()) return UiError.Upstream(text)
    if (code != null) return UiError.Server(code)
    return UiError.Unknown
}

internal class StreamFailure(val upstreamMessage: String?, val code: Int?) : Exception()
