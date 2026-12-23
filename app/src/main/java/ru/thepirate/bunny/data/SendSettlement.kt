package ru.thepirate.bunny.data

private fun elapsedSince(message: ChatMessage, nowMs: Long): Long? =
    message.timestampMs?.let { (nowMs - it).coerceAtLeast(0L) }

/** Итог обычной отправки: текст ответа даёт «Готово», пустой ответ без ошибки даёт «Ответа нет». */
internal fun finishSendState(
    state: ConversationState,
    assistantId: String,
    text: String,
    error: UiError?,
    nowMs: Long = System.currentTimeMillis(),
): ConversationState {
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
                    durationMs = elapsedSince(it, nowMs),
                    outcome = MessageOutcome.NO_ANSWER,
                )
            } else {
                it
            }
        }
        return state.copy(
            messages = messages,
            sending = false,
            sendError = null,
            failedUserText = null,
            failedUserMessageId = null,
            failedAssistantMessageId = null,
            refreshingAnswer = false,
        )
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
                    durationMs = elapsedSince(it, nowMs),
                    outcome = MessageOutcome.DONE,
                )
            } else {
                it
            }
        }
        return state.copy(
            messages = messages,
            sending = false,
            sendError = null,
            failedUserText = null,
            failedUserMessageId = null,
            failedAssistantMessageId = null,
            refreshingAnswer = false,
        )
    }
    val messages = if (hasPartial) {
        state.messages.map {
            if (it.id == assistantId) {
                it.copy(
                    streaming = false,
                    durationMs = elapsedSince(it, nowMs),
                    outcome = MessageOutcome.FAILED,
                )
            } else {
                it
            }
        }
    } else {
        state.messages.filterNot { it.id == assistantId }
    }
    return state.copy(
        messages = messages,
        sending = false,
        sendError = effectiveError,
        failedUserText = text,
        failedUserMessageId = pairedUser?.id,
        failedAssistantMessageId = if (hasPartial) assistantId else null,
        refreshingAnswer = false,
    )
}

/** Опрос истории остановлен из-за ухода с экрана: ответ не подтверждён, «Ответа нет» не ставим. */
internal fun pauseSendState(
    state: ConversationState,
    assistantId: String,
    nowMs: Long = System.currentTimeMillis(),
): ConversationState {
    val messages = state.messages.map {
        if (it.id == assistantId) {
            it.copy(streaming = false, durationMs = elapsedSince(it, nowMs), outcome = null)
        } else {
            it
        }
    }
    return state.copy(
        messages = messages,
        sending = false,
        sendError = null,
        failedUserText = null,
        failedUserMessageId = null,
        failedAssistantMessageId = null,
        refreshingAnswer = false,
    )
}

/** Итог ожидания в занятом диалоге ПК: успех только при настоящем новом ответе, иначе таймаут. */
internal fun busySendError(
    messages: List<ChatMessage>,
    sentText: String,
    baseline: SendBaseline,
    applierAnswered: Boolean,
): UiError? =
    if (applierAnswered || latestSentAnswer(messages, sentText, baseline) != null) null else UiError.Timeout

/** Итог отправки в занятый диалог ПК: успех только при новом ответе, ошибка сохраняет «Повторить». */
internal fun finishBusySendState(
    state: ConversationState,
    text: String,
    error: UiError?,
    delivered: Boolean,
    sawOurUser: Boolean,
    baseline: SendBaseline = SendBaseline(emptySet(), 0),
    nowMs: Long = System.currentTimeMillis(),
): ConversationState {
    val normalized = text.trim()
    val matchingUsers = state.messages.indices.filter {
        val message = state.messages[it]
        message.role == "user" && message.content.trim() == normalized
    }
    val newOurUser = matchingUsers.lastOrNull { state.messages[it].id !in baseline.ids }
    val ourUserIndex = newOurUser ?: if (sawOurUser) matchingUsers.lastOrNull() else null
    val lastAssistantIndex = state.messages.indexOfLast { it.role == "assistant" }
    val currentTurnHasAssistant = ourUserIndex != null && lastAssistantIndex > ourUserIndex
    val streamingIndex = state.messages.indexOfLast { it.streaming }
    val messages = state.messages.mapIndexed { index, message ->
        when {
            message.streaming -> message.copy(
                streaming = false,
                durationMs = elapsedSince(message, nowMs),
                outcome = when {
                    error != null -> MessageOutcome.FAILED
                    hasAnswerText(message.content) -> MessageOutcome.DONE
                    else -> null
                },
            )
            message.role == "assistant" && message.outcome == MessageOutcome.DONE &&
                !hasAnswerText(message.content) -> message.copy(outcome = null)
            message.role == "assistant" && error != null && index == lastAssistantIndex &&
                currentTurnHasAssistant &&
                (message.outcome == null || message.outcome == MessageOutcome.NO_ANSWER) ->
                message.copy(outcome = MessageOutcome.FAILED)
            message.role == "assistant" && message.outcome == null && hasAnswerText(message.content) ->
                message.copy(outcome = MessageOutcome.DONE)
            else -> message
        }
    }
    val targetIndex = when {
        error == null -> null
        (delivered || sawOurUser) && streamingIndex >= 0 &&
            ourUserIndex != null && streamingIndex > ourUserIndex &&
            messages[streamingIndex].outcome == MessageOutcome.FAILED -> streamingIndex
        (delivered || sawOurUser) && currentTurnHasAssistant &&
            messages[lastAssistantIndex].outcome == MessageOutcome.FAILED -> lastAssistantIndex
        else -> null
    }
    val failureTarget = targetIndex?.let { messages[it].id }
    return if (error == null) {
        state.copy(
            messages = messages,
            sending = false,
            sendError = null,
            failedUserText = null,
            failedUserMessageId = null,
            failedAssistantMessageId = null,
            refreshingAnswer = false,
        )
    } else {
        state.copy(
            messages = messages,
            sending = false,
            sendError = error,
            failedUserText = if (delivered || sawOurUser) null else text,
            failedUserMessageId = null,
            failedAssistantMessageId = failureTarget,
            refreshingAnswer = false,
        )
    }
}
