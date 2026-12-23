package ru.thepirate.bunny.data

import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.security.SecureRandom

class OAuthFailure(message: String, val httpStatus: Int? = null) : Exception(message)

/** OAuth 2.0 Device Authorization Flow с PKCE S256, как во входе ПК-версии. */
class OAuthClient {
    data class Pkce(val verifier: String, val challenge: String)

    sealed interface PollResult {
        data class Success(val tokens: TokenSet) : PollResult
        data object Pending : PollResult
        data object SlowDown : PollResult
        data object Denied : PollResult
        data object Expired : PollResult
        data class Failed(val reason: String?, val httpStatus: Int? = null) : PollResult
    }

    sealed interface RefreshResult {
        data class Success(val tokens: TokenSet) : RefreshResult
        data object Rejected : RefreshResult
        data class Failed(val httpStatus: Int? = null) : RefreshResult
    }

    fun createPkce(): Pkce {
        val bytes = ByteArray(32).also { SecureRandom().nextBytes(it) }
        val verifier = base64Url(bytes)
        val challenge = base64Url(sha256(verifier.toByteArray(Charsets.US_ASCII)))
        return Pkce(verifier, challenge)
    }

    suspend fun requestDeviceCode(challenge: String): DeviceAuthorization {
        val form = form(
            "client_id" to CLIENT_ID,
            "scope" to SCOPE,
            "audience" to AUDIENCE,
            "code_challenge" to challenge,
            "code_challenge_method" to "S256",
        )
        val response = Http.request("POST", "$ACCOUNT_BASE/oauth2/device/code", FORM_HEADERS, form)
        if (response.status != 200) throw OAuthFailure("device_code_http_${response.status}", response.status)
        val body = parseObject(response.body)
        val deviceCode = body.str("device_code") ?: throw OAuthFailure("missing_device_code")
        val userCode = body.str("user_code") ?: throw OAuthFailure("missing_user_code")
        val verificationUri = body.str("verification_uri") ?: body.str("verification_url")
            ?: throw OAuthFailure("missing_verification_uri")
        val expiresIn = body.long("expires_in")?.toInt()?.takeIf { it > 0 } ?: 300
        val interval = body.long("interval")?.toInt()?.takeIf { it > 0 } ?: 5
        return DeviceAuthorization(
            deviceCode = deviceCode,
            userCode = userCode,
            verificationUri = verificationUri,
            verificationUriComplete = body.str("verification_uri_complete"),
            expiresInSec = expiresIn,
            intervalSec = interval,
        )
    }

    suspend fun pollToken(deviceCode: String, verifier: String): PollResult {
        val form = form(
            "grant_type" to DEVICE_GRANT_TYPE,
            "device_code" to deviceCode,
            "client_id" to CLIENT_ID,
            "code_verifier" to verifier,
        )
        val response = Http.request("POST", "$TOKEN_URL", FORM_HEADERS, form)
        if (response.status == 200) {
            val tokens = parseToken(response.body, previousRefresh = null)
                ?: return PollResult.Failed("invalid_token_response")
            return PollResult.Success(tokens)
        }
        val error = parseObjectOrNull(response.body)?.str("error")
        return when (error) {
            "authorization_pending" -> PollResult.Pending
            "slow_down" -> PollResult.SlowDown
            "access_denied" -> PollResult.Denied
            "expired_token" -> PollResult.Expired
            else -> PollResult.Failed(error ?: "token_http_${response.status}", response.status)
        }
    }

    suspend fun refresh(refreshToken: String): RefreshResult {
        val form = form(
            "grant_type" to "refresh_token",
            "refresh_token" to refreshToken,
            "client_id" to CLIENT_ID,
            "scope" to SCOPE,
            "audience" to AUDIENCE,
        )
        val response = Http.request("POST", "$TOKEN_URL", FORM_HEADERS, form)
        if (response.status == 200) {
            val tokens = parseToken(response.body, previousRefresh = refreshToken)
                ?: return RefreshResult.Failed(response.status)
            return RefreshResult.Success(tokens)
        }
        // Отказом считаем только явный invalid_grant; 429, 5xx и прочие ответы временные и сессию не сбрасывают.
        val error = parseObjectOrNull(response.body)?.str("error")
        val rejected = response.status in setOf(400, 401, 403) && error == "invalid_grant"
        return if (rejected) RefreshResult.Rejected else RefreshResult.Failed(response.status)
    }

