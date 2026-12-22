package ru.thepirate.bunny.data

import org.json.JSONObject

internal fun JSONObject.str(key: String): String? {
    if (!has(key) || isNull(key)) return null
    return when (val value = opt(key)) {
        is String -> value
        is Number -> value.toString()
        else -> null
    }
}

internal fun JSONObject.long(key: String): Long? {
    if (!has(key) || isNull(key)) return null
    return when (val value = opt(key)) {
        is Number -> value.toLong()
        is String -> value.toLongOrNull()
        else -> null
    }
}

internal fun JSONObject.int(key: String): Int? = long(key)?.toInt()

internal fun JSONObject.obj(key: String): JSONObject? {
    if (!has(key) || isNull(key)) return null
    return optJSONObject(key)
}

/** Секунды и миллисекунды от сервера приводятся к миллисекундам. */
internal fun toEpochMs(value: Long?): Long? {
    if (value == null || value <= 0L) return null
    return if (value < 10_000_000_000L) value * 1000L else value
}
