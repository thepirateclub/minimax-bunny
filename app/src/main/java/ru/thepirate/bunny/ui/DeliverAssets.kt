package ru.thepirate.bunny.ui

/** Тип элемента блока выдачи файлов из ответа Bunny. */
enum class DeliverableType { FILE, IMAGE, LINK, OTHER }

/** Один элемент <media .../> из блока <deliver-assets>: только реальные поля тега. */
data class DeliverableItem(
    val role: String,
    val type: DeliverableType,
    val src: String,
    val name: String,
    val caption: String,
) {
    val isEvidence: Boolean get() = role.equals("evidence", ignoreCase = true)
    val displayName: String get() = name.ifBlank { fileNameFromPath(src) }.ifBlank { src }
}

/** Часть сообщения в порядке текста: обычный текст или карточки выданных файлов. */
sealed interface MessageSegment {
    data class TextPart(
        val text: String,
        val codeSpans: List<InlineCodeSpan> = emptyList(),
        val chatLinkSpans: List<ChatLinkSpan> = emptyList(),
    ) : MessageSegment
    data class Assets(val items: List<DeliverableItem>) : MessageSegment
}

private val DELIVER_OPEN = Regex("(?i)<deliver-assets(?:\\s[^>]*)?>")
private val DELIVER_CLOSE = Regex("(?i)</deliver-assets\\s*>")
private val MEDIA_TAG = Regex("(?is)<media\\b(?:\"[^\"]*\"|'[^']*'|[^'\">])*/?>")

/** Сегменты сообщения без сырой разметки выдачи файлов: текст очищен, элементы разобраны. */
fun messageSegments(content: String): List<MessageSegment> {
    val result = ArrayList<MessageSegment>()
    for (segment in splitRawSegments(content)) {
        when (segment) {
            is MessageSegment.TextPart -> result.addAll(parseTextAndServiceSegments(segment.text))
            is MessageSegment.Assets -> appendAssets(result, segment.items)
            is ServiceQuote, is ServiceAnswer, is ServiceNotice -> Unit
        }
    }
    return result
}

fun messageDeliverables(content: String): List<DeliverableItem> =
    messageSegments(content).filterIsInstance<MessageSegment.Assets>().flatMap { it.items }

fun hasVisibleMessageContent(content: String): Boolean = messageSegments(content).isNotEmpty()

private fun splitRawSegments(content: String): List<MessageSegment> {
    val result = ArrayList<MessageSegment>()
    var cursor = 0
    while (cursor < content.length) {
        val open = findOutsideInlineCode(content, cursor, DELIVER_OPEN)
        if (open == null) {
            appendTextWithMedia(content.substring(cursor), result)
            break
        }
        if (open.range.first > cursor) {
            appendTextWithMedia(content.substring(cursor, open.range.first), result)
        }
        val innerStart = open.range.last + 1
        val close = DELIVER_CLOSE.find(content, innerStart)
        val inner: String
        if (close != null) {
            inner = content.substring(innerStart, close.range.first)
            cursor = close.range.last + 1
        } else {
            inner = content.substring(innerStart)
            cursor = content.length
        }
        val items = MEDIA_TAG.findAll(inner).mapNotNull { parseMediaTag(it.value) }.toList()
        if (items.isNotEmpty()) result.add(MessageSegment.Assets(items))
    }
    return result
}

private fun appendTextWithMedia(raw: String, out: MutableList<MessageSegment>) {
    var cursor = 0
    while (cursor < raw.length) {
        val media = findOutsideInlineCode(raw, cursor, MEDIA_TAG)
        if (media == null) {
            out.add(MessageSegment.TextPart(raw.substring(cursor)))
            break
        }
        if (media.range.first > cursor) {
            out.add(MessageSegment.TextPart(raw.substring(cursor, media.range.first)))
        }
        parseMediaTag(media.value)?.let { out.add(MessageSegment.Assets(listOf(it))) }
        cursor = media.range.last + 1
    }
}