    suspend fun revoke(refreshToken: String) {
        val form = form(
            "token" to refreshToken,
            "token_type_hint" to "refresh_token",
            "client_id" to CLIENT_ID,
        )
        Http.request("POST", "$REVOKE_URL", FORM_HEADERS, form)
    }

    private fun parseToken(raw: String, previousRefresh: String?): TokenSet? {
        val body = parseObjectOrNull(raw) ?: return null
        val access = body.str("access_token")?.takeIf { it.isNotBlank() } ?: return null
        // Сервер может не присылать refresh_token при обмене device_code: сессия живёт до истечения access-токена.
        val refresh = body.str("refresh_token")?.takeIf { it.isNotBlank() } ?: previousRefresh.orEmpty()
        val type = body.str("token_type") ?: "Bearer"
        if (!type.equals("Bearer", ignoreCase = true)) return null
        val expiresIn = body.long("expires_in")?.takeIf { it > 0L } ?: DEFAULT_EXPIRES_IN_SEC
        // Если scope не пришёл ни в ответе, ни в JWT, считаем, что запрошенный scope выдан.
        val scope = scopeString(body.opt("scope")) ?: jwtScope(access) ?: SCOPE
        val hasScope = scope.split(Regex("\\s+")).any { it == SCOPE }
        if (!hasScope) return null
        return TokenSet(
            accessToken = access,
            refreshToken = refresh,
            expiresAtMs = System.currentTimeMillis() + expiresIn * 1000L,
            scope = scope,
        )
    }

    private fun jwtScope(token: String): String? {
        val parts = token.split('.')
        if (parts.size < 2) return null
        return try {
            val payload = parts[1].trimEnd('=')
            val bytes = Base64.decode(payload, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
            val claims = JSONObject(String(bytes, Charsets.UTF_8))
            scopeString(claims.opt("scope")) ?: scopeString(claims.opt("scp"))
        } catch (e: Exception) {
            null
        }
    }

    private fun scopeString(value: Any?): String? = when (value) {
        is String -> value
        is JSONArray -> (0 until value.length())
            .mapNotNull { index -> value.optString(index).takeIf { it.isNotBlank() } }
            .joinToString(" ")
            .takeIf { it.isNotBlank() }
        else -> null
    }

    private fun parseObject(raw: String): JSONObject = parseObjectOrNull(raw) ?: throw OAuthFailure("invalid_json")

    private fun parseObjectOrNull(raw: String): JSONObject? = try {
        JSONObject(raw)
    } catch (e: Exception) {
        null
    }

    private fun form(vararg pairs: Pair<String, String>): String =
        pairs.joinToString("&") { (name, value) -> encode(name) + "=" + encode(value) }

    private fun encode(value: String): String = java.net.URLEncoder.encode(value, "UTF-8")

    private fun base64Url(bytes: ByteArray): String =
        Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)

    private fun sha256(bytes: ByteArray): ByteArray = MessageDigest.getInstance("SHA-256").digest(bytes)

    private companion object {
        const val ACCOUNT_BASE = "https://account.minimax.io"
        const val TOKEN_URL = "$ACCOUNT_BASE/oauth2/token"
        const val REVOKE_URL = "$ACCOUNT_BASE/oauth2/revoke"
        const val CLIENT_ID = "mcode-public"
        const val SCOPE = "agent.default"
        const val AUDIENCE = "agent-backend"
        const val DEVICE_GRANT_TYPE = "urn:ietf:params:oauth:grant-type:device_code"
        const val DEFAULT_EXPIRES_IN_SEC = 3600L
        val FORM_HEADERS = mapOf(
            "Accept" to "application/json",
            "Content-Type" to "application/x-www-form-urlencoded",
        )
    }
}
