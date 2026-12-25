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
import java.util.UUID
import java.util.concurrent.TimeUnit

/** Методы Remote Control для каталога и выбора моделей ПК. */
interface RcModelsGateway {
    suspend fun listConsumerBindings(
        accessToken: String,
        deviceId: String,
        consumerType: String,
    ): List<RcDeviceBinding>

    suspend fun listModels(
        accessToken: String,
        deviceId: String,
        bindingId: Long,
        sessionId: String?,
    ): List<CloudModel>

    suspend fun selectModel(
        accessToken: String,
        deviceId: String,
        bindingId: Long,
        sessionId: String,
        model: CloudModel,
    )
}

internal data class RcHttpResponse(val status: Int, val body: String)

internal interface RcJsonHttp {
    suspend fun execute(
        method: String,
        url: String,
        headers: Map<String, String>,
        body: String?,
    ): RcHttpResponse
}

/** HTTP-запросы шлюза Remote Control на стороне потребителя (телефон). */
open class RcApi internal constructor(private val http: RcJsonHttp) : RcModelsGateway {
    constructor() : this(OkHttpRcJsonHttp())

    override suspend fun listConsumerBindings(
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

    open suspend fun confirmPairing(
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
    open suspend fun listSessions(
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
            parseRcSession(item)?.let { sessions.add(it) }
        }
        val nextCursor = (body.str("next_cursor") ?: body.str("nextCursor"))
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
        val declaredMore = booleanField(body, "has_more") ?: booleanField(body, "hasMore")
        val hasMore = declaredMore ?: (nextCursor != null)
        return CloudPage(sessions, if (hasMore) nextCursor else null, hasMore && nextCursor != null)
    }

    /** Все диалоги проектов ПК: GET /remote-control/projects (включая скрытые из sidebar). */
    open suspend fun listProjects(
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
        val groups = ArrayList<RcProject>()
        for (pIndex in 0 until projects.length()) {
            val group = projects.optJSONObject(pIndex) ?: continue
            val parsed = parseRcProjectGroup(group) ?: continue
            groups.add(parsed.project)
            sessions.addAll(parsed.sessions)
            assigners.addAll(parsed.assignerIds)
            parsed.page?.let { projectPages.add(it) }
        }
        return RcProjectSessions(sessions, assigners.toList(), projectPages, groups)
    }

    /** Остальные диалоги одного проекта ПК: GET /remote-control/project/sessions. */
    open suspend fun listProjectSessions(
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
            val parsed = parseRcSession(item, projectKey = projectKey) ?: continue
            sessions.add(parsed)
            collectAssigner(item, assigners)
        }
        val nextCursor = (body.str("next_cursor") ?: body.str("nextCursor"))
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
        val declaredMore = booleanField(body, "has_more") ?: booleanField(body, "hasMore")
        val hasMore = declaredMore ?: (nextCursor != null)
        return RcProjectSessionPage(sessions, assigners.toList(), nextCursor, hasMore && nextCursor != null)
    }

    /** Метаданные одного диалога ПК: GET /remote-control/session/{id}. */
    open suspend fun getSession(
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
        return parseRcSession(item, fallbackId = sessionId)
    }

