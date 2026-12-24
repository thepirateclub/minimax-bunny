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
private val INLINE_CODE = Regex("`([^`\\n]+)`")
private val BOLD_TEXT = Regex("\\*\\*([^*\\n]+)\\*\\*")
private val HEADING = Regex("(?m)^#{1,6}\\s+")
private val MULTI_SPACE = Regex("[ \\t]{2,}")
private val SPACE_BEFORE_PUNCT = Regex(" +([.,;:!?])")
private val EXTRA_BLANKS = Regex("\\n{3,}")

/** Текст ответа Bunny без служебных ссылок, внутренних ID и сырой markdown-разметки. */
fun displayMessageText(content: String): String {
    var text = TASK_REPORT.replace(content, "")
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
    text = INLINE_CODE.replace(text) { it.groupValues[1] }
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
