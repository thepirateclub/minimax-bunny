package ru.thepirate.bunny.data

import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.TimeUnit

/** HTTP-запросы шлюза Remote Control на стороне потребителя (телефон). */
class RcApi {
    suspend fun listConsumerBindings(
        accessToken: String,
        deviceId: String,
        consumerType: String,
    ): List<RcDeviceBinding> {
        val query = "device_id=" + Uri.encode(deviceId) +
            "&consumer_type=" + consumerType +
            "&rc_protocol_version=3&client=desktop"
        val body = requestJson(accessToken, "GET", "$BASE_PATH/phone/bindings?$query", null)
        val array = body.optJSONArray("bindings") ?: throw InvalidResponseException()
        val result = ArrayList<RcDeviceBinding>(array.length())
        for (index in 0 until array.length()) {
            val item = array.optJSONObject(index) ?: continue
            val bindingId = item.optLong("binding_id", 0L)
            if (bindingId <= 0L) continue
            result.add(
                RcDeviceBinding(
                    bindingId = bindingId,
                    deviceName = item.str("device_name") ?: item.str("display_name"),
                    platform = item.str("platform"),
                    online = item.opt("online") as? Boolean,
                )
            )
        }
        return result
    }

    suspend fun confirmPairing(
        accessToken: String,
        pairingCode: String,
        deviceId: String,
        consumerType: String,
        platform: String,
        deviceName: String,
    ): JSONObject {
        val payload = JSONObject().apply {
            put("pairing_code", pairingCode)
            put("mobile_device_id", deviceId)
            put("consumer_type", consumerType)
            put("rc_protocol_version", 3)
            put("mobile_platform", platform)
            if (deviceName.isNotBlank()) put("device_name", deviceName)
        }
        return requestJson(accessToken, "POST", "$BASE_PATH/pairing/confirm?client=desktop", payload.toString())
    }

    /** Список диалогов привязанного ПК: GET /remote-control/sidebar/session. */
    suspend fun listSessions(
        accessToken: String,
        deviceId: String,
        bindingId: Long,
        cursor: String?,
    ): CloudPage<RcPcSession> {
        val query = buildString {
            append("client=desktop")
            if (!cursor.isNullOrBlank()) append("&cursor=").append(Uri.encode(cursor))
        }
        val body = requestJson(
            accessToken,
            "GET",
            "$BASE_PATH/sidebar/session?$query",
            null,
            bindingHeaders(deviceId, bindingId),
        )
        val raw = body.optJSONArray("sessions") ?: throw InvalidResponseException()
        val sessions = ArrayList<RcPcSession>(raw.length())
        for (index in 0 until raw.length()) {
            val item = raw.optJSONObject(index) ?: continue
            val id = item.str("session_id")?.takeIf { it.isNotBlank() }
                ?: item.str("sessionId")?.takeIf { it.isNotBlank() }
                ?: continue
            val status = item.obj("status") ?: item.obj("status_info")
            sessions.add(
                RcPcSession(
                    sessionId = id,
                    title = (item.str("title") ?: "").trim(),
                    updatedAtMs = toEpochMs(item.long("updated_at") ?: item.long("updatedAt")),
                    running = (status?.int("type") ?: item.int("status_type")) == 1,
                )
            )
        }
        val nextCursor = (body.str("next_cursor") ?: body.str("nextCursor"))
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
        val declaredMore = booleanField(body, "has_more") ?: booleanField(body, "hasMore")
        val hasMore = declaredMore ?: (nextCursor != null)
        return CloudPage(sessions, if (hasMore) nextCursor else null, hasMore && nextCursor != null)
    }

