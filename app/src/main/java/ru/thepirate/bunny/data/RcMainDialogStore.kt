package ru.thepirate.bunny.data

import android.content.Context

/** Сохранённый вручную ID главного диалога ПК (запасной путь без ссылок на назначения). */
internal class RcMainDialogStore(context: Context) {
    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun get(): String? = prefs.getString(KEY_MAIN_ID, null)?.trim()?.takeIf { it.isNotEmpty() }

    fun save(sessionId: String) {
        prefs.edit().putString(KEY_MAIN_ID, sessionId.trim()).apply()
    }

    private companion object {
        const val PREFS_NAME = "bunny_rc_main"
        const val KEY_MAIN_ID = "main_session_id"
    }
}
