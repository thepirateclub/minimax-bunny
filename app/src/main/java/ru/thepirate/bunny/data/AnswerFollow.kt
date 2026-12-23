package ru.thepirate.bunny.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

private const val FOLLOW_ATTEMPTS = 60
private const val FOLLOW_DELAY_MS = 2_000L
private const val REFRESH_ATTEMPTS = 15
private const val REFRESH_DELAY_MS = 2_000L

/** Чем закончился опрос истории после закрытия потока. */
internal enum class FollowAnswerResult { FOUND, TIMEOUT, HIDDEN }

/**
 * Поток закрылся раньше, чем пришёл текст ответа: проверяем историю тем же запросом,
 * пока не появится новый ответ ассистента с настоящим текстом. При уходе с экрана опрос прекращается.
 */
internal suspend fun followAnswerInHistory(
    fetch: suspend () -> List<CloudMessage>,
    sentText: String,
    baseline: SendBaseline,
    isVisible: () -> Boolean = { true },
    attempts: Int = FOLLOW_ATTEMPTS,
    delayMs: Long = FOLLOW_DELAY_MS,
): List<ChatMessage>? {
    var attempt = 0
    while (attempt < attempts) {
        if (!isVisible()) return null
        delay(delayMs)
        if (!isVisible()) return null
        attempt++
        val mapped = fetch().mapNotNull { mapHistoryMessage(it) }.distinctBy { it.id }
        if (latestSentAnswer(mapped, sentText, baseline) != null) return mapped
    }
    return null
}

/**
 * Повторяет запрос resume в занятом диалоге ПК, пока не появится ответ.
 * При уходе с экрана запросы прекращаются: функция возвращает false без лишних обращений.
 */
internal suspend fun resumeBusyDialog(
    attempts: Int,
    delayMs: Long,
    isVisible: () -> Boolean,
    isAnswered: () -> Boolean,
    fetch: suspend () -> Unit,
): Boolean {
    var attempt = 0
    while (attempt < attempts && !isAnswered()) {
        if (!isVisible()) return false
        attempt++
        fetch()
        if (!isAnswered() && attempt < attempts) {
            if (!isVisible()) return false
            delay(delayMs)
        }
    }
    return isAnswered()
}

/**
 * Последнее сообщение - шаг ассистента без текста: ответ мог ещё не сохраниться.
 * Проверка не зависит от historyLoaded: у нового облачного чата история не загружена,
 * но после паузы ожидание и обновление истории должны продолжиться.
 */
internal fun ConversationState.needsAnswerRefresh(): Boolean {
    if (sending || loadingHistory) return false
    val last = messages.lastOrNull() ?: return false
    return last.role == "assistant" && !last.streaming &&
        !hasAnswerText(last.content) && last.outcome == null
}

/**
 * Видимое ожидание ответа при открытии истории: обновляем переписку, пока последний ответ
 * не получит текст. Промежуточные шаги сразу отдаются на экран. null - ответа нет или экран скрыт.
 */
internal suspend fun refreshAnswerInHistory(
    fetch: suspend () -> List<CloudMessage>,
    isVisible: () -> Boolean,
    onProgress: (List<ChatMessage>) -> Unit,
    attempts: Int = REFRESH_ATTEMPTS,
    delayMs: Long = REFRESH_DELAY_MS,
): List<ChatMessage>? {
    var attempt = 0
    while (attempt < attempts) {
        if (!isVisible()) return null
        delay(delayMs)
        if (!isVisible()) return null
        attempt++
        val mapped = try {
            fetch().mapNotNull { mapHistoryMessage(it) }.distinctBy { it.id }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        } ?: continue
        if (mapped.isNotEmpty()) onProgress(mapped)
        val last = mapped.lastOrNull()
        if (last != null && last.role == "assistant" && hasAnswerText(last.content)) return mapped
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
        refreshingAnswer = false,
        pendingBusy = null,
    )

/** Опрос истории завершился без ответа: последний шаг честно получает итог «Ответа нет». */
internal fun ConversationState.withNoAnswer(messageId: String): ConversationState = copy(
    messages = messages.map {
        if (it.id == messageId && it.role == "assistant" && !hasAnswerText(it.content)) {
            it.copy(streaming = false, outcome = MessageOutcome.NO_ANSWER)
        } else {
            it
        }
    },
    refreshingAnswer = false,
)
