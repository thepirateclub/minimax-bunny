package ru.thepirate.bunny.data

import android.content.Context

/** Приватное хранилище токенов OAuth. Токены не покидают устройство и не пишутся в логи. */
class SessionStore(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun load(): TokenSet? {
        val access = prefs.getString(KEY_ACCESS, null) ?: return null
        if (access.isEmpty()) return null
        // refresh_token может отсутствовать, если сервер его не выдал: access-токен всё равно рабочий.
        val refresh = prefs.getString(KEY_REFRESH, "").orEmpty()
        val expiresAt = prefs.getLong(KEY_EXPIRES_AT, 0L)
        val scope = prefs.getString(KEY_SCOPE, "").orEmpty()
        return TokenSet(access, refresh, expiresAt, scope)
    }

    fun save(tokens: TokenSet) {
        prefs.edit()
            .putString(KEY_ACCESS, tokens.accessToken)
            .putString(KEY_REFRESH, tokens.refreshToken)
            .putLong(KEY_EXPIRES_AT, tokens.expiresAtMs)
            .putString(KEY_SCOPE, tokens.scope)
            .apply()
    }

    fun clear() {
        prefs.edit().clear().apply()
    }

    private companion object {
        const val PREFS_NAME = "bunny_auth"
        const val KEY_ACCESS = "access_token"
        const val KEY_REFRESH = "refresh_token"
        const val KEY_EXPIRES_AT = "expires_at_ms"
        const val KEY_SCOPE = "scope"
    }
}
