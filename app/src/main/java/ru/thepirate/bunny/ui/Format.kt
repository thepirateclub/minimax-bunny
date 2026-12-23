package ru.thepirate.bunny.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import ru.thepirate.bunny.R
import ru.thepirate.bunny.data.UiLanguage
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

fun formatTimestamp(epochMs: Long, language: UiLanguage = currentUiLanguage()): String {
    val formatter = DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm", language.locale)
    return Instant.ofEpochMilli(epochMs).atZone(ZoneId.systemDefault()).format(formatter)
}

/** Текущий выбранный язык интерфейса для форматирования вне Compose. */
fun currentUiLanguage(): UiLanguage =
    UiLanguage.fromTag(Locale.getDefault().toLanguageTag())

/** Короткая длительность для таймера ожидания и среднего времени: 0:12, 1:05. */
fun formatElapsed(seconds: Long): String {
    val safe = seconds.coerceAtLeast(0L)
    return if (safe < 3600) {
        String.format(Locale.US, "%d:%02d", safe / 60, safe % 60)
    } else {
        String.format(Locale.US, "%d:%02d:%02d", safe / 3600, (safe / 60) % 60, safe % 60)
    }
}

/** Понятное относительное время для карточек проектов и задач. */
@Composable
fun formatRelativeTime(epochMs: Long?, nowMs: Long = System.currentTimeMillis()): String {
    if (epochMs == null) return ""
    val diff = (nowMs - epochMs).coerceAtLeast(0L)
    val minutes = diff / 60_000L
    return when {
        minutes < 1L -> stringResource(R.string.time_now)
        minutes < 60L -> stringResource(R.string.time_minutes_ago, minutes.toInt())
        minutes < 24L * 60L -> stringResource(R.string.time_hours_ago, (minutes / 60L).toInt())
        diff < 7L * 24L * 60L * 60L * 1000L ->
            stringResource(R.string.time_days_ago, (diff / (24L * 60L * 60L * 1000L)).toInt())
        else ->
            stringResource(R.string.time_weeks_ago, (diff / (7L * 24L * 60L * 60L * 1000L)).toInt())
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
