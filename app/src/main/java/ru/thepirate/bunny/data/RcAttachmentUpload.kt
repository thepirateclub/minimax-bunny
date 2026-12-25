package ru.thepirate.bunny.data

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException
import java.net.URL
import java.util.concurrent.TimeUnit

/** Вложение, готовое к отправке в диалог ПК: шлюз сам превращает ключ объекта в адрес для ПК. */
data class RcSendAttachment(
    val type: String,
    val fileName: String,
    val mimeType: String,
    val objectKey: String,
)

internal data class RcUploadInstruction(
    val objectKey: String,
    val url: String,
    val method: String,
    val formFields: Map<String, String>,
)

/** Сбой подготовки или загрузки вложения: код показывается пользователю без сырых адресов. */
internal class RcAttachmentUploadError(val code: String) : Exception(code)

internal interface RcAttachmentUploadGateway {
    suspend fun prepare(
        accessToken: String,
        name: String,
        mimeType: String,
        sizeBytes: Long,
    ): RcUploadInstruction

    suspend fun upload(
        instruction: RcUploadInstruction,
        name: String,
        mimeType: String,
        bytes: ByteArray,
    )
}

/** Загрузка вложения в хранилище: подготовка на шлюзе, затем прямая отправка формы в хранилище. */
internal class RcAttachmentUploader(
    private val gateway: RcAttachmentUploadGateway = OkHttpUploadGateway(),
) {
    suspend fun upload(token: String, name: String, mimeType: String, bytes: ByteArray): String {
        if (bytes.isEmpty()) throw RcAttachmentUploadError("empty_attachment")
        val mime = mimeType.substringBefore(';').trim().lowercase().ifBlank { mimeFromName(name) }
        val instruction = gateway.prepare(token, name, mime, bytes.size.toLong())
        try {
            validateUploadInstruction(instruction, mime, bytes.size.toLong())
        } catch (e: RcAttachmentUploadError) {
            // Причина отказа видна в журнале: код проверки без адресов, ключей и подписей.
            logUpload("code=" + e.code)
            throw e
        }
        gateway.upload(instruction, name, mime, bytes)
        return instruction.objectKey
    }
}

private val OBJECT_KEY = Regex("^[0-9a-f]{8}-[0-9a-f]{4}-[1-5][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$")

/** Хранилища, которым ПК-клиент доверяет загрузку: другим хостам байты файла не отправляются. */
private val TRUSTED_UPLOAD_HOSTS = setOf(
    "matrix-internal-cn.oss-cn-shanghai.aliyuncs.com",
    "matrix-internal.oss-us-east-1.aliyuncs.com",
)

/** Инструкция загрузки проверяется до отправки байтов: ключ, адрес и поля формы должны совпадать. */
internal fun validateUploadInstruction(
    instruction: RcUploadInstruction,
    mimeType: String,
    sizeBytes: Long,
) {
    if (!OBJECT_KEY.matches(instruction.objectKey)) {
        throw RcAttachmentUploadError("invalid_object_key")
    }
    if (!instruction.method.equals("POST", ignoreCase = true)) {
        throw RcAttachmentUploadError("invalid_method")
    }
    val url = try {
        URL(instruction.url)
    } catch (e: Exception) {
        throw RcAttachmentUploadError("invalid_upload_url")
    }
    // Шлюз отдаёт адрес хранилища без завершающего слэша: путь такого адреса пуст, и это корень.
    val path = url.path.ifEmpty { "/" }
    if (url.protocol != "https" || url.userInfo != null || url.port != -1 ||
        path != "/" || url.query != null || url.ref != null ||
        url.host.lowercase() !in TRUSTED_UPLOAD_HOSTS
    ) {
        throw RcAttachmentUploadError("untrusted_upload_url")
    }
    val fields = instruction.formFields
    if (fields.containsKey("file")) {
        throw RcAttachmentUploadError("invalid_form_fields")
    }
    if (fields["key"] != instruction.objectKey) {
        throw RcAttachmentUploadError("invalid_form_fields")
    }
    if (fields["success_action_status"] != "204") {
        throw RcAttachmentUploadError("invalid_form_fields")
    }
    if (fields["x-oss-meta-mxa-size"] != sizeBytes.toString()) {
        throw RcAttachmentUploadError("invalid_form_fields")
    }
    if (fields["x-oss-meta-mxa-purpose"] != REMOTE_CONTROL_PURPOSE_NAME) {
        throw RcAttachmentUploadError("invalid_form_fields")
    }
    if (fields["Content-Type"] != mimeType || fields["x-oss-content-type"] != mimeType) {
        throw RcAttachmentUploadError("invalid_form_fields")
    }
    if (fields["x-oss-object-acl"] != "private" || fields["x-oss-forbid-overwrite"] != "true") {
        throw RcAttachmentUploadError("invalid_form_fields")
    }
    if (fields["OSSAccessKeyId"].isNullOrBlank() || fields["policy"].isNullOrBlank() ||
        fields["Signature"].isNullOrBlank()
    ) {
        throw RcAttachmentUploadError("invalid_form_fields")
    }
}

