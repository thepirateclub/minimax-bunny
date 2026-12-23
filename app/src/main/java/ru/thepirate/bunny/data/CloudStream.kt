package ru.thepirate.bunny.data

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import org.json.JSONArray
import org.json.JSONObject

/** Событие облачного SSE-потока ответа Bunny (разобрано по модулю 746711 ПК-версии). */
sealed interface StreamEvent {
    data object Done : StreamEvent
    data object Heartbeat : StreamEvent
    data class TextDelta(val text: String, val msgId: String?) : StreamEvent
    data class ThinkingDelta(val text: String) : StreamEvent
    data class ToolCallUpdate(val call: StreamToolCall) : StreamEvent
    data class MessageFinished(val msgId: String?, val finishReason: String? = null) : StreamEvent
    data class CompleteMessage(
        val role: String,
        val msgId: String?,
        val content: String,
        val thinkingContent: String,
        val toolCalls: List<StreamToolCall>,
        val finishReason: String?,
        val msgType: Int?,
    ) : StreamEvent
    data class UserMessage(val content: String) : StreamEvent
    data class SessionStatus(
        val type: String,
        val message: String?,
        val errorCode: Int?,
    ) : StreamEvent
    data class Failure(val message: String?, val errorCode: Int?) : StreamEvent
}

data class StreamToolCall(
    val id: String?,
    val name: String?,
    val status: String?,
    val args: String?,
    val argsDelta: String?,
    val result: String? = null,
)

internal fun readText(item: JSONObject, vararg keys: String): String? {
    for (key in keys) {
        if (!item.has(key) || item.isNull(key)) continue
        val value = item.opt(key) ?: continue
        if (value === JSONObject.NULL) continue
        return when (value) {
            is String -> value
            is Number, is Boolean -> value.toString()
            else -> value.toString()
        }
    }
    return null
}

internal fun normalizeToolStatus(value: Any?): String? {
    if (value == null) return null
    val text = when (value) {
        is Number -> value.toInt().toString()
        is String -> value.trim().lowercase()
        else -> return null
    }
    return when (text) {
        "pending", "preparing", "prepared", "4", "5" -> "pending"
        "running", "1" -> "running"
        "done", "finished", "2" -> "done"
        "error", "failed", "3" -> "error"
        else -> null
    }
}

/** Снимает внешние теги <final>, как это делает ПК-версия при разборе истории. */
internal fun stripFinalTags(content: String): String {
    return content
        .replace(Regex("^\\s*<final>\\s*", RegexOption.IGNORE_CASE), "")
        .replace(Regex("\\s*</final>\\s*$", RegexOption.IGNORE_CASE), "")
}

private const val EVENT_AGENT_MESSAGE = 2
private const val EVENT_AGENT_MESSAGE_CHUNK = 6
private const val EVENT_HEARTBEAT = 10
private const val MSG_TYPE_SYSTEM_EVENT = 3
private val SESSION_STATUS_TYPES = setOf("idle", "started", "finished", "error", "aborted", "interrupted")
private val TERMINAL_STATUS_TYPES = setOf("finished", "aborted", "interrupted", "error")

/** Разбирает один JSON-пейлоад события SSE. */
internal fun parseStreamData(raw: String): List<StreamEvent> {
    val text = raw.trim()
    if (text.isEmpty()) return emptyList()
    if (text == "[DONE]") return listOf(StreamEvent.Done)
    val json = try {
        JSONObject(text)
    } catch (e: Exception) {
        return emptyList()
    }
    return when (val type = json.opt("type")) {
        is String -> parseStringEvent(json, type)
        is Number -> parseNumericEvent(json, type.toInt())
        else -> {
            if (json.optJSONObject("agent_message_chunk") != null) {
                parseNumericEvent(json, EVENT_AGENT_MESSAGE_CHUNK)
            } else if (json.optJSONObject("agent_message") != null) {
                parseNumericEvent(json, EVENT_AGENT_MESSAGE)
            } else {
                emptyList()
            }
        }
    }
}

