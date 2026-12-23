package ru.thepirate.bunny.data

import kotlinx.coroutines.delay

private const val FOLLOW_ATTEMPTS = 60
private const val FOLLOW_DELAY_MS = 2_000L

/**
 * Поток закрылся раньше, чем пришёл текст ответа: проверяем историю тем же запросом,
 * пока не появится новый ответ ассистента с настоящим текстом. Возвращает готовую переписку или null.
 */
internal suspend fun followAnswerInHistory(
    fetch: suspend () -> List<CloudMessage>,
    sentText: String,
    baselineIds: Set<String>,
    attempts: Int = FOLLOW_ATTEMPTS,
    delayMs: Long = FOLLOW_DELAY_MS,
): List<ChatMessage>? {
    var attempt = 0
    while (attempt < attempts) {
        attempt++
        delay(delayMs)
        val mapped = fetch().mapNotNull { mapHistoryMessage(it) }.distinctBy { it.id }
        if (latestSentAnswer(mapped, sentText, baselineIds) != null) return mapped
    }
    return null
}

/** Применяет свежую историю после ожидания ответа: переписка готова, отправка завершена. */
internal fun ConversationState.withFetchedHistory(key: String, messages: List<ChatMessage>): ConversationState =
    copy(
        sessionId = key,
        messages = messages,
        historyLoaded = true,
        loadingHistory = false,
        historyError = null,
        sending = false,
        sendError = null,
        failedUserText = null,
        failedUserMessageId = null,
        failedAssistantMessageId = null,
    )