    /** Все диалоги проектов ПК: GET /remote-control/projects (включая скрытые из sidebar). */
    suspend fun listProjects(
        accessToken: String,
        deviceId: String,
        bindingId: Long,
    ): RcProjectSessions {
        val body = requestJson(
            accessToken,
            "GET",
            "$BASE_PATH/projects?client=desktop&limit=100&session_limit=100",
            null,
            bindingHeaders(deviceId, bindingId),
        )
        val projects = body.optJSONArray("projects") ?: throw InvalidResponseException()
        val sessions = ArrayList<RcPcSession>()
        val assigners = LinkedHashSet<String>()
        val projectPages = ArrayList<RcProjectPage>()
        for (pIndex in 0 until projects.length()) {
            val group = projects.optJSONObject(pIndex) ?: continue
            val projectKey = group.obj("project")?.str("key")?.takeIf { it.isNotBlank() }
            val hasMoreSessions = booleanField(group, "has_more_sessions") ?: false
            if (projectKey != null && hasMoreSessions) {
                projectPages.add(
                    RcProjectPage(
                        projectKey = projectKey,
                        hasMoreSessions = true,
                        nextSessionCursor = group.str("next_session_cursor")?.takeIf { it.isNotBlank() },
                    )
                )
            }
            val items = group.optJSONArray("sessions") ?: continue
            for (sIndex in 0 until items.length()) {
                val entry = items.optJSONObject(sIndex) ?: continue
                val item = entry.obj("session") ?: continue
                val id = item.str("session_id")?.takeIf { it.isNotBlank() } ?: continue
                val status = item.obj("status")
                val title = (item.str("title") ?: "").trim()
                val visibility = item.str("visibility")
                val agentName = item.str("agent_name")
                val sessionType = item.int("session_type")
                sessions.add(
                    RcPcSession(
                        sessionId = id,
                        title = title,
                        updatedAtMs = toEpochMs(item.long("updated_at")),
                        running = (status?.int("status_type") ?: item.int("status_type")) == 1,
                        isMain = isMainDialog(sessionType, visibility, agentName),
                        agentName = agentName,
                        sessionType = sessionType,
                        visibility = visibility,
                    )
                )
                collectAssigner(item, assigners)
            }
        }
        return RcProjectSessions(sessions, assigners.toList(), projectPages)
    }

    /** Остальные диалоги одного проекта ПК: GET /remote-control/project/sessions. */
    suspend fun listProjectSessions(
        accessToken: String,
        deviceId: String,
        bindingId: Long,
        projectKey: String,
        cursor: String?,
    ): RcProjectSessionPage {
        val query = buildString {
            append("client=desktop&limit=100&project_key=").append(Uri.encode(projectKey))
            if (!cursor.isNullOrBlank()) append("&cursor=").append(Uri.encode(cursor))
        }
        val body = requestJson(
            accessToken,
            "GET",
            "$BASE_PATH/project/sessions?$query",
            null,
            bindingHeaders(deviceId, bindingId),
        )
        val raw = body.optJSONArray("sessions") ?: throw InvalidResponseException()
        val sessions = ArrayList<RcPcSession>(raw.length())
        val assigners = LinkedHashSet<String>()
        for (index in 0 until raw.length()) {
            val entry = raw.optJSONObject(index) ?: continue
            val item = entry.obj("session") ?: entry
            val id = item.str("session_id")?.takeIf { it.isNotBlank() }
                ?: item.str("sessionId")?.takeIf { it.isNotBlank() }
                ?: continue
            val status = item.obj("status") ?: item.obj("status_info")
            val title = (item.str("title") ?: "").trim()
            val visibility = item.str("visibility")
            val agentName = item.str("agent_name") ?: item.str("agentName")
            val sessionType = item.int("session_type")
            sessions.add(
                RcPcSession(
                    sessionId = id,
                    title = title,
                    updatedAtMs = toEpochMs(item.long("updated_at") ?: item.long("updatedAt")),
                    running = (status?.int("status_type") ?: status?.int("type") ?: item.int("status_type")) == 1,
                    isMain = isMainDialog(sessionType, visibility, agentName),
                    agentName = agentName,
                    sessionType = sessionType,
                    visibility = visibility,
                )
            )
            collectAssigner(item, assigners)
        }
        val nextCursor = (body.str("next_cursor") ?: body.str("nextCursor"))
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
        val declaredMore = booleanField(body, "has_more") ?: booleanField(body, "hasMore")
        val hasMore = declaredMore ?: (nextCursor != null)
        return RcProjectSessionPage(sessions, assigners.toList(), nextCursor, hasMore && nextCursor != null)
    }

    private fun collectAssigner(item: JSONObject, out: MutableSet<String>) {
        item.obj("assignment")?.str("assigner_session_id")
            ?.takeIf { it.isNotBlank() }
            ?.let { out.add(it) }
        item.str("purpose")
            ?.takeIf { it.startsWith(ASSIGNMENT_PREFIX) }
            ?.removePrefix(ASSIGNMENT_PREFIX)
            ?.takeIf { it.isNotBlank() }
            ?.let { out.add(it) }
    }

