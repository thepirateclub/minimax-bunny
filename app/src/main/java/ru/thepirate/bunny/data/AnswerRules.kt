package ru.thepirate.bunny.data

/** Настоящий текст ответа Bunny: пустой текст и одни служебные теги ответом не считаются. */
fun hasAnswerText(content: String): Boolean = stripFinalTags(content).isNotBlank()

/** Итог завершившегося без ошибки потока: только реальный текст означает «Готово». */
internal fun answerOutcome(content: String): MessageOutcome =
    if (hasAnswerText(content)) MessageOutcome.DONE else MessageOutcome.NO_ANSWER

/** Что уже было в переписке до отправки: id сообщений, прошлые вхождения вопроса, якорь и время старта. */
internal data class SendBaseline(
    val ids: Set<String>,
    val userMatches: Int,
    val anchorId: String? = null,
    val startedAtMs: Long? = null,
)

/** Снимок переписки до отправки: якорь и время нужны, когда повторяем уже существующий вопрос. */
internal fun sendBaseline(
    messages: List<ChatMessage>,
    sentText: String,
    anchorId: String? = null,
    startedAtMs: Long? = null,
    extraIds: Set<String> = emptySet(),
): SendBaseline {
    val normalized = sentText.trim()
    return SendBaseline(
        ids = messages.map { it.id }.toSet() + extraIds,
        userMatches = messages.count { it.role == "user" && it.content.trim() == normalized },
        anchorId = anchorId,
        startedAtMs = startedAtMs,
    )
}

/**
 * Новый ответ на отправленный вопрос: текст ассистента после вопроса из этой отправки
 * и с идентификатором, которого не было до неё. Если нового вхождения вопроса в истории нет,
 * старый ответ не подставляется. Для повтора ответ должен быть не старше начала отправки.
 */
internal fun latestSentAnswer(
    messages: List<ChatMessage>,
    sentText: String,
    baseline: SendBaseline,
): ChatMessage? {
    val normalized = sentText.trim()
    val userIndices = messages.indices.filter {
        val message = messages[it]
        message.role == "user" && message.content.trim() == normalized
    }
    if (userIndices.isEmpty()) return null
    val anchor = anchorIndex(messages, userIndices, baseline) ?: return null
    return messages.drop(anchor + 1).lastOrNull {
        it.role == "assistant" && hasAnswerText(it.content) && it.id !in baseline.ids &&
            isFreshAnswer(it, baseline)
    }
}

private fun anchorIndex(
    messages: List<ChatMessage>,
    userIndices: List<Int>,
    baseline: SendBaseline,
): Int? {
    val anchorId = baseline.anchorId
    if (anchorId == null) {
        return if (userIndices.size > baseline.userMatches) userIndices.last() else null
    }
    val exact = userIndices.lastOrNull { messages[it].id == anchorId }
    if (exact != null) return exact
    val fresh = userIndices.lastOrNull { messages[it].id !in baseline.ids } ?: return null
    return if (userIndices.size >= baseline.userMatches) fresh else null
}

/**
 * Серверные метки времени приходят с точностью до секунды, а время старта отправки
 * считается в миллисекундах. Старт округляем вниз до секунды: новый ответ, сохранённый
 * в ту же секунду, не должен отбрасываться, а прежний частичный ответ из прошлых секунд - отбрасывается.
 */
private fun isFreshAnswer(message: ChatMessage, baseline: SendBaseline): Boolean {
    if (baseline.anchorId == null) return true
    val startedAt = baseline.startedAtMs ?: return true
    val timestamp = message.timestampMs ?: return true
    val threshold = startedAt - startedAt % 1000L
    return timestamp >= threshold
}
