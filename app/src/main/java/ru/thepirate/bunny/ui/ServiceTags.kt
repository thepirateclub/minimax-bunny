package ru.thepirate.bunny.ui

/** Вид служебного блока Bunny для понятной подписи свёрнутой плашки. */
enum class ServiceNoticeKind {
    SYSTEM_REMINDER,
    TASK_ATTENTION,
    BACKGROUND_TASK_FINISHED,
    OTHER,
}

/** Цитата из user-provided-context: текст того, на что отвечает пользователь. */
data class ServiceQuote(val text: String) : MessageSegment

/** Запись уже данного ответа из questionnaire-response: плашка с выбранными вариантами. */
data class ServiceAnswer(
    val entries: List<QuestionAnswer>,
    val readable: Boolean,
) : MessageSegment

/** Служебный блок Bunny: свёрнутая плашка с подписью и реальным содержимым при раскрытии. */
data class ServiceNotice(
    val kind: ServiceNoticeKind,
    val tagName: String,
    val body: String,
) : MessageSegment

private val SERVICE_TAG = Regex(
    "<(/?)([\\p{L}][\\p{L}\\p{N}]*(?:[-_][\\p{L}\\p{N}]+)+)(\\s[^<>]*?)?(/?)>",
)
private val QUOTE_CLOSE = Regex("(?i)</user-provid(?:ed|er)-context\\s*>")
private val TASK_REPORT_CLOSE = Regex("(?i)</task-report\\s*>")
private const val QUESTIONNAIRE_NAME = "questionnaire-response"

/**
 * Делит кусок текста (вне deliver-assets) на обычный текст, цитаты, плашки ответа
 * и свёрнутые служебные плашки. Теги внутри встроенного кода не разбираются.
 */
internal fun parseTextAndServiceSegments(raw: String): List<MessageSegment> {
    if (raw.isEmpty()) return emptyList()
    val result = ArrayList<MessageSegment>()
    val codeRanges = inlineCodeRanges(raw)
    var cursor = 0
    for (match in SERVICE_TAG.findAll(raw)) {
        if (match.range.first < cursor) continue
        if (isInCode(match.range.first, codeRanges)) continue
        val chunk = raw.substring(cursor, match.range.first)
        appendTextOrAnswer(chunk, result)
        val closing = match.groupValues[1] == "/"
        val name = match.groupValues[2].lowercase()
        val openEnd = match.range.last + 1
        if (closing) {
            // Осиротевший закрывающий служебный тег не показываем сырой разметкой.
            cursor = openEnd
            continue
        }
        cursor = when {
            name == QUESTIONNAIRE_NAME -> appendQuestionnaire(raw, openEnd, result)
            name == "user-provided-context" || name == "user-provider-context" -> appendQuote(raw, openEnd, result)
            name == "task-report" -> skipTaskReport(raw, openEnd, match.groupValues[4] == "/")
            else -> appendNotice(raw, match, openEnd, result)
        }
    }
    if (cursor < raw.length) appendTextOrAnswer(raw.substring(cursor), result)
    return result
}

private fun appendTextOrAnswer(text: String, out: MutableList<MessageSegment>) {
    if (text.isBlank()) return
    val trimmed = text.trim()
    if (trimmed.startsWith("Q: ")) {
        val qa = parseFullQaPairs(trimmed)
        if (qa != null && qa.isNotEmpty()) {
            out.add(ServiceAnswer(qa, readable = true))
            return
        }
    }
    cleanMessageTextPart(text)?.let { out.add(it) }
}

private fun appendQuestionnaire(raw: String, openEnd: Int, out: MutableList<MessageSegment>): Int {
    val close = findBlockEnd(raw, openEnd, QUESTIONNAIRE_NAME)
    val inner: String
    val blockEnd: Int
    if (close == null) {
        inner = raw.substring(openEnd)
        blockEnd = raw.length
    } else {
        inner = raw.substring(openEnd, close.innerEnd)
        blockEnd = close.end
    }
    val after = raw.substring(blockEnd)
    val parsed = parseQuestionnaireAnswerBlock(inner, after)
    out.add(ServiceAnswer(parsed.entries, parsed.readable))
    return (blockEnd + parsed.consumedAfter).coerceAtMost(raw.length)
}

