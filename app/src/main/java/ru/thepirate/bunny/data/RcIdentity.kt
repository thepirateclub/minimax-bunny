package ru.thepirate.bunny.data

import android.content.Context
import android.os.Build
import java.util.UUID

/** Постоянный идентификатор устройства-потребителя Remote Control (UUID v4). */
object RcIdentity {
    private const val PREFS_NAME = "bunny_rc"
    private const val KEY_DEVICE_ID = "consumer_device_id"

    fun deviceId(context: Context): String {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val existing = prefs.getString(KEY_DEVICE_ID, null)
        if (!existing.isNullOrBlank()) return existing
        val fresh = UUID.randomUUID().toString()
        prefs.edit().putString(KEY_DEVICE_ID, fresh).apply()
        return fresh
    }

    fun deviceName(): String = (Build.MANUFACTURER + " " + Build.MODEL).trim().take(64)

    fun platform(): String = "android"
}