    /** Метаданные одного диалога ПК: GET /remote-control/session/{id}. */
    suspend fun getSession(
        accessToken: String,
        deviceId: String,
        bindingId: Long,
        sessionId: String,
    ): RcPcSession? {
        val body = requestJson(
            accessToken,
            "GET",
            "$BASE_PATH/session/${Uri.encode(sessionId)}?client=desktop",
            null,
            bindingHeaders(deviceId, bindingId),
        )
        val item = body.obj("session") ?: return null
        val id = item.str("session_id")?.takeIf { it.isNotBlank() } ?: sessionId
        val status = item.obj("status")
        val title = (item.str("title") ?: "").trim()
        val visibility = item.str("visibility")
        val agentName = item.str("agent_name")
        val sessionType = item.int("session_type")
        return RcPcSession(
            sessionId = id,
            title = title,
            updatedAtMs = toEpochMs(item.long("updated_at")),
            running = (status?.int("status_type") ?: item.int("status_type")) == 1,
            isMain = isMainDialog(sessionType, visibility, agentName),
            agentName = agentName,
            sessionType = sessionType,
            visibility = visibility,
        )
    }

    /** История диалога ПК: GET /remote-control/session/{id}/message. */
    suspend fun listMessages(
        accessToken: String,
        deviceId: String,
        bindingId: Long,
        sessionId: String,
        before: String?,
        limit: Int,
    ): CloudPage<CloudMessage> {
        val query = buildString {
            append("limit=").append(limit)
            append("&client=desktop")
            if (!before.isNullOrBlank()) append("&before=").append(Uri.encode(before))
        }
        val body = requestJson(
            accessToken,
            "GET",
            "$BASE_PATH/session/${Uri.encode(sessionId)}/message?$query",
            null,
            bindingHeaders(deviceId, bindingId),
        )
        return parseMessagePage(body)
    }

    /** Отправка в свободный диалог ПК: потоковый POST на agent-stream.minimax.io. */
    fun sendMessageStream(
        accessToken: String,
        deviceId: String,
        bindingId: Long,
        sessionId: String,
        content: String,
    ): Flow<StreamEvent> {
        val payload = JSONObject().apply { put("content", content) }.toString()
        val url = STREAM_BASE_URL + "$BASE_PATH/session/${Uri.encode(sessionId)}/message?$STREAM_QUERY"
        return sseEvents(streamLines(url, streamHeaders(accessToken, deviceId, bindingId, payload), payload))
    }

    /** Поток текущего хода диалога ПК: POST /remote-control/session/{id}/resume. */
    fun resumeSessionStream(
        accessToken: String,
        deviceId: String,
        bindingId: Long,
        sessionId: String,
    ): Flow<StreamEvent> {
        val payload = "{}"
        val url = STREAM_BASE_URL + "$BASE_PATH/session/${Uri.encode(sessionId)}/resume?$STREAM_QUERY"
        return sseEvents(streamLines(url, streamHeaders(accessToken, deviceId, bindingId, payload), payload))
    }

    /** Доставка сообщения в диалог ПК, в том числе занятый: POST .../remote-message. */
    suspend fun sendRemoteMessage(
        accessToken: String,
        deviceId: String,
        bindingId: Long,
        sessionId: String,
        content: String,
        senderSessionId: String,
        senderDeviceName: String,
    ): RcRemoteMessageResult {
        val payload = JSONObject().apply {
            put("content", content)
            put("sender", JSONObject().apply {
                put("session_id", senderSessionId)
                if (senderDeviceName.isNotBlank()) put("device_name", senderDeviceName)
            })
            put("idempotency_key", UUID.randomUUID().toString())
        }.toString()
        val body = requestJson(
            accessToken,
            "POST",
            "$BASE_PATH/session/${Uri.encode(sessionId)}/remote-message?client=desktop",
            payload,
            bindingHeaders(deviceId, bindingId),
        )
        return RcRemoteMessageResult(
            mode = body.str("mode")?.trim()?.takeIf { it.isNotEmpty() },
            turnId = body.str("turn_id") ?: body.str("turnId"),
            queueItemId = body.str("queue_item_id") ?: body.str("queueItemId"),
        )
    }