private fun parseStringEvent(json: JSONObject, type: String): List<StreamEvent> {
    return when (type) {
        "heartbeat" -> listOf(StreamEvent.Heartbeat)
        "done" -> listOf(StreamEvent.Done)
        "error" -> {
            val code = (json.int("errorCode") ?: json.int("error_code"))?.takeIf { it != 0 }
            val errorValue = json.opt("error")
            val errorText = when (errorValue) {
                is String -> errorValue
                is JSONObject -> readText(errorValue, "message", "code")
                else -> null
            }
            val message = errorText?.trim()?.takeIf { it.isNotEmpty() }
                ?: readText(json, "message")?.trim()?.takeIf { it.isNotEmpty() }
                ?: readText(json, "errorDetail", "error_detail")?.trim()?.takeIf { it.isNotEmpty() }
            listOf(StreamEvent.Failure(message, code))
        }
        "session_status" -> parseSessionStatus(json)
        else -> emptyList()
    }
}

private fun parseSessionStatus(json: JSONObject): List<StreamEvent> {
    val status = json.obj("session_status") ?: json.obj("sessionStatus") ?: json.obj("status") ?: json
    val type = readText(status, "type")?.trim()?.lowercase() ?: return emptyList()
    if (type !in SESSION_STATUS_TYPES) return emptyList()
    val message = readText(status, "message")?.trim()?.takeIf { it.isNotEmpty() }
        ?: readText(status, "errorDetail", "error_detail")?.trim()?.takeIf { it.isNotEmpty() }
    val code = (status.int("errorCode") ?: status.int("error_code"))?.takeIf { it != 0 }
    return listOf(StreamEvent.SessionStatus(type, message, code))
}

private fun parseNumericEvent(json: JSONObject, type: Int): List<StreamEvent> {
    return when (type) {
        EVENT_HEARTBEAT -> listOf(StreamEvent.Heartbeat)
        EVENT_AGENT_MESSAGE_CHUNK -> parseChunk(json)
        EVENT_AGENT_MESSAGE -> parseCompleteMessage(json)
        else -> emptyList()
    }
}

private fun parseChunk(json: JSONObject): List<StreamEvent> {
    val chunk = json.obj("agent_message_chunk") ?: return emptyList()
    val msgId = readText(chunk, "msg_id", "msgId") ?: readText(json, "msg_id", "msgId")
    val content = readText(chunk, "msg_content", "msgContent")
    val finishRaw = chunk.opt("finish")
    val finish = finishRaw == true || (finishRaw is String && finishRaw.trim().equals("true", ignoreCase = true))
    val finishReason = readText(chunk, "finish_reason", "finishReason")?.trim()?.takeIf { it.isNotEmpty() }
    if (finishReason?.lowercase() == "error") {
        val errorText = content?.trim()?.takeIf { it.isNotEmpty() }
            ?: readText(chunk, "message", "error_detail", "errorDetail")?.trim()?.takeIf { it.isNotEmpty() }
        return listOf(StreamEvent.Failure(errorText, null))
    }
    val events = ArrayList<StreamEvent>()
    if (!content.isNullOrEmpty()) events.add(StreamEvent.TextDelta(content, msgId))
    val thinking = readText(chunk, "thinking_content", "thinkingContent")
    if (!thinking.isNullOrEmpty()) events.add(StreamEvent.ThinkingDelta(thinking))
    val calls = chunk.opt("tool_calls") ?: chunk.opt("toolCalls")
    if (calls is JSONArray) {
        for (index in 0 until calls.length()) {
            val item = calls.optJSONObject(index) ?: continue
            events.add(StreamEvent.ToolCallUpdate(parseStreamToolCall(item)))
        }
    }
    val single = chunk.opt("tool_call") ?: chunk.opt("toolCall")
    if (single is JSONObject) events.add(StreamEvent.ToolCallUpdate(parseStreamToolCall(single)))
    if (finish || finishReason != null) {
        events.add(StreamEvent.MessageFinished(msgId, finishReason))
    }
    return events
}

