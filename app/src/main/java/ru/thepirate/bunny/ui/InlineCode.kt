package ru.thepirate.bunny.ui

/** Диапазон встроенного кода в очищенном тексте части сообщения: [start, end) без обратных кавычек. */
data class InlineCodeSpan(val start: Int, val end: Int)

/** Черновик строки, где встроенный код заменён временными метками до чистки остального текста. */
internal data class InlineCodeDraft(
    val text: String,
    val sentinel: Char,
    val codes: List<String>,
)

/**
 * Выделяет фрагменты в одинарных обратных кавычках в пределах строки.
 * Незакрытая кавычка остаётся обычным символом, пустой фрагмент не даёт разметки.
 */
internal fun draftInlineCode(raw: String): InlineCodeDraft {
    var sentinelCode = 0xE000
    while (sentinelCode < 0xF8FF && raw.indexOf(sentinelCode.toChar()) >= 0) sentinelCode++
    val sentinel = sentinelCode.toChar()
    val codes = ArrayList<String>()
    val out = StringBuilder(raw.length)
    var index = 0
    while (index < raw.length) {
        if (raw[index] != '`') {
            out.append(raw[index])
            index++
            continue
        }
        var close = -1
        var probe = index + 1
        while (probe < raw.length && raw[probe] != '\n' && raw[probe] != '\r') {
            if (raw[probe] == '`') {
                close = probe
                break
            }
            probe++
        }
        if (close < 0) {
            out.append('`')
            index++
            continue
        }
        val code = raw.substring(index + 1, close)
        if (code.isNotBlank()) {
            out.append(sentinel).append(codes.size).append(sentinel)
            codes.add(code)
        } else {
            out.append(code)
        }
        index = close + 1
    }
    return InlineCodeDraft(out.toString(), sentinel, codes)
}

/** Возвращает очищенный текст с буквальным содержимым кода и диапазонами для его отрисовки. */
internal fun restoreInlineCode(cleaned: String, draft: InlineCodeDraft): Pair<String, List<InlineCodeSpan>> {
    val sentinel = draft.sentinel.toString()
    val out = StringBuilder(cleaned.length)
    val spans = ArrayList<InlineCodeSpan>()
    var cursor = 0
    while (cursor < cleaned.length) {
        val start = cleaned.indexOf(sentinel, cursor)
        if (start < 0) {
            out.append(cleaned, cursor, cleaned.length)
            break
        }
        val end = cleaned.indexOf(sentinel, start + sentinel.length)
        if (end < 0) {
            out.append(cleaned, cursor, cleaned.length)
            break
        }
        out.append(cleaned, cursor, start)
        val codeIndex = cleaned.substring(start + sentinel.length, end).toIntOrNull()
        val code = codeIndex?.let { draft.codes.getOrNull(it) }
        if (code != null) {
            val spanStart = out.length
            out.append(code)
            spans.add(InlineCodeSpan(spanStart, out.length))
        } else {
            out.append(cleaned, start, end + sentinel.length)
        }
        cursor = end + sentinel.length
    }
    return out.toString() to spans
}

/** Конец фрагмента в обратных кавычках с позиции [start] (исключительно) или -1, если кавычка не закрыта в строке. */
internal fun inlineCodeEndAt(raw: String, start: Int): Int {
    if (start < 0 || start >= raw.length || raw[start] != '`') return -1
    var probe = start + 1
    while (probe < raw.length && raw[probe] != '\n' && raw[probe] != '\r') {
        if (raw[probe] == '`') return probe + 1
        probe++
    }
    return -1
}
