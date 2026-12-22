package ru.thepirate.bunny.data

import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest

class CloudApiException(
    val status: Int,
    val upstreamCode: String?,
    val baseCode: Int?,
) : Exception("cloud_api_error")

class InvalidResponseException : Exception("invalid_response")

/** Облачные сессии и сообщения аккаунта MiniMax (те же пути, что в CloudSessionReader ПК-версии). */
class CloudApi {
    suspend fun listAgents(accessToken: String): List<CloudAgent> {
        val body = get(accessToken, "/minimax-cloud/api/v1/agent")
        val agents = arrayOrEmpty(body, "agents")
        val result = ArrayList<CloudAgent>(agents.length())
        for (index in 0 until agents.length()) {
            val item = agents.optJSONObject(index) ?: continue
            val name = item.str("name")?.trim().orEmpty()
            if (name.isEmpty()) continue
            result.add(CloudAgent(name, item.str("agent_role") ?: item.str("agentRole")))
        }
        return result
    }

    suspend fun listSessions(
        accessToken: String,
        agentName: String,
        cursor: String?,
        limit: Int,
    ): CloudPage<CloudSession> {
        val query = buildString {
            append("limit=").append(limit)
            if (!cursor.isNullOrBlank()) append("&cursor=").append(Uri.encode(cursor))
        }
        val body = get(accessToken, "/minimax-cloud/api/v1/agent/${Uri.encode(agentName)}/session", query)
        val raw = arrayOrEmpty(body, "sessions")
        val sessions = ArrayList<CloudSession>(raw.length())
        for (index in 0 until raw.length()) {
            val item = raw.optJSONObject(index) ?: throw InvalidResponseException()
            val id = item.str("session_id")?.takeIf { it.isNotBlank() }
                ?: item.str("sessionId")?.takeIf { it.isNotBlank() }
                ?: continue
            sessions.add(
                CloudSession(
                    sessionId = id,
                    title = item.str("title") ?: "",
                    agentName = item.str("agent_name") ?: item.str("agentName"),
                    createdAtMs = toEpochMs(item.long("created_at") ?: item.long("createdAt")),
                    updatedAtMs = toEpochMs(item.long("updated_at") ?: item.long("updatedAt")),
                    archived = item.opt("archived") as? Boolean ?: false,
                    status = parseStatus(item.opt("status")),
                )
            )
        }
        val nextCursor = (body.str("next_cursor") ?: body.str("nextCursor"))?.trim()?.takeIf { it.isNotEmpty() }
        val hasMore = hasMore(body, nextCursor)
        return CloudPage(sessions, if (hasMore) nextCursor else null, hasMore)
    }

    suspend fun listMessages(
        accessToken: String,
        sessionId: String,
        before: String?,
        limit: Int,
    ): CloudPage<CloudMessage> {
        val query = buildString {
            append("limit=").append(limit)
            append("&include_attachment_read_urls=false")
            if (!before.isNullOrBlank()) append("&before=").append(Uri.encode(before))
        }
        val body = get(accessToken, "/minimax-cloud/api/v1/session/${Uri.encode(sessionId)}/message", query)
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
            messages.add(
                CloudMessage(
                    msgId = msgId,
                    role = item.str("role") ?: "",
                    timestampMs = toEpochMs(item.long("timestamp")),
                    content = item.str("msg_content") ?: item.str("msgContent") ?: "",
                    msgType = item.int("msg_type") ?: item.int("msgType"),
                    toolCalls = parseToolCalls(item.opt("tool_calls") ?: item.opt("toolCalls")),
                )
            )
        }
        val nextCursor = (body.str("next_cursor") ?: body.str("nextCursor"))?.trim()?.takeIf { it.isNotEmpty() }
        val hasMore = declaredHasMore ?: (nextCursor != null)
        if (hasMore && nextCursor == null) throw InvalidResponseException()
        return CloudPage(messages, if (hasMore) nextCursor else null, hasMore)
    }

    private suspend fun get(accessToken: String, path: String, query: String? = null): JSONObject {
        val fullQuery = if (query.isNullOrEmpty()) "client=desktop" else "$query&client=desktop"
        val timestamp = (System.currentTimeMillis() / 1000L).toString()
        val headers = mapOf(
            "Accept" to "application/json",
            "Authorization" to "Bearer $accessToken",
            "x-timestamp" to timestamp,
            "x-signature" to sign(timestamp),
        )
        val response = Http.request("GET", "$BASE_URL$path?$fullQuery", headers)
        if (response.status !in 200..299) {
            throw CloudApiException(response.status, parseErrorCode(response.body), null)
        }
        val body = parseObject(response.body)
        val base = body.obj("base_resp") ?: body.obj("baseResp")
        val code = base?.int("status_code") ?: base?.int("statusCode")
        if (code != null && code != 0) {
            throw CloudApiException(502, body.str("code") ?: body.str("key"), code)
        }
        return body
    }

    private fun parseObject(raw: String): JSONObject = try {
        JSONObject(raw)
    } catch (e: Exception) {
        throw InvalidResponseException()
    }

    private fun parseErrorCode(raw: String): String? {
        val body = try {
            JSONObject(raw)
        } catch (e: Exception) {
            return null
        }
        body.str("code")?.let { return it }
        body.str("key")?.let { return it }
        val nested = body.obj("error")
        return nested?.str("code")
    }

    private fun arrayOrEmpty(body: JSONObject, key: String): JSONArray {
        if (!body.has(key) || body.isNull(key)) return JSONArray()
        return body.optJSONArray(key) ?: throw InvalidResponseException()
    }

    private fun booleanField(body: JSONObject, key: String): Boolean? {
        if (!body.has(key) || body.isNull(key)) return null
        return body.opt(key) as? Boolean
    }

    private fun hasMore(body: JSONObject, nextCursor: String?): Boolean {
        val declared = booleanField(body, "has_more") ?: booleanField(body, "hasMore")
        return declared != false && nextCursor != null
    }

    private fun parseStatus(value: Any?): String? {
        val code = when (value) {
            is JSONObject -> value.int("type") ?: value.int("status_type") ?: value.int("statusType")
            is Number -> value.toInt()
            else -> null
        } ?: return null
        return SESSION_STATUS_TYPES.getOrNull(code)
    }

    private fun parseToolCalls(value: Any?): List<CloudToolCall> {
        val array = value as? JSONArray ?: return emptyList()
        val calls = ArrayList<CloudToolCall>(array.length())
        for (index in 0 until array.length()) {
            val item = array.optJSONObject(index) ?: continue
            val name = item.str("tool_name") ?: item.str("toolName") ?: continue
            val id = item.str("tool_call_id") ?: item.str("toolCallId") ?: continue
            if (name.isBlank() || id.isBlank()) continue
            calls.add(
                CloudToolCall(
                    toolName = name,
                    toolCallId = id,
                    status = item.int("tool_call_status") ?: item.int("toolCallStatus"),
                    args = item.str("tool_call_args") ?: item.str("toolCallArgs"),
                    result = item.str("tool_call_result_data") ?: item.str("toolCallResultData"),
                )
            )
        }
        return calls
    }

    private fun sign(timestamp: String): String {
        val digest = MessageDigest.getInstance("MD5").digest((timestamp + SIGNATURE_SALT).toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { byte -> (byte.toInt() and 0xFF).toString(16).padStart(2, '0') }
    }

    private companion object {
        const val BASE_URL = "https://code.minimax.io"
        const val SIGNATURE_SALT = "I*7Cf%WZ#S&%1RlZJ&C2"
        val SESSION_STATUS_TYPES = listOf("idle", "started", "error", "aborted")
    }
}