private fun parseCompleteMessage(json: JSONObject): List<StreamEvent> {
    val message = json.obj("agent_message") ?: return emptyList()
    val msgType = message.int("msg_type") ?: message.int("msgType")
    if (msgType == MSG_TYPE_SYSTEM_EVENT) return emptyList()
    val role = readText(message, "role")?.trim()?.lowercase().orEmpty()
    val msgId = readText(message, "msg_id", "msgId")
    val content = readText(message, "msg_content", "msgContent").orEmpty()
    val thinking = readText(message, "thinking_content", "thinkingContent").orEmpty()
    val finishReason = readText(message, "finish_reason", "finishReason")
    if (role == "user") {
        return listOf(StreamEvent.UserMessage(content))
    }
    if (role == "assistant" || role.isEmpty()) {
        if (finishReason == "error") {
            return listOf(StreamEvent.Failure(content.trim().takeIf { it.isNotEmpty() }, null))
        }
        val calls = parseStreamToolCalls(message.opt("tool_calls") ?: message.opt("toolCalls"))
        return listOf(
            StreamEvent.CompleteMessage(
                role = "assistant",
                msgId = msgId,
                content = content,
                thinkingContent = thinking,
                toolCalls = calls,
                finishReason = finishReason,
                msgType = msgType,
            )
        )
    }
    if (content.isNotEmpty()) return listOf(StreamEvent.TextDelta(content, msgId))
    return emptyList()
}

private fun parseStreamToolCalls(value: Any?): List<StreamToolCall> {
    val array = value as? JSONArray ?: return emptyList()
    val calls = ArrayList<StreamToolCall>(array.length())
    for (index in 0 until array.length()) {
        val item = array.optJSONObject(index) ?: continue
        calls.add(parseStreamToolCall(item))
    }
    return calls
}

private fun parseStreamToolCall(item: JSONObject): StreamToolCall {
    val rawStatus: Any? = item.opt("tool_call_status")
        ?: item.opt("toolCallStatus")
        ?: item.opt("status")
    val argsValue = firstPresent(item, "tool_call_args", "tool_call_args_json", "toolCallArgs", "toolCallArgsJson", "input")
    val argsDelta = readText(item, "tool_call_args_delta", "toolCallArgsDelta")
    return StreamToolCall(
        id = readText(item, "tool_call_id", "toolCallId", "id"),
        name = readText(item, "tool_name", "toolName", "name"),
        status = normalizeToolStatus(rawStatus),
        args = jsonValueText(argsValue),
        argsDelta = argsDelta,
        result = jsonValueText(
            firstPresent(item, "tool_call_result_data", "toolCallResultData", "tool_call_result_data_json", "result"),
        ),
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

private fun jsonValueText(value: Any?): String? {
    return when (value) {
        null -> null
        is String -> value
        is Number, is Boolean -> value.toString()
        else -> value.toString()
    }
}

private class SseAccumulator {
    private val data = StringBuilder()

    fun accept(line: String): List<StreamEvent> {
        if (line.startsWith(":")) return emptyList()
        if (line.isEmpty()) return dispatch()
        val colon = line.indexOf(':')
        val field = if (colon >= 0) line.substring(0, colon) else line
        if (field != "data") return emptyList()
        var value = if (colon >= 0) line.substring(colon + 1) else ""
        if (value.startsWith(" ")) value = value.substring(1)
        if (data.isNotEmpty()) data.append('\n')
        data.append(value)
        return emptyList()
    }

    fun dispatch(): List<StreamEvent> {
        if (data.isEmpty()) return emptyList()
        val payload = data.toString().trim()
        data.setLength(0)
        if (payload.isEmpty()) return emptyList()
        if (payload == "[DONE]") return listOf(StreamEvent.Done)
        return parseStreamData(payload)
    }
}

/** Сигнал раннего завершения потока: чтение отменяется, событие уже отдано потребителю. */
private class StreamEndSignal : Exception()

private fun isTerminal(event: StreamEvent): Boolean = when (event) {
    is StreamEvent.Done, is StreamEvent.Failure -> true
    is StreamEvent.SessionStatus -> event.type in TERMINAL_STATUS_TYPES
    else -> false
}

/** Превращает строки SSE в события потока; комментарии и пустые строки отбрасываются. */
internal fun sseEvents(lines: Flow<String>): Flow<StreamEvent> = flow {
    val accumulator = SseAccumulator()
    var finished = false
    try {
        lines.collect { line ->
            for (event in accumulator.accept(line)) {
                emit(event)
                if (isTerminal(event)) {
                    finished = true
                    throw StreamEndSignal()
                }
            }
        }
    } catch (e: StreamEndSignal) {
        // Терминальное событие получено: прекращаем чтение, не дожидаясь закрытия потока.
    }
    if (!finished) {
        for (event in accumulator.dispatch()) {
            emit(event)
            if (isTerminal(event)) break
        }
    }
}
