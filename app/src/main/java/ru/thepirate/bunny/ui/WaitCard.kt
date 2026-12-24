package ru.thepirate.bunny.ui

import android.animation.ValueAnimator
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import ru.thepirate.bunny.R
import ru.thepirate.bunny.data.ChatMessage
import ru.thepirate.bunny.data.ReplyStats

/**
 * Карточка ожидания ответа Bunny: что происходит сейчас, одна короткая строка метрик,
 * дышащая морковка и предложение сыграть в мини-игру, если ответ идёт долго.
 */
@Composable
fun BunnyWaitCard(
    message: ChatMessage,
    modifier: Modifier = Modifier,
    elapsedOverride: Int? = null,
    averageOverride: Long? = null,
    nowOverrideMs: Long? = null,
    turnUi: TurnUi = TurnUi(),
    standaloneGamePanel: Boolean = false,
    onGameOpenChange: (Boolean) -> Unit = {},
) {
    val context = LocalContext.current
    val elapsedSec = elapsedOverride ?: rememberElapsedSeconds(message.timestampMs)
    val storedAverage = remember { ReplyStats.get(context).averageMs() }
    val averageMs = waitAverageMs(averageOverride ?: storedAverage)
    val waiting = isWaitingAnswer(message.role, message.streaming)
    val progress = liveProgress(message, elapsedSec)
    var dismissed by rememberSaveable { mutableStateOf(false) }
    val elapsedText = stringResource(
        R.string.chat_wait_elapsed,
        formatElapsed(elapsedSec.toLong()),
    )
    val averageText = if (averageMs != null) {
        stringResource(R.string.chat_wait_average, formatDurationShort(averageMs))
    } else {
        null
    }
    val metrics = waitMetricsLine(elapsedText, averageText, stringResource(R.string.chat_wait_separator))
    val liveNowMs = nowOverrideMs ?: rememberTickingNowMs()
    val cardUi = waitCardUi(turnUi, liveNowMs, standaloneGamePanel)
    val offerVisible = waitGameOfferVisible(elapsedSec, dismissed, cardUi.gameOpen) && !cardUi.offerSuppressed

    BunnyCard(modifier = modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BreathingCarrot(
                waiting = waiting,
                modifier = Modifier.size(36.dp),
            )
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
                    text = metrics,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (progress.recent.isNotEmpty()) {
            Column(modifier = Modifier.padding(top = 10.dp)) {
                progress.recent.forEachIndexed { index, step ->
                    val key = step.id.ifBlank { step.kind.name + "-" + index }
                    ActivityLine(step = step, key = "wait-" + key, modifier = Modifier)
                }
            }
        }
        // Во время ожидания шаги остаются подробным живым списком внутри карточки;
        // сворачивание в одну строку применяется только к завершённой задаче.
        AnimatedVisibility(
            visible = offerVisible,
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
                        onClick = { onGameOpenChange(true) },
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
            visible = cardUi.gamePanelVisible,
            enter = fadeIn(tween(220)) + expandVertically(tween(280)),
            exit = fadeOut(tween(160)) + shrinkVertically(tween(220)),
        ) {
            Column {
                Spacer(Modifier.height(12.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Spacer(Modifier.height(12.dp))
                CarrotCatchGame(onClose = { onGameOpenChange(false) })
            }
        }
    }
}

/** Векторная морковка проекта: тихо дышит только на реальном ожидании и при включённых анимациях. */
@Composable
fun BreathingCarrot(waiting: Boolean, modifier: Modifier = Modifier) {
    val animationsEnabled = remember { ValueAnimator.areAnimatorsEnabled() }
    val active = CarrotBreath.isActive(waiting, animationsEnabled)
    val scale = if (active) {
        val transition = rememberInfiniteTransition(label = "carrotBreath")
        val phase by transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(1400, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "carrotBreathScale",
        )
        CarrotBreath.scale(phase, waiting, animationsEnabled)
    } else {
        1f
    }
    Icon(
        imageVector = ChatIcons.Carrot,
        contentDescription = stringResource(R.string.chat_game_carrot),
        modifier = modifier.graphicsLayer {
            scaleX = scale
            scaleY = scale
        },
        tint = Color.Unspecified,
    )
}

/** Заметная плашка, когда ответ пришёл, пока была открыта мини-игра. */
@Composable
fun AnswerArrivedNotice(modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = ChatIcons.Check,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.chat_answer_arrived_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = stringResource(R.string.chat_answer_arrived_text),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}

/** Компактная строка, когда ответ уже печатается: точки, время и среднее время ответа. */
@Composable
fun BunnyTypingRow(message: ChatMessage, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val elapsedSec = rememberElapsedSeconds(message.timestampMs)
    val averageMs = waitAverageMs(remember { ReplyStats.get(context).averageMs() })
    val elapsedText = stringResource(R.string.chat_wait_typing) + " " +
        formatElapsed(elapsedSec.toLong())
    val averageText = if (averageMs != null) {
        stringResource(R.string.chat_wait_average, formatDurationShort(averageMs))
    } else {
        null
    }
    val metrics = waitMetricsLine(elapsedText, averageText, stringResource(R.string.chat_wait_separator))
    Row(
        modifier = modifier.padding(top = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TypingDots(dotSize = 5.dp)
        Spacer(Modifier.width(8.dp))
        Text(
            text = metrics,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Единый тикер времени карточки ожидания и хоста игры: дедлайны пересчитываются сами, без родителя. */
@Composable
fun rememberTickingNowMs(): Long {
    val timeSource = LocalBunnyTimeSource.current
    var nowMs by remember { mutableStateOf(timeSource.nowMs()) }
    LaunchedEffect(Unit) {
        while (true) {
            nowMs = timeSource.nowMs()
            delay(500)
        }
    }
    return nowMs
}

@Composable
private fun rememberElapsedSeconds(startMs: Long?): Int {
    val timeSource = LocalBunnyTimeSource.current
    val start = remember(startMs) { startMs ?: timeSource.nowMs() }
    var seconds by remember(start) {
        mutableStateOf(((timeSource.nowMs() - start) / 1000L).toInt().coerceAtLeast(0))
    }
    LaunchedEffect(start) {
        while (true) {
            seconds = ((timeSource.nowMs() - start) / 1000L).toInt().coerceAtLeast(0)
            delay(500)
        }
    }
    return seconds
}

/** Строка статуса, когда ответ идёт на компьютере, а не локальным потоком телефона. */
@Composable
fun RemoteWaitingRow(modifier: Modifier = Modifier) {
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        TypingDots(dotSize = 5.dp)
        Spacer(Modifier.width(8.dp))
        Text(
            text = stringResource(R.string.chat_wait_waiting),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
