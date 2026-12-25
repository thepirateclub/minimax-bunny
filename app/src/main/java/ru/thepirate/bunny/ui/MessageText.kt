package ru.thepirate.bunny.ui

private val TASK_REPORT = Regex("<task-report>[\\s\\S]*?</task-report>")
private val TASK_REPORT_OPEN = Regex("<task-report>[\\s\\S]*$")
private val TASK_LINK_LINE = Regex("(?m)^[ \\t]*(?:[-*][ \\t]+)?Task link:[^\\n]*bunny/task/[^\\n]*$")
private val SESSION_LABEL = Regex("(?:,|;)?\\s*Session ID:\\s*mvs_[A-Za-z0-9_-]+")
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
private val PARTIAL_SERVICE_TAG = Regex("^</?[\\p{L}][\\p{L}\\p{N}]*(?:[-_][\\p{L}\\p{N}]+)+$")

private data class RestoredMessageText(
    val text: String,
    val codeSpans: List<InlineCodeSpan>,
    val linkSpans: List<ChatLinkSpan>,
)

/** Убирает служебные блоки до разбора ссылок на чат: строки Task link и блоки выдачи файлов. */
private fun stripServiceMarkup(content: String): String {
    var text = DELIVER_BLOCK.replace(content, " ")
    text = DELIVER_OPEN_TAIL.replace(text, "")
    text = MEDIA_TAG.replace(text, " ")
    text = DELIVER_OPEN_TAG.replace(text, " ")
    text = DELIVER_CLOSE_TAG.replace(text, " ")
    text = TASK_REPORT.replace(text, "")
    text = TASK_REPORT_OPEN.replace(text, "")
    text = TASK_LINK_LINE.replace(text, "")
    return text
}

/** Очистка текста сообщения без служебных ссылок, внутренних ID и сырой markdown-разметки, кроме встроенного кода и ссылок на чат. */
private fun cleanMarkup(content: String): String {
    var text = SESSION_LABEL.replace(content, "")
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
    return text.lines()
        .joinToString("\n") { line ->
            line.replace(MULTI_SPACE, " ")
                .replace(SPACE_BEFORE_PUNCT) { it.groupValues[0].trim() }
                .trim()
        }
        .replace(EXTRA_BLANKS, "\n\n")
        .trim()
}

/** Очищенная текстовая часть сообщения: текст без обратных кавычек, диапазоны кода и активные ссылки на чат. */
internal fun cleanMessageTextPart(content: String): MessageSegment.TextPart? {
    val codeDraft = draftInlineCode(content)
    val serviceCleaned = stripServiceMarkup(codeDraft.text)
    val linkDraft = draftChatLinks(serviceCleaned, codeDraft)
    val cleaned = stripIncompleteMarkupTail(cleanMarkup(linkDraft.text))
    val restored = restoreDrafts(cleaned, codeDraft, linkDraft)
    if (restored.text.isEmpty()) return null
    return MessageSegment.TextPart(restored.text, restored.codeSpans, restored.linkSpans)
}

/** Возвращает текст с буквальным содержимым кода и подписями ссылок, а также диапазоны для отрисовки. */
private fun restoreDrafts(
    cleaned: String,
    codeDraft: InlineCodeDraft,
    linkDraft: ChatLinkDraft,
): RestoredMessageText {
    val out = StringBuilder(cleaned.length)
    val codeSpans = ArrayList<InlineCodeSpan>()
    val linkSpans = ArrayList<ChatLinkSpan>()
    var cursor = 0
    while (cursor < cleaned.length) {
        val ch = cleaned[cursor]
        val isCode = ch == codeDraft.sentinel
        val isLink = ch == linkDraft.sentinel
        if (!isCode && !isLink) {
            out.append(ch)
            cursor++
            continue
        }
        val close = cleaned.indexOf(ch, cursor + 1)
        if (close < 0) {
            out.append(ch)
            cursor++
            continue
        }
        val index = cleaned.substring(cursor + 1, close).toIntOrNull()
        if (isCode) {
            val code = index?.let { codeDraft.codes.getOrNull(it) }
            if (code == null) {
                out.append(cleaned, cursor, close + 1)
            } else {
                val start = out.length
                out.append(code)
                codeSpans.add(InlineCodeSpan(start, out.length))
            }
        } else {
            val target = index?.let { linkDraft.links.getOrNull(it) }
            if (target == null) {
                out.append(cleaned, cursor, close + 1)
            } else {
                val start = out.length
                out.append(target.label)
                linkSpans.add(ChatLinkSpan(start, out.length, target.sessionId))
            }
        }
        cursor = close + 1
    }
    return RestoredMessageText(out.toString(), codeSpans, linkSpans)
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
    if (PARTIAL_SERVICE_TAG.matches(tail)) {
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
