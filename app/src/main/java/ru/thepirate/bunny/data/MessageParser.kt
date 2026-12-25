package ru.thepirate.bunny.data

import org.json.JSONArray
import org.json.JSONObject

/** Разбор страницы сообщений: формат одинаков у облачного чата и истории Remote Control. */
internal fun parseMessagePage(body: JSONObject): CloudPage<CloudMessage> {
    val declaredHasMore = booleanField(body, "has_more") ?: booleanField(body, "hasMore")
    val raw: JSONArray = if (body.has("messages") && !body.isNull("messages")) {
        body.optJSONArray("messages") ?: throw InvalidResponseException()
    } else if (declaredHasMore == false) {
        JSONArray()
    } else {
        throw InvalidResponseException()
    }
    val messages = ArrayList<CloudMessage>(raw.length())
    for (index in 0 until raw.length()) {
        val item = raw.optJSONObject(index) ?: throw InvalidResponseException()
        val msgId = item.str("msg_id") ?: item.str("msgId") ?: throw InvalidResponseException()
        if (msgId.isBlank()) throw InvalidResponseException()
        val msgType = item.int("msg_type") ?: item.int("msgType")
        // Роль берётся из поля role: msg_type=1 (AgentContent) встречается и у пользователя, и у ассистента.
        val role = item.str("role")?.trim()?.lowercase().orEmpty()
        val rawContent = item.str("msg_content") ?: item.str("msgContent") ?: ""
        val thinking = item.str("thinking_content")
            ?: item.str("thinkingContent")
            ?: item.obj("extra_info")?.str("thinking_content")
            ?: item.obj("extraInfo")?.str("thinking_content")
            ?: ""
        messages.add(
            CloudMessage(
                msgId = msgId,
                role = role,
                timestampMs = toEpochMs(item.long("timestamp")),
                content = stripFinalTags(rawContent),
                msgType = msgType,
                thinkingContent = thinking,
                toolCalls = parseToolCalls(item, msgId),
                attachments = parseMessageAttachments(item, msgId),
            )
        )
    }
    val nextCursor = (body.str("next_cursor") ?: body.str("nextCursor"))?.trim()?.takeIf { it.isNotEmpty() }
    val hasMore = declaredHasMore ?: (nextCursor != null)
    if (hasMore && nextCursor == null) throw InvalidResponseException()
    return CloudPage(messages, if (hasMore) nextCursor else null, hasMore)
}

internal fun booleanField(body: JSONObject, key: String): Boolean? {
    if (!body.has(key) || body.isNull(key)) return null
    return body.opt(key) as? Boolean
}

private fun parseToolCalls(item: JSONObject, msgId: String): List<CloudToolCall> {
    val array = item.opt("tool_calls") ?: item.opt("toolCalls")
    if (array is JSONArray && array.length() > 0) {
        val calls = ArrayList<CloudToolCall>(array.length())
        for (index in 0 until array.length()) {
            val entry = array.optJSONObject(index) ?: continue
            parseToolCall(entry, "tc-$msgId-$index")?.let { calls.add(it) }
        }
        return calls
    }
    val single = item.opt("tool_call") ?: item.opt("toolCall")
    if (single is JSONObject) {
        parseToolCall(single, "tc-$msgId-0")?.let { return listOf(it) }
    }
    return emptyList()
}

private fun parseToolCall(item: JSONObject, fallbackId: String): CloudToolCall? {
    val name = readText(item, "tool_name", "toolName", "name", "tool_call_name", "toolCallName")
        ?: item.int("tool_type")?.let { "tool_$it" }
        ?: return null
    if (name.isBlank()) return null
    val id = readText(item, "tool_call_id", "toolCallId", "id")?.takeIf { it.isNotBlank() } ?: fallbackId
    val status = item.int("tool_call_status")
        ?: item.int("toolCallStatus")
        ?: (item.opt("status") as? Number)?.toInt()
    val argsValue = firstPresent(item, "tool_call_args", "toolCallArgs", "tool_call_args_json", "toolCallArgsJson", "input")
    val resultValue = firstPresent(item, "tool_call_result_data", "toolCallResultData", "tool_call_result_data_json", "result")
    return CloudToolCall(
        toolName = name,
        toolCallId = id,
        status = status,
        args = valueText(argsValue),
        result = valueText(resultValue),
    )
}

private fun firstPresent(item: JSONObject, vararg keys: String): Any? {
    for (key in keys) {
        if (!item.has(key) || item.isNull(key)) continue
        val value = item.opt(key) ?: continue
        if (value === JSONObject.NULL) continue
        return value
    }
    return null
}

private fun valueText(value: Any?): String? = when (value) {
    null -> null
    is String -> value
    is Number, is Boolean -> value.toString()
    else -> value.toString()
}
