package ru.thepirate.bunny.data

import org.json.JSONObject
import java.security.MessageDigest

/** Подпись запросов Remote Control: MD5 в нижнем регистре. */
internal fun rcMd5(value: String): String {
    val bytes = MessageDigest.getInstance("MD5").digest(value.toByteArray(Charsets.UTF_8))
    return bytes.joinToString("") { byte -> (byte.toInt() and 0xFF).toString(16).padStart(2, '0') }
}

internal fun rcErrorCode(raw: String): String? {
    val body = try {
        JSONObject(raw)
    } catch (e: Exception) {
        return null
    }
    val nested = body.optJSONObject("error")
    return body.str("code") ?: body.str("key") ?: nested?.str("code")
}

internal fun rcBaseCode(raw: String): Int? {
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

internal fun rcErrorMessage(raw: String): String? {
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