private fun appendQuote(raw: String, openEnd: Int, out: MutableList<MessageSegment>): Int {
    val close = QUOTE_CLOSE.find(raw, openEnd)
    val inner: String
    val end: Int
    if (close == null) {
        inner = raw.substring(openEnd)
        end = raw.length
    } else {
        inner = raw.substring(openEnd, close.range.first)
        end = close.range.last + 1
    }
    val text = inner.trim()
    if (text.isNotEmpty()) out.add(ServiceQuote(text))
    return end
}

private fun skipTaskReport(raw: String, openEnd: Int, selfClosing: Boolean): Int {
    if (selfClosing) return openEnd
    val close = TASK_REPORT_CLOSE.find(raw, openEnd)
    if (close != null) return close.range.last + 1
    return raw.length
}

private fun appendNotice(
    raw: String,
    match: MatchResult,
    openEnd: Int,
    out: MutableList<MessageSegment>,
): Int {
    val name = match.groupValues[2].lowercase()
    val selfClosing = match.groupValues[4] == "/"
    if (selfClosing) {
        out.add(ServiceNotice(noticeKind(name), name, ""))
        return openEnd
    }
    val close = findBlockEnd(raw, openEnd, name)
    val inner: String
    val end: Int
    if (close == null) {
        inner = raw.substring(openEnd)
        end = raw.length
    } else {
        inner = raw.substring(openEnd, close.innerEnd)
        end = close.end
    }
    out.add(ServiceNotice(noticeKind(name), name, inner))
    return end
}

private fun noticeKind(name: String): ServiceNoticeKind = when (name) {
    "system-reminder" -> ServiceNoticeKind.SYSTEM_REMINDER
    "task-attention" -> ServiceNoticeKind.TASK_ATTENTION
    "background-task-finished" -> ServiceNoticeKind.BACKGROUND_TASK_FINISHED
    else -> ServiceNoticeKind.OTHER
}

private data class BlockEnd(val innerEnd: Int, val end: Int)

/** Ищет закрывающий тег с учётом вложенных тегов с тем же именем. */
private fun findBlockEnd(raw: String, openEnd: Int, name: String): BlockEnd? {
    val openPattern = Regex("(?i)<" + Regex.escape(name) + "(?:\\s[^<>]*?)?(/?)>")
    val closePattern = Regex("(?i)</" + Regex.escape(name) + "\\s*>")
    var depth = 1
    var position = openEnd
    while (position < raw.length) {
        val nextClose = closePattern.find(raw, position) ?: return null
        val nextOpen = openPattern.find(raw, position)
        if (nextOpen != null && nextOpen.range.first < nextClose.range.first) {
            if (nextOpen.groupValues[1] != "/") depth++
            position = nextOpen.range.last + 1
            continue
        }
        depth--
        if (depth == 0) return BlockEnd(nextClose.range.first, nextClose.range.last + 1)
        position = nextClose.range.last + 1
    }
    return null
}

private val BARE_XML_TAG = Regex("<(/?)([\\p{L}][\\p{L}\\p{N}]*)(\\s[^<>]*?)?(/?)>")

/**
 * Убирает из раскрытого служебного блока вложенные теги без дефиса (например <task .../>),
 * которые не являются отдельными плашками. Текст внутри встроенного кода не трогается.
 */
internal fun stripBareServiceTags(raw: String): String {
    if (raw.isEmpty() || '<' !in raw) return raw
    val codeRanges = inlineCodeRanges(raw)
    val out = StringBuilder(raw.length)
    var last = 0
    for (match in BARE_XML_TAG.findAll(raw)) {
        if (isInCode(match.range.first, codeRanges)) continue
        out.append(raw, last, match.range.first)
        last = match.range.last + 1
    }
    if (last == 0) return raw
    out.append(raw, last, raw.length)
    return out.toString()
}

private fun inlineCodeRanges(raw: String): List<IntRange> {
    val ranges = ArrayList<IntRange>()
    var index = 0
    while (index < raw.length) {
        if (raw[index] == '\u0060') {
            val end = inlineCodeEndAt(raw, index)
            if (end > index + 1) {
                ranges.add(index until end)
                index = end
                continue
            }
        }
        index++
    }
    return ranges
}

private fun isInCode(position: Int, ranges: List<IntRange>): Boolean {
    for (range in ranges) {
        if (position >= range.first && position <= range.last) return true
        if (range.first > position) return false
    }
    return false
}
