package ru.thepirate.bunny.ui

/** Диапазон активной ссылки на чат в очищенном тексте части сообщения: [start, end) и ID сессии. */
data class ChatLinkSpan(
    val start: Int,
    val end: Int,
    val sessionId: String,
)

/** Ссылка на чат: ID сессии и видимая подпись. */
internal data class ChatLinkTarget(
    val sessionId: String,
    val label: String,
)

/** Черновик текста, где ссылки на чат заменены временными метками до чистки остального текста. */
internal data class ChatLinkDraft(
    val text: String,
    val sentinel: Char,
    val links: List<ChatLinkTarget>,
)

private const val TASK_ID = "mvs_[A-Za-z0-9_-]+"
private val TASK_LINK_PATTERN = Regex(
    "\\[([^\\]\\n]+)]\\((?:#bunny/task/|https?://bunny/task/)($TASK_ID)\\)" +
        "|(?<![A-Za-z0-9_/])(?:#bunny/task/|https?://bunny/task/)($TASK_ID)",
)
private val LINK_BOLD = Regex("\\*\\*([^*\\n]+)\\*\\*")
private val CODES_IN_LABEL = Regex("`([^`\\n]+)`")
private val LABEL_SPACES = Regex("[ \\t]{2,}")

/**
 * Прячет распознанные ссылки на чат за временными метками, чтобы чистка остального текста
 * не удалила их адреса. Ссылки внутри встроенного кода уже заменены метками кода и не находятся.
 */
internal fun draftChatLinks(text: String, codeDraft: InlineCodeDraft): ChatLinkDraft {
    var sentinelCode = 0xE000
    val forbidden = codeDraft.sentinel
    while (sentinelCode < 0xF8FF &&
        (text.indexOf(sentinelCode.toChar()) >= 0 || sentinelCode.toChar() == forbidden)
    ) {
        sentinelCode++
    }
    val sentinel = sentinelCode.toChar()
    val links = ArrayList<ChatLinkTarget>()
    val out = StringBuilder(text.length)
    var cursor = 0
    for (match in TASK_LINK_PATTERN.findAll(text)) {
        if (match.range.first < cursor) continue
        out.append(text, cursor, match.range.first)
        val markdownTitle = match.groups[1]?.value
        val markdownId = match.groups[2]?.value
        val rawId = match.groups[3]?.value
        val sessionId = (markdownId ?: rawId).orEmpty()
        if (sessionId.isEmpty()) {
            out.append(match.value)
        } else {
            val title = markdownTitle?.let { linkLabel(it, codeDraft) }
            val label = title?.takeIf { it.isNotEmpty() } ?: match.value
            out.append(sentinel).append(links.size).append(sentinel)
            links.add(ChatLinkTarget(sessionId, label))
        }
        cursor = match.range.last + 1
    }
    out.append(text, cursor, text.length)
    return ChatLinkDraft(out.toString(), sentinel, links)
}

private fun linkLabel(raw: String, codeDraft: InlineCodeDraft): String {
    var label = expandCodeTokens(raw, codeDraft)
    label = CODES_IN_LABEL.replace(label) { it.groupValues[1] }
    label = LINK_BOLD.replace(label) { it.groupValues[1] }
    return LABEL_SPACES.replace(label, " ").trim()
}

/** Раскрывает метки встроенного кода в буквальный текст там, где код попал внутрь подписи ссылки. */
internal fun expandCodeTokens(text: String, draft: InlineCodeDraft): String {
    if (draft.codes.isEmpty() || draft.sentinel !in text) return text
    val sentinel = draft.sentinel
    val out = StringBuilder(text.length)
    var cursor = 0
    while (cursor < text.length) {
        val start = text.indexOf(sentinel, cursor)
        if (start < 0) {
            out.append(text, cursor, text.length)
            break
        }
        out.append(text, cursor, start)
        val end = text.indexOf(sentinel, start + 1)
        if (end < 0) {
            out.append(text, start, text.length)
            break
        }
        val index = text.substring(start + 1, end).toIntOrNull()
        val code = index?.let { draft.codes.getOrNull(it) }
        if (code != null) {
            out.append(code)
        } else {
            out.append(text, start, end + 1)
        }
        cursor = end + 1
    }
    return out.toString()
}
