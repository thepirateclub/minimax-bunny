package ru.thepirate.bunny.data

import android.content.Context
import android.net.Uri
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/** Диагностический вызов шлюза Remote Control без печати токенов и тикетов. */
object RcDiagnostics {
    private const val TAG = "BunnyRcDiag"
    private const val BASE = "https://agent.minimax.io/minimax-cloud/api/v1/remote-control"
    private const val SALT = "I*7Cf%WZ#S&%1RlZJ&C2"
    private val JWT_REGEX = Regex("[A-Za-z0-9_-]{8,}\\.[A-Za-z0-9_-]{8,}\\.[A-Za-z0-9_-]{6,}")

    suspend fun run(context: Context, variant: String) = withContext(Dispatchers.IO) {
        val tokens = SessionStore(context).load()
        if (tokens == null) {
            log("no tokens in bunny_auth")
            return@withContext
        }
        val deviceId = RcIdentity.deviceId(context)
        when (variant) {
            "desktop" -> {
                val path = "/desktop/bindings?rc_protocol_version=3&client=desktop"
                request(
                    token = tokens.accessToken,
                    method = "GET",
                    url = BASE + path,
                    body = null,
                    extraHeaders = mapOf(
                        "X-Device-Id" to deviceId,
                        "X-Producer-Type" to "desktop",
                    ),
                )
            }

            "mobile" -> bindings(tokens.accessToken, deviceId, "mobile")
            "cli" -> bindings(tokens.accessToken, deviceId, "cli")
            else -> bindings(tokens.accessToken, deviceId, "phone")
        }
    }

    private fun bindings(token: String, deviceId: String, consumerType: String) {
        val query = "device_id=" + Uri.encode(deviceId) +
            "&consumer_type=" + consumerType +
            "&rc_protocol_version=3&client=desktop"
        request(token, "GET", "$BASE/phone/bindings?$query", null)
    }

    private fun request(
        token: String,
        method: String,
        url: String,
        body: String?,
        extraHeaders: Map<String, String> = emptyMap(),
    ) {
        val nowSec = (System.currentTimeMillis() / 1000L).toString()
        val builder = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .header("Authorization", "Bearer $token")
            .header("token", token)
            .header("x-timestamp", nowSec)
            .header("x-signature", md5(nowSec + SALT + body.orEmpty()))
        extraHeaders.forEach { (name, value) -> builder.header(name, value) }
        val requestBody = body?.toRequestBody("application/json".toMediaType())
        builder.method(method, requestBody)
        log("request $method $url")
        val client = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .build()
        try {
            client.newCall(builder.build()).execute().use { response ->
                val raw = response.body?.string().orEmpty()
                val contentType = response.header("Content-Type").orEmpty()
                log("response status=${response.code} content_type=$contentType body=${sanitize(raw)}")
            }
        } catch (e: Exception) {
            log("network error ${e.javaClass.simpleName}: ${e.message.orEmpty()}")
        }
    }

    private fun sanitize(raw: String): String {
        if (raw.isBlank()) return "<empty>"
        val parsed = try {
            JSONObject(raw)
        } catch (e: Exception) {
            return maskJwt(raw)
        }
        return sanitizeValue(parsed).toString()
    }

    private fun sanitizeValue(value: Any?): Any? = when (value) {
        is JSONObject -> {
            val out = JSONObject()
            for (key in value.keys()) {
                val lower = key.lowercase()
                val secret = lower.contains("ticket") || lower.contains("token") ||
                    lower.contains("auth") || lower.contains("jwt") || lower.contains("secret") ||
                    lower.contains("pairing_code") || lower.contains("user_id") || lower.contains("account")
                out.put(key, if (secret) "<redacted>" else sanitizeValue(value.opt(key)))
            }
            out
        }

        is JSONArray -> {
            val out = JSONArray()
            for (index in 0 until value.length()) out.put(sanitizeValue(value.opt(index)))
            out
        }

        is String -> maskJwt(value)
        else -> value
    }

    private fun maskJwt(value: String): String = JWT_REGEX.replace(value, "<jwt>")

    private fun md5(value: String): String {
        val bytes = MessageDigest.getInstance("MD5").digest(value.toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { byte -> (byte.toInt() and 0xFF).toString(16).padStart(2, '0') }
    }

    private fun log(message: String) {
        if (message.isEmpty()) {
            Log.i(TAG, "")
            return
        }
        var index = 0
        while (index < message.length) {
            val end = minOf(index + 3500, message.length)
            Log.i(TAG, message.substring(index, end))
            index = end
        }
    }
}