internal const val REMOTE_CONTROL_PURPOSE_NAME = "REMOTE_CONTROL_ATTACHMENT"
internal const val REMOTE_CONTROL_UPLOAD_PURPOSE = 8

private const val UPLOAD_LOG_TAG = "BunnyUpload"

/** Запись в журнал не должна ломать отправку: в модульных тестах журнала нет. */
private fun logUpload(message: String) {
    runCatching { Log.w(UPLOAD_LOG_TAG, message.take(600)) }
}

private class OkHttpUploadGateway : RcAttachmentUploadGateway {
    override suspend fun prepare(
        accessToken: String,
        name: String,
        mimeType: String,
        sizeBytes: Long,
    ): RcUploadInstruction = withContext(Dispatchers.IO) {
        val payload = JSONObject().apply {
            put("purpose", REMOTE_CONTROL_UPLOAD_PURPOSE)
            put("file_name", name)
            put("mime_type", mimeType)
            put("size_bytes", sizeBytes)
        }.toString()
        val nowSec = (System.currentTimeMillis() / 1000L).toString()
        val request = Request.Builder()
            .url("$UPLOAD_BASE_URL$UPLOAD_PATH?$UPLOAD_QUERY")
            .header("Accept", "application/json")
            .header("Authorization", "Bearer $accessToken")
            .header("token", accessToken)
            .header("x-timestamp", nowSec)
            .header("x-signature", rcMd5(nowSec + SIGNATURE_SALT + payload))
            .post(payload.toRequestBody(JSON_MEDIA))
            .build()
        val response = try {
            client.newCall(request).execute()
        } catch (e: IOException) {
            throw NetworkFailure(e)
        }
        response.use { res ->
            val raw = res.body?.string().orEmpty()
            if (res.code !in 200..299) {
                throw CloudApiException(res.code, rcErrorCode(raw), rcBaseCode(raw), rcErrorMessage(raw))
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
            val body = json.obj("data") ?: json
            val objectKey = body.str("object_key") ?: throw InvalidResponseException()
            val instruction = body.obj("upload_instruction") ?: throw InvalidResponseException()
            val url = instruction.str("url") ?: throw InvalidResponseException()
            val method = instruction.str("method") ?: throw InvalidResponseException()
            val fieldsJson = instruction.obj("form_fields") ?: throw InvalidResponseException()
            val fields = LinkedHashMap<String, String>()
            fieldsJson.keys().forEach { key -> fields[key] = fieldsJson.opt(key)?.toString().orEmpty() }
            RcUploadInstruction(objectKey, url, method, fields)
        }
    }

    override suspend fun upload(
        instruction: RcUploadInstruction,
        name: String,
        mimeType: String,
        bytes: ByteArray,
    ) = withContext(Dispatchers.IO) {
        val form = MultipartBody.Builder().setType(MultipartBody.FORM)
        instruction.formFields.forEach { (key, value) -> form.addFormDataPart(key, value) }
        form.addFormDataPart("file", name, bytes.toRequestBody(mimeType.toMediaTypeOrNull()))
        val request = Request.Builder().url(instruction.url).post(form.build()).build()
        val response = try {
            uploadClient.newCall(request).execute()
        } catch (e: IOException) {
            throw NetworkFailure(e)
        }
        response.use { res ->
            if (res.code != 204) {
                val raw = res.body?.string().orEmpty()
                // Ответ хранилища без ключей и подписей: по нему видна причина отказа.
                logUpload(
                    "name=" + name + " size=" + bytes.size + " status=" + res.code +
                        " proto=" + res.protocol + " body=" + raw,
                )
                throw RcAttachmentUploadError("upload_failed")
            }
        }
    }

    private companion object {
        const val UPLOAD_BASE_URL = "https://agent.minimax.io"
        const val UPLOAD_PATH = "/minimax-cloud/api/v1/uploads/prepare"
        const val UPLOAD_QUERY = "client=desktop&region=en"
        const val SIGNATURE_SALT = "I*7Cf%WZ#S&%1RlZJ&C2"
        val JSON_MEDIA = "application/json".toMediaType()
        val client: OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .build()
        val uploadClient: OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .writeTimeout(120, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .build()
    }
}
