package ru.thepirate.bunny.data

import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.security.MessageDigest

class CloudApiException(
    val status: Int,
    val upstreamCode: String?,
    val baseCode: Int?,
    val serverMessage: String? = null,
) : Exception("cloud_api_error")

class InvalidResponseException : Exception("invalid_response")

/** Облачные API аккаунта MiniMax: агенты, чаты, модели, поток сообщений. */
open class CloudApi {
    open suspend fun listAgents(accessToken: String): List<CloudAgent> {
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

    open suspend fun listSessions(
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

    /** Список моделей облака: GET /minimax-cloud/api/v1/config (models). */
    open suspend fun listModels(accessToken: String): List<CloudModel> {
        val body = get(accessToken, "/minimax-cloud/api/v1/config")
        val raw = arrayOrEmpty(body, "models")
        val models = ArrayList<CloudModel>(raw.length())
        for (index in 0 until raw.length()) {
            val item = raw.optJSONObject(index) ?: continue
            val providerId = (item.str("provider_id") ?: item.str("providerId"))?.trim().orEmpty()
            val modelId = (item.str("model_id") ?: item.str("modelId"))?.trim().orEmpty()
            if (providerId.isEmpty() || modelId.isEmpty()) continue
            val displayName = (item.str("display_name") ?: item.str("displayName"))?.trim().orEmpty()
                .ifEmpty { modelId }
            val variant = item.str("variant")?.trim()
                ?.takeIf { it.isNotEmpty() && it != "none-thinking" }
            models.add(
                CloudModel(
                    providerId = providerId,
                    modelId = modelId,
                    displayName = displayName,
                    selected = item.opt("selected") == true,
                    variant = variant,
                )
            )
        }
        return models
    }

    /** Создание облачной сессии: POST /minimax-cloud/api/v1/agent/{agent}/session. */
    open suspend fun createSession(accessToken: String, agentName: String, model: CloudModel?): String {
        val path = "/minimax-cloud/api/v1/agent/${Uri.encode(agentName)}/session"
        val payload = JSONObject()
        if (model != null) payload.put("model", modelObject(model))
        val body = post(accessToken, path, payload.toString())
        val sessionId = readText(body, "session_id", "sessionId")
            ?: body.obj("session")?.let { readText(it, "session_id", "sessionId") }
            ?: body.obj("data")?.let { data ->
                readText(data, "session_id", "sessionId")
                    ?: data.obj("session")?.let { readText(it, "session_id", "sessionId") }
            }
        if (sessionId.isNullOrBlank()) throw InvalidResponseException()
        return sessionId
    }

    open suspend fun listMessages(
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
        return parseMessagePage(body)
    }

    /**
     * Отправка сообщения в облачную сессию: потоковый POST на agent-stream.minimax.io.
     * Возвращает поток событий SSE; ошибка открытия приходит как CloudApiException.
     */
    open fun sendMessageStream(
        accessToken: String,
        sessionId: String,
        content: String,
        model: CloudModel?,
    ): Flow<StreamEvent> {
        val path = "/minimax-cloud/api/v1/session/${Uri.encode(sessionId)}/message"
        val pathWithQuery = "$path?$CLOUD_QUERY"
        val payload = JSONObject().apply {
            put("content", content)
            if (model != null) put("model", modelObject(model))
        }
        val body = payload.toString()
        val headers = linkedMapOf(
            "Accept" to "text/event-stream",
            "Content-Type" to "application/json",
        )
        headers.putAll(authHeaders(accessToken, pathWithQuery, "POST", body))
        return sseEvents(sseLines(STREAM_BASE_URL + pathWithQuery, headers, body))
    }

    private fun sseLines(url: String, headers: Map<String, String>, body: String): Flow<String> = channelFlow {
        val handle = Http.openStream("POST", url, headers, body)
        if (handle.status !in 200..299) {
            val raw = handle.errorBody.orEmpty()
            handle.close()
            close(CloudApiException(handle.status, parseErrorCode(raw), null, parseErrorMessage(raw)))
            return@channelFlow
        }
        launch(Dispatchers.IO) {
            try {
                val reader = handle.reader()
                while (isActive) {
                    val line = reader.readLine() ?: break
                    send(line)
                }
                close()
            } catch (e: IOException) {
                if (isActive) close(NetworkFailure(e)) else close()
            } catch (e: Exception) {
                if (isActive) close(e) else close()
            } finally {
                handle.close()
            }
        }
        awaitClose { handle.close() }
    }

    private suspend fun get(accessToken: String, path: String, query: String? = null): JSONObject {
        val fullQuery = if (query.isNullOrEmpty()) CLOUD_QUERY else "$query&$CLOUD_QUERY"
        val pathWithQuery = "$path?$fullQuery"
        val headers = linkedMapOf("Accept" to "application/json")
        headers.putAll(authHeaders(accessToken, pathWithQuery, "GET", null))
        val response = Http.request("GET", "$BASE_URL$pathWithQuery", headers)
        if (response.status !in 200..299) {
            throw CloudApiException(response.status, parseErrorCode(response.body), null, parseErrorMessage(response.body))
        }
        val body = parseObject(response.body)
        checkBaseResp(body, response.body)
        return body
    }

    private suspend fun post(accessToken: String, path: String, body: String): JSONObject {
        val pathWithQuery = "$path?$CLOUD_QUERY"
        val headers = linkedMapOf(
            "Accept" to "application/json",
            "Content-Type" to "application/json",
        )
        headers.putAll(authHeaders(accessToken, pathWithQuery, "POST", body))
        val response = Http.request("POST", "$BASE_URL$pathWithQuery", headers, body)
        if (response.status !in 200..299) {
            throw CloudApiException(response.status, parseErrorCode(response.body), null, parseErrorMessage(response.body))
        }
        val json = parseObject(response.body)
        checkBaseResp(json, response.body)
        return json
    }

    private fun authHeaders(
        accessToken: String,
        pathWithQuery: String,
        method: String,
        body: String?,
    ): Map<String, String> {
        val nowMs = System.currentTimeMillis()
        val timestamp = (nowMs / 1000L).toString()
        return mapOf(
            "Authorization" to "Bearer $accessToken",
            "x-timestamp" to timestamp,
            "x-signature" to sign(timestamp, body.orEmpty()),
            "yy" to yy(pathWithQuery, method, body, nowMs),
        )
    }

    private fun checkBaseResp(body: JSONObject, raw: String? = null) {
        val base = body.obj("base_resp") ?: body.obj("baseResp")
        val code = base?.int("status_code") ?: base?.int("statusCode")
        if (code != null && code != 0) {
            val message = (base?.str("status_msg") ?: base?.str("statusMsg")) ?: raw?.let { parseErrorMessage(it) }
            throw CloudApiException(502, body.str("code") ?: body.str("key"), code, message)
        }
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

    private fun parseErrorMessage(raw: String): String? {
        val body = try {
            JSONObject(raw)
        } catch (e: Exception) {
            return null
        }
        val errorValue = body.opt("error")
        val errorText = when (errorValue) {
            is String -> errorValue
            is JSONObject -> readText(errorValue, "message", "code")
            else -> null
        }
        val candidates = listOf(
            errorText,
            body.str("message"),
            body.str("msg"),
            body.obj("base_resp")?.str("status_msg"),
            body.obj("baseResp")?.str("status_msg"),
            body.obj("statusInfo")?.str("message"),
            body.str("key"),
            body.str("code"),
        )
        return candidates.firstOrNull { !it.isNullOrBlank() }?.trim()
    }

    private fun arrayOrEmpty(body: JSONObject, key: String): JSONArray {
        if (!body.has(key) || body.isNull(key)) return JSONArray()
        return body.optJSONArray(key) ?: throw InvalidResponseException()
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

    private fun modelObject(model: CloudModel): JSONObject = JSONObject().apply {
        put("provider_id", model.providerId)
        put("model_id", model.modelId)
        model.variant?.takeIf { it.isNotBlank() }?.let { put("variant", it) }
    }

    private fun sign(timestamp: String, body: String): String = md5(timestamp + SIGNATURE_SALT + body)

    /** Подпись yy как в renderer ПК-версии (модуль 752724 + Q). */
    private fun yy(pathWithQuery: String, method: String, body: String?, timeMs: Long): String {
        val bodyPart = if (method == "POST") {
            if (body.isNullOrEmpty()) "{}" else JSONObject.quote(body)
        } else {
            "{}"
        }
        val raw = Uri.encode(pathWithQuery) + "_" + bodyPart + md5(timeMs.toString()) + "ooui"
        return md5(raw)
    }

    private fun md5(value: String): String {
        val digest = MessageDigest.getInstance("MD5").digest(value.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { byte -> (byte.toInt() and 0xFF).toString(16).padStart(2, '0') }
    }

    private companion object {
        const val BASE_URL = "https://code.minimax.io"
        const val STREAM_BASE_URL = "https://agent-stream.minimax.io"
        const val CLOUD_QUERY = "client=desktop&region=en"
        const val SIGNATURE_SALT = "I*7Cf%WZ#S&%1RlZJ&C2"
        val SESSION_STATUS_TYPES = listOf("idle", "started", "error", "aborted")
    }
}
