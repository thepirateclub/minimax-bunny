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
            pendingBusy = null,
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
            pendingBusy = null,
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
        pendingBusy = null,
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
        pendingBusy = null,
    )
}

/** Ожидание resume в занятом диалоге ПК остановлено уходом с экрана: поток не держим, ждём возврата. */
internal fun pauseBusySendState(
    state: ConversationState,
    pending: PendingBusyWait? = state.pendingBusy,
    nowMs: Long = System.currentTimeMillis(),
): ConversationState {
    val messages = state.messages.map {
        if (it.streaming) {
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
        pendingBusy = pending,
    )
}

/** Возврат на экран с приостановленным ожиданием занятого ПК: снова показываем ожидание. */
internal fun ConversationState.beginBusyResume(): ConversationState = copy(
    sending = true,
    sendError = null,
    failedUserText = null,
    failedUserMessageId = null,
    failedAssistantMessageId = null,
)

/** Приостановленное ожидание занятого ПК, которое нужно продолжить при возврате на экран. */
internal fun ConversationState.hasPausedBusyWait(): Boolean =
    pendingBusy != null && !sending && !loadingHistory

/** Итог ожидания в занятом диалоге ПК: успех только при настоящем новом ответе, иначе таймаут. */
internal fun busySendError(
    messages: List<ChatMessage>,
    sentText: String,
    baseline: SendBaseline,
    applierAnswered: Boolean,
): UiError? =
    if (applierAnswered || latestSentAnswer(messages, sentText, baseline) != null) null else UiError.Timeout

/**
 * Итог отправки в занятый диалог ПК: успех только при новом ответе, ошибка сохраняет текст
 * вопроса и «Повторить». Наш вопрос остаётся видимым в переписке даже без шага ассистента.
 */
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
    val existingQuestion = state.messages.indexOfLast {
        it.role == "user" && it.content.trim() == normalized &&
            (it.id !in baseline.ids || it.id == baseline.anchorId)
    }
    val withQuestion = if (existingQuestion >= 0) {
        state.messages
    } else {
        state.messages + ChatMessage(
            id = freshBusyUserId(state.messages),
            role = "user",
            content = text,
            timestampMs = nowMs,
        )
    }
    val ourUserIndex = if (existingQuestion >= 0) existingQuestion else withQuestion.lastIndex
    val lastAssistantIndex = withQuestion.indexOfLast { it.role == "assistant" }
    val currentTurnHasAssistant = lastAssistantIndex > ourUserIndex
    val streamingIndex = withQuestion.indexOfLast { it.streaming }
    val sentSignal = delivered || sawOurUser
    val messages = withQuestion.mapIndexed { index, message ->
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
        sentSignal && streamingIndex >= 0 && streamingIndex > ourUserIndex &&
            messages[streamingIndex].outcome == MessageOutcome.FAILED -> streamingIndex
        sentSignal && currentTurnHasAssistant &&
            messages[lastAssistantIndex].outcome == MessageOutcome.FAILED -> lastAssistantIndex
        else -> null
    }
    val failureTarget = targetIndex?.let { messages[it].id }
    val questionId = messages.getOrNull(ourUserIndex)?.id
    return if (error == null) {
        state.copy(
            messages = messages,
            sending = false,
            sendError = null,
            failedUserText = null,
            failedUserMessageId = null,
            failedAssistantMessageId = null,
            refreshingAnswer = false,
            pendingBusy = null,
        )
    } else {
        state.copy(
            messages = messages,
            sending = false,
            sendError = error,
            failedUserText = text,
            failedUserMessageId = questionId,
            failedAssistantMessageId = failureTarget,
            refreshingAnswer = false,
            pendingBusy = null,
        )
    }
}

private fun freshBusyUserId(messages: List<ChatMessage>): String {
    val ids = messages.map { it.id }.toSet()
    if ("local-u-busy" !in ids) return "local-u-busy"
    var suffix = 1
    while ("local-u-busy-$suffix" in ids) suffix++
    return "local-u-busy-$suffix"
}
