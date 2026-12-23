package ru.thepirate.bunny.data

/** Разбор ответа Bunny на проверочный промпт: код проверки и кандидаты в ID главной сессии. */
internal data class RcCheckAnswer(
    val hasCode: Boolean,
    val candidateIds: List<String>,
)

private val SESSION_ID_REGEX = Regex("(?<![0-9a-fA-F])mvs_[0-9a-fA-F]{32}(?![0-9a-fA-F])")

internal fun parseCheckAnswer(answer: String, code: String): RcCheckAnswer {
    val codePattern = Regex("(?<!\\d)" + Regex.escape(code) + "(?!\\d)")
    val ids = SESSION_ID_REGEX.findAll(answer)
        .map { it.value.lowercase() }
        .distinct()
        .toList()
    return RcCheckAnswer(
        hasCode = code.isNotBlank() && codePattern.containsMatchIn(answer),
        candidateIds = ids,
    )
}
