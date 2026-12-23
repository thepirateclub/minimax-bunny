package ru.thepirate.bunny.data

/** Настоящий текст ответа Bunny: пустой текст и одни служебные теги ответом не считаются. */
fun hasAnswerText(content: String): Boolean = stripFinalTags(content).isNotBlank()

/** Итог завершившегося без ошибки потока: только реальный текст означает «Готово». */
internal fun answerOutcome(content: String): MessageOutcome =
    if (hasAnswerText(content)) MessageOutcome.DONE else MessageOutcome.NO_ANSWER

/** Новый ответ на отправленный вопрос: текст ассистента после нашего сообщения, которого не было до отправки. */
internal fun latestSentAnswer(
    messages: List<ChatMessage>,
    sentText: String,
    baselineIds: Set<String>,
): ChatMessage? {
    val normalized = sentText.trim()
    val userIndex = messages.indexOfLast { it.role == "user" && it.content.trim() == normalized }
    val candidates = if (userIndex >= 0) messages.drop(userIndex + 1) else messages
    return candidates.lastOrNull {
        it.role == "assistant" && hasAnswerText(it.content) && it.id !in baselineIds
    }
}