    /** История диалога ПК: GET /remote-control/session/{id}/message. */
    open suspend fun listMessages(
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

    /** Байты файла с компьютера: GET /remote-control/file/content. */
    open suspend fun readFileContent(
        accessToken: String,
        deviceId: String,
        bindingId: Long,
        path: String,
        maxBytes: Long,
    ): ByteArray? {
        val ref = rcFileRef(path) ?: return null
        val query = "workspace=" + Uri.encode(ref.workspace) +
            "&path=" + Uri.encode(ref.name) + "&client=desktop"
        val body = requestJson(
            accessToken,
            "GET",
            "$BASE_PATH/file/content?$query",
            null,
            bindingHeaders(deviceId, bindingId),
        )
        return parseRcFileContent(body, maxBytes)
    }

    /** Каталог моделей привязанного ПК: GET /remote-control/models (включая кастомные). */
    override suspend fun listModels(
        accessToken: String,
        deviceId: String,
        bindingId: Long,
        sessionId: String?,
    ): List<CloudModel> {
        val query = buildString {
            append("client=desktop")
            if (!sessionId.isNullOrBlank()) append("&sessionId=").append(Uri.encode(sessionId))
        }
        val body = requestJson(
            accessToken,
            "GET",
            "$BASE_PATH/models?$query",
            null,
            bindingHeaders(deviceId, bindingId),
        )
        return parsePcModelList(body)
    }

    /** Выбор модели сессии на ПК: PUT /remote-control/models/select. */
    override suspend fun selectModel(
        accessToken: String,
        deviceId: String,
        bindingId: Long,
        sessionId: String,
        model: CloudModel,
    ) {
        val payload = modelSelectPayload(model, sessionId).toString()
        val body = requestJson(
            accessToken,
            "PUT",
            "$BASE_PATH/models/select?client=desktop",
            payload,
            bindingHeaders(deviceId, bindingId),
        )
        if (body.opt("success") == false) {
            throw CloudApiException(
                status = 400,
                upstreamCode = body.str("code"),
                baseCode = null,
                serverMessage = body.str("error") ?: body.str("message"),
            )
        }
    }

    /** Отправка в свободный диалог ПК: потоковый POST на agent-stream.minimax.io. */
    open fun sendMessageStream(
        accessToken: String,
        deviceId: String,
        bindingId: Long,
        sessionId: String,
        content: String,
        attachments: List<RcSendAttachment> = emptyList(),
    ): Flow<StreamEvent> {
        val payload = rcSendPayload(content, attachments)
        val url = STREAM_BASE_URL + "$BASE_PATH/session/${Uri.encode(sessionId)}/message?$STREAM_QUERY"
        return sseEvents(streamLines(url, streamHeaders(accessToken, deviceId, bindingId, payload), payload))
    }

    /** Поток текущего хода диалога ПК: POST /remote-control/session/{id}/resume. */
    open fun resumeSessionStream(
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
    open suspend fun sendRemoteMessage(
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
    ): JSONObject {
        val nowSec = (System.currentTimeMillis() / 1000L).toString()
        val headers = linkedMapOf(
            "Accept" to "application/json",
            "Authorization" to "Bearer $accessToken",
            "token" to accessToken,
            "x-timestamp" to nowSec,
            "x-signature" to rcMd5(nowSec + SIGNATURE_SALT + body.orEmpty()),
        )
        if (body != null) headers["Content-Type"] = "application/json"
        headers.putAll(extraHeaders)
        val response = http.execute(method, BASE_URL + pathWithQuery, headers, body)
        val raw = response.body
        if (response.status !in 200..299) {
            throw CloudApiException(response.status, rcErrorCode(raw), rcBaseCode(raw), rcErrorMessage(raw))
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
        return json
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
            "x-signature" to rcMd5(nowSec + SIGNATURE_SALT + payload),
        )
        headers.putAll(bindingHeaders(deviceId, bindingId))
        return headers
    }

    private fun streamLines(url: String, headers: Map<String, String>, body: String): Flow<String> = channelFlow {
        val handle = Http.openStream("POST", url, headers, body)
        if (handle.status !in 200..299) {
            val raw = handle.errorBody.orEmpty()
            handle.close()
            close(CloudApiException(handle.status, rcErrorCode(raw), rcBaseCode(raw), rcErrorMessage(raw)))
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

    private class OkHttpRcJsonHttp : RcJsonHttp {
        override suspend fun execute(
            method: String,
            url: String,
            headers: Map<String, String>,
            body: String?,
        ): RcHttpResponse = withContext(Dispatchers.IO) {
            val builder = Request.Builder().url(url)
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
            response.use { res -> RcHttpResponse(res.code, res.body?.string().orEmpty()) }
        }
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
