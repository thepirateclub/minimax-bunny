package ru.thepirate.bunny.data

import android.content.Context

/**
 * Чистая нормализация рекорда: значение вне допустимого диапазона приводится к границе.
 * Используется и для отображения, и для записи обратно в то же хранилище.
 */
fun normalizedBestValue(current: Int, maxValid: Int): Int {
    val limit = maxValid.coerceAtLeast(0)
    return current.coerceIn(0, limit)
}

/** Среднее время ответа Bunny и лучший счёт мини-игры. Хранятся локально, без сети. */
class ReplyStats(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun recordDuration(durationMs: Long) {
        if (durationMs <= 0) return
        val count = prefs.getInt(KEY_COUNT, 0)
        val sum = prefs.getLong(KEY_SUM, 0L)
        prefs.edit()
            .putInt(KEY_COUNT, count + 1)
            .putLong(KEY_SUM, sum + durationMs)
            .apply()
    }

    fun averageMs(): Long? {
        val count = prefs.getInt(KEY_COUNT, 0)
        if (count <= 0) return null
        return prefs.getLong(KEY_SUM, 0L) / count
    }

    fun bestScore(): Int = prefs.getInt(KEY_BEST, 0)

    fun recordBest(score: Int) {
        if (score > bestScore()) prefs.edit().putInt(KEY_BEST, score).apply()
    }

    /**
     * Нормализует недопустимый рекорд на месте в том же хранилище: если старое значение
     * выше предела maxValid (например, остаток прежней игры), оно приводится к пределу.
     * Корректное значение не трогается. Возвращает актуальный рекорд.
     */
    fun normalizeBestInPlace(maxValid: Int): Int {
        val current = bestScore()
        val normalized = normalizedBestValue(current, maxValid)
        if (normalized != current) {
            prefs.edit().putInt(KEY_BEST, normalized).apply()
        }
        return normalized
    }

    companion object {
        private const val PREFS_NAME = "bunny_stats"
        private const val KEY_COUNT = "reply_count"
        private const val KEY_SUM = "reply_sum_ms"
        private const val KEY_BEST = "game_best"

        @Volatile
        private var instance: ReplyStats? = null

        private val recorded = java.util.Collections.synchronizedSet(mutableSetOf<String>())

        fun get(context: Context): ReplyStats =
            instance ?: synchronized(this) {
                instance ?: ReplyStats(context.applicationContext).also { instance = it }
            }

        /** Сброс состояния хранилища между тестами; в приложении не вызывается. */
        internal fun resetForTests(context: Context) {
            instance = null
            recorded.clear()
            context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .clear()
                .commit()
        }

        /** Учитывает ответ один раз, даже если экран перерисовался несколько раз. */
        fun recordOnce(context: Context, messageId: String, durationMs: Long) {
            val key = messageId + ":" + durationMs
            if (!recorded.add(key)) return
            if (recorded.size > 200) recorded.clear()
            get(context).recordDuration(durationMs)
        }
    }
}
