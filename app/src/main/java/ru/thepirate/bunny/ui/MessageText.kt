package ru.thepirate.bunny.ui

private val TASK_REPORT = Regex("<task-report>[\\s\\S]*?</task-report>")
private val TASK_REPORT_OPEN = Regex("<task-report>[\\s\\S]*$")
private val TASK_LINK_LINE = Regex("(?m)^Task link:\\s*#bunny/task/[^\\n]*$")
private val SESSION_LABEL = Regex("(?:,|;)?\\s*Session ID:\\s*mvs_[0-9a-fA-F]{32}")
private val TASK_LINK = Regex("\\[([^\\]\\n]+)]\\(#bunny/task/[^)\\s]+\\)")
private val TASK_PAREN = Regex("\\(#bunny/task/[^)\\s]+\\)")
private val TASK_RAW = Regex("#bunny/task/[A-Za-z0-9_\\-]+")
private val SESSION_ID = Regex("\\bmvs_[0-9a-fA-F]{32}\\b")
private val WEB_LINK = Regex("\\[([^\\]\\n]+)]\\((https?://[^)\\s]+)\\)")
private val BOLD_TEXT = Regex("\\*\\*([^*\\n]+)\\*\\*")
private val HEADING = Regex("(?m)^#{1,6}\\s+")
private val MULTI_SPACE = Regex("[ \\t]{2,}")
private val SPACE_BEFORE_PUNCT = Regex(" +([.,;:!?])")
private val EXTRA_BLANKS = Regex("\\n{3,}")

private val DELIVER_BLOCK = Regex("(?is)<deliver-assets(?:\\s[^>]*)?>.*?</deliver-assets\\s*>")
private val DELIVER_OPEN_TAIL = Regex("(?is)<deliver-assets(?:\\s[^>]*)?>.*$")
private val DELIVER_OPEN_TAG = Regex("(?i)<deliver-assets(?:\\s[^>]*)?>")
private val DELIVER_CLOSE_TAG = Regex("(?i)</deliver-assets\\s*>")
private val MEDIA_TAG = Regex("(?is)<media\\b(?:\"[^\"]*\"|'[^']*'|[^'\">])*/?>")
private val PARTIAL_MARKUP_PREFIXES = listOf("<deliver-assets", "</deliver-assets", "<media")

/** Очистка текста сообщения без служебных ссылок, внутренних ID и сырой markdown-разметки, кроме встроенного кода. */
private fun cleanMarkup(content: String): String {
    var text = DELIVER_BLOCK.replace(content, " ")
    text = DELIVER_OPEN_TAIL.replace(text, "")
    text = MEDIA_TAG.replace(text, " ")
    text = DELIVER_OPEN_TAG.replace(text, " ")
    text = DELIVER_CLOSE_TAG.replace(text, " ")
    text = TASK_REPORT.replace(text, "")
    text = TASK_REPORT_OPEN.replace(text, "")
    text = TASK_LINK_LINE.replace(text, "")
    text = SESSION_LABEL.replace(text, "")
    text = TASK_LINK.replace(text) { match -> match.groupValues[1].trim() }
    text = TASK_PAREN.replace(text, " ")
    text = TASK_RAW.replace(text, " ")
    text = SESSION_ID.replace(text, " ")
    text = WEB_LINK.replace(text) { match ->
        val title = match.groupValues[1].trim()
        val url = match.groupValues[2]
        if (title.isEmpty() || title == url) url else title + " (" + url + ")"
    }
    text = BOLD_TEXT.replace(text) { it.groupValues[1] }
    text = HEADING.replace(text, "")
    val cleaned = text.lines()
        .joinToString("\n") { line ->
            line.replace(MULTI_SPACE, " ")
                .replace(SPACE_BEFORE_PUNCT) { it.groupValues[0].trim() }
                .trim()
        }
        .replace(EXTRA_BLANKS, "\n\n")
        .trim()
    return cleaned
}

/** Очищенная текстовая часть сообщения: текст без обратных кавычек и диапазоны встроенного кода. */
internal fun cleanMessageTextPart(content: String): MessageSegment.TextPart? {
    val draft = draftInlineCode(content)
    val cleaned = stripIncompleteMarkupTail(cleanMarkup(draft.text))
    val (restored, spans) = restoreInlineCode(cleaned, draft)
    if (restored.isEmpty()) return null
    return MessageSegment.TextPart(restored, spans)
}

/** Очистка текста сообщения без служебных ссылок, внутренних ID и сырой markdown-разметки. */
internal fun cleanMessageText(content: String): String = cleanMessageTextPart(content)?.text.orEmpty()

/** Обрезает недописанный тег выдачи файлов, пока ответ ещё идёт потоком. */
private fun stripIncompleteMarkupTail(text: String): String {
    val lastOpen = text.lastIndexOf('<')
    if (lastOpen < 0) return text
    val tail = text.substring(lastOpen)
    if (tail.contains('>')) return text
    val lower = tail.lowercase()
    if (PARTIAL_MARKUP_PREFIXES.any { prefix -> prefix.startsWith(lower) || lower.startsWith(prefix) }) {
        return text.substring(0, lastOpen).trimEnd()
    }
    return text
}

/** Текст ответа Bunny без служебных ссылок, внутренних ID, блока выдачи файлов и сырой markdown-разметки. */
fun displayMessageText(content: String): String {
    return messageSegments(content)
        .filterIsInstance<MessageSegment.TextPart>()
        .joinToString("\n") { it.text }
        .trim()
}