private fun appendAssets(out: MutableList<MessageSegment>, items: List<DeliverableItem>) {
    if (items.isEmpty()) return
    val last = out.lastOrNull()
    if (last is MessageSegment.Assets) {
        out[out.size - 1] = MessageSegment.Assets(last.items + items)
    } else {
        out.add(MessageSegment.Assets(items))
    }
}

private fun parseMediaTag(tag: String): DeliverableItem? {
    val raw = tag.trim()
    if (raw.length <= 7) return null
    val inner = raw.substring(6, raw.length - 1).trim()
    val attrs = parseAttributes(inner)
    val src = attrs["src"].orEmpty().trim()
    val name = attrs["name"].orEmpty().trim()
    if (src.isEmpty() && name.isEmpty()) return null
    val type = when (attrs["type"].orEmpty().trim().lowercase()) {
        "image" -> DeliverableType.IMAGE
        "link" -> DeliverableType.LINK
        "file" -> DeliverableType.FILE
        else -> DeliverableType.OTHER
    }
    return DeliverableItem(
        role = attrs["role"].orEmpty().trim().lowercase(),
        type = type,
        src = src,
        name = name,
        caption = attrs["caption"].orEmpty().trim(),
    )
}

private fun parseAttributes(raw: String): Map<String, String> {
    val attrs = LinkedHashMap<String, String>()
    var index = 0
    while (index < raw.length) {
        while (index < raw.length && (raw[index].isWhitespace() || raw[index] == '/')) index++
        if (index >= raw.length) break
        val nameStart = index
        while (index < raw.length && (raw[index].isLetterOrDigit() || raw[index] == '_' ||
                raw[index] == '-' || raw[index] == ':' || raw[index] == '.')) {
            index++
        }
        if (index == nameStart) {
            index++
            continue
        }
        val name = raw.substring(nameStart, index).lowercase()
        while (index < raw.length && raw[index].isWhitespace()) index++
        if (index >= raw.length || raw[index] != '=') continue
        index++
        while (index < raw.length && raw[index].isWhitespace()) index++
        if (index >= raw.length) {
            attrs[name] = ""
            break
        }
        val quote = raw[index]
        val value: String
        if (quote == '"' || quote == '\'') {
            index++
            val valueStart = index
            while (index < raw.length && raw[index] != quote) index++
            value = raw.substring(valueStart, index)
            if (index < raw.length) index++
        } else {
            val valueStart = index
            while (index < raw.length && !raw[index].isWhitespace() && raw[index] != '/') index++
            value = raw.substring(valueStart, index)
        }
        attrs[name] = decodeEntities(value)
    }
    return attrs
}

internal fun fileNameFromPath(src: String): String {
    val withoutQuery = src.substringBefore('?').substringBefore('#')
    val trimmed = withoutQuery.trimEnd('/', '\\')
    return trimmed.substringAfterLast('/').substringAfterLast('\\').trim()
}

private fun decodeEntities(value: String): String = value
    .replace("&quot;", "\"")
    .replace("&apos;", "'")
    .replace("&#39;", "'")
    .replace("&lt;", "<")
    .replace("&gt;", ">")
    .replace("&amp;", "&")

/** Ищет тег вне фрагментов встроенного кода: теги внутри обратных кавычек показываются буквально. */
private fun findOutsideInlineCode(text: String, start: Int, regex: Regex): MatchResult? {
    var from = start
    while (from < text.length) {
        val match = regex.find(text, from) ?: return null
        val codeStart = nextInlineCodeStart(text, from, match.range.first)
        if (codeStart < 0) return match
        val codeEnd = inlineCodeEndAt(text, codeStart)
        if (codeEnd <= codeStart) return match
        from = codeEnd
    }
    return null
}

private fun nextInlineCodeStart(text: String, from: Int, limit: Int): Int {
    var index = from
    while (index < limit) {
        if (text[index] == '`' && inlineCodeEndAt(text, index) > index) return index
        index++
    }
    return -1
}
