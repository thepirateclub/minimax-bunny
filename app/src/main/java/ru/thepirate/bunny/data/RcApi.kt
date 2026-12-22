package ru.thepirate.bunny.data

import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException
import java.security.MessageDigest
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
        val body = request(accessToken, "GET", "$BASE_PATH/phone/bindings?$query", null)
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
        return request(accessToken, "POST", "$BASE_PATH/pairing/confirm?client=desktop", payload.toString())
    }

    private suspend fun request(
        accessToken: String,
        method: String,
        pathWithQuery: String,
        body: String?,
    ): JSONObject = withContext(Dispatchers.IO) {
        val nowSec = (System.currentTimeMillis() / 1000L).toString()
        val builder = Request.Builder()
            .url(BASE_URL + pathWithQuery)
            .header("Accept", "application/json")
            .header("Authorization", "Bearer $accessToken")
            .header("token", accessToken)
            .header("x-timestamp", nowSec)
            .header("x-signature", md5(nowSec + SIGNATURE_SALT + body.orEmpty()))
        if (body != null) {
            builder.header("Content-Type", "application/json")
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
                throw CloudApiException(res.code, parseErrorCode(raw), null, parseErrorMessage(raw))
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

    private fun parseErrorCode(raw: String): String? {
        val body = try {
            JSONObject(raw)
        } catch (e: Exception) {
            return null
        }
        val nested = body.optJSONObject("error")
        return body.str("code") ?: nested?.str("code")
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
        const val BASE_PATH = "/minimax-cloud/api/v1/remote-control"
        const val SIGNATURE_SALT = "I*7Cf%WZ#S&%1RlZJ&C2"
        val JSON_MEDIA = "application/json".toMediaType()
        val client: OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .build()
    }
}
