package ru.thepirate.bunny.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import ru.thepirate.bunny.R
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val RU_LOCALE: Locale = Locale.forLanguageTag("ru")

fun formatTimestamp(epochMs: Long): String {
    val formatter = DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm", RU_LOCALE)
    return Instant.ofEpochMilli(epochMs).atZone(ZoneId.systemDefault()).format(formatter)
}

/** Короткая длительность для таймера ожидания и среднего времени: 0:12, 1:05. */
fun formatElapsed(seconds: Long): String {
    val safe = seconds.coerceAtLeast(0L)
    return if (safe < 3600) {
        String.format(Locale.US, "%d:%02d", safe / 60, safe % 60)
    } else {
        String.format(Locale.US, "%d:%02d:%02d", safe / 3600, (safe / 60) % 60, safe % 60)
    }
}

/** Короткая запись средней длительности: 38 с, 1 мин 5 с. */
@Composable
fun formatDurationShort(durationMs: Long): String {
    val seconds = (durationMs / 1000L).coerceAtLeast(1L)
    return if (seconds < 60) {
        stringResource(R.string.duration_seconds, seconds)
    } else {
        stringResource(R.string.duration_minutes, seconds / 60, seconds % 60)
    }
}