    private suspend fun requestJson(
        accessToken: String,
        method: String,
        pathWithQuery: String,
        body: String?,
        extraHeaders: Map<String, String> = emptyMap(),
    ): JSONObject = withContext(Dispatchers.IO) {
        val nowSec = (System.currentTimeMillis() / 1000L).toString()
        val headers = linkedMapOf(
            "Accept" to "application/json",
            "Authorization" to "Bearer $accessToken",
            "token" to accessToken,
            "x-timestamp" to nowSec,
            "x-signature" to md5(nowSec + SIGNATURE_SALT + body.orEmpty()),
        )
        if (body != null) headers["Content-Type"] = "application/json"
        headers.putAll(extraHeaders)
        val builder = Request.Builder().url(BASE_URL + pathWithQuery)
        headers.forEach { (name, value) -> builder.header(name, value) }
        if (body != null) {
            builder.method(method, body.toRequestBody(JSON_MEDIA))
        } else {
            builder.method(method, null)
        }
        val response = try {
            client.newCall(builder.build()).execute()
        } catch (e: IOException) {
            throw NetworkFailure(e)
        }
        response.use { res ->
            val raw = res.body?.string().orEmpty()
            if (res.code !in 200..299) {
                throw CloudApiException(res.code, parseErrorCode(raw), parseBaseCode(raw), parseErrorMessage(raw))
            }
            val json = try {
                JSONObject(raw)
            } catch (e: Exception) {
                throw InvalidResponseException()
            }
            val baseResp = json.optJSONObject("base_resp")
            val baseCode = baseResp?.optInt("status_code", 0) ?: 0
            if (baseCode != 0) {
                throw CloudApiException(502, json.str("code"), baseCode, baseResp?.str("status_msg"))
            }
            json
        }
    }

    private fun bindingHeaders(deviceId: String, bindingId: Long): Map<String, String> = mapOf(
        "X-Binding-Id" to bindingId.toString(),
        "X-Consumer-Device-Id" to deviceId,
        "X-Mobile-Device-Id" to deviceId,
        "X-RC-Error-Contract" to "v2",
    )

    private fun streamHeaders(
        accessToken: String,
        deviceId: String,
        bindingId: Long,
        payload: String,
    ): Map<String, String> {
        val nowSec = (System.currentTimeMillis() / 1000L).toString()
        val headers = linkedMapOf(
            "Accept" to "text/event-stream",
            "Content-Type" to "application/json",
            "Authorization" to "Bearer $accessToken",
            "token" to accessToken,
            "x-timestamp" to nowSec,
            "x-signature" to md5(nowSec + SIGNATURE_SALT + payload),
        )
        headers.putAll(bindingHeaders(deviceId, bindingId))
        return headers
    }

    private fun streamLines(url: String, headers: Map<String, String>, body: String): Flow<String> = channelFlow {
        val handle = Http.openStream("POST", url, headers, body)
        if (handle.status !in 200..299) {
            val raw = handle.errorBody.orEmpty()
            handle.close()
            close(CloudApiException(handle.status, parseErrorCode(raw), parseBaseCode(raw), parseErrorMessage(raw)))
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

    private fun parseErrorCode(raw: String): String? {
        val body = try {
            JSONObject(raw)
        } catch (e: Exception) {
            return null
        }
        val nested = body.optJSONObject("error")
        return body.str("code") ?: body.str("key") ?: nested?.str("code")
    }

    private fun parseBaseCode(raw: String): Int? {
        val body = try {
            JSONObject(raw)
        } catch (e: Exception) {
            return null
        }
        val code = body.optJSONObject("base_resp")?.optInt("status_code", 0)
            ?: body.optJSONObject("baseResp")?.optInt("status_code", 0)
            ?: 0
        return code.takeIf { it != 0 }
    }

    private fun parseErrorMessage(raw: String): String? {
        val body = try {
            JSONObject(raw)
        } catch (e: Exception) {
            return null
        }
        val error = body.opt("error")
        val errorText = when (error) {
            is String -> error
            is JSONObject -> error.str("message") ?: error.str("code")
            else -> null
        }
        return listOf(
            errorText,
            body.str("message"),
            body.str("msg"),
            body.optJSONObject("base_resp")?.str("status_msg"),
            body.str("code"),
        ).firstOrNull { !it.isNullOrBlank() }?.trim()
    }

    private fun md5(value: String): String {
        val bytes = MessageDigest.getInstance("MD5").digest(value.toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { byte -> (byte.toInt() and 0xFF).toString(16).padStart(2, '0') }
    }

    private companion object {
        const val BASE_URL = "https://agent.minimax.io"
        const val STREAM_BASE_URL = "https://agent-stream.minimax.io"
        const val BASE_PATH = "/minimax-cloud/api/v1/remote-control"
        const val STREAM_QUERY = "client=desktop&region=en"
        const val SIGNATURE_SALT = "I*7Cf%WZ#S&%1RlZJ&C2"
        const val ASSIGNMENT_PREFIX = "bunny-assignment:"
        val JSON_MEDIA = "application/json".toMediaType()
        val client: OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .build()
    }
}
