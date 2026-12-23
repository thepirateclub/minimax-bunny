package ru.thepirate.bunny.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import ru.thepirate.bunny.R
import ru.thepirate.bunny.data.ChatMessage
import ru.thepirate.bunny.data.ReplyStats

/** Через сколько секунд ожидания предложить мини-игру. */
private const val GAME_OFFER_SECONDS = 20

/**
 * Карточка ожидания ответа Bunny: что происходит сейчас, таймер, среднее время ответа
 * и предложение сыграть в мини-игру, если ответ идёт долго.
 */
@Composable
fun BunnyWaitCard(
    message: ChatMessage,
    modifier: Modifier = Modifier,
    elapsedOverride: Int? = null,
    averageOverride: Long? = null,
) {
    val context = LocalContext.current
    val elapsedSec = elapsedOverride ?: rememberElapsedSeconds(message.timestampMs)
    val averageMs = if (averageOverride != null) {
        averageOverride
    } else {
        remember { ReplyStats.get(context).averageMs() }
    }
    val progress = liveProgress(message, elapsedSec)
    var gameOpen by rememberSaveable { mutableStateOf(false) }
    var dismissed by rememberSaveable { mutableStateOf(false) }

    BunnyCard(modifier = modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TypingDots()
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = waitStageTitle(progress),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = stringResource(R.string.chat_wait_elapsed, formatElapsed(elapsedSec.toLong())) +
                        stringResource(R.string.chat_wait_separator) +
                        averageText(averageMs),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (progress.recent.isNotEmpty()) {
            Column(modifier = Modifier.padding(top = 10.dp)) {
                progress.recent.forEach { step ->
                    val failed = step.status == ActivityStatus.FAILED
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = if (failed) ChatIcons.Alert else step.kind.icon,
                            contentDescription = null,
                            modifier = Modifier.size(14.dp),
                            tint = if (failed) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = stepLabel(step),
                            style = MaterialTheme.typography.labelMedium,
                            color = if (failed) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
        AnimatedVisibility(
            visible = elapsedSec >= GAME_OFFER_SECONDS && !dismissed && !gameOpen,
            enter = fadeIn(tween(220)) + expandVertically(tween(260)),
            exit = fadeOut(tween(160)) + shrinkVertically(tween(220)),
        ) {
            Column {
                Spacer(Modifier.height(12.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Spacer(Modifier.height(12.dp))
                Text(
                    text = stringResource(R.string.chat_game_offer_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.chat_game_offer_text),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BunnyButton(
                        text = stringResource(R.string.chat_game_play),
                        onClick = { gameOpen = true },
                        icon = ChatIcons.Play,
                        compact = true,
                    )
                    BunnyButton(
                        text = stringResource(R.string.chat_game_dismiss),
                        onClick = { dismissed = true },
                        primary = false,
                        compact = true,
                    )
                }
            }
        }
        AnimatedVisibility(
            visible = gameOpen,
            enter = fadeIn(tween(220)) + expandVertically(tween(280)),
            exit = fadeOut(tween(160)) + shrinkVertically(tween(220)),
        ) {
            Column {
                Spacer(Modifier.height(12.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Spacer(Modifier.height(12.dp))
                CarrotCatchGame(onClose = { gameOpen = false })
            }
        }
    }
}

/** Компактная строка, когда ответ уже печатается: точки, время и среднее время ответа. */
@Composable
fun BunnyTypingRow(message: ChatMessage, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val elapsedSec = rememberElapsedSeconds(message.timestampMs)
    val averageMs = remember { ReplyStats.get(context).averageMs() }
    Row(
        modifier = modifier.padding(top = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TypingDots(dotSize = 5.dp)
        Spacer(Modifier.width(8.dp))
        Column {
            Text(
                text = stringResource(R.string.chat_wait_typing) + " " + formatElapsed(elapsedSec.toLong()),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = averageText(averageMs),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun averageText(averageMs: Long?): String =
    if (averageMs != null) {
        stringResource(R.string.chat_wait_average, formatDurationShort(averageMs))
    } else {
        stringResource(R.string.chat_wait_average_unknown)
    }

@Composable
private fun rememberElapsedSeconds(startMs: Long?): Int {
    val start = remember(startMs) { startMs ?: System.currentTimeMillis() }
    var seconds by remember(start) {
        mutableStateOf(((System.currentTimeMillis() - start) / 1000L).toInt().coerceAtLeast(0))
    }
    LaunchedEffect(start) {
        while (true) {
            seconds = ((System.currentTimeMillis() - start) / 1000L).toInt().coerceAtLeast(0)
            delay(500)
        }
    }
    return seconds
}
