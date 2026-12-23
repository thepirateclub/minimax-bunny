package ru.thepirate.bunny.ui

import android.animation.ValueAnimator
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import ru.thepirate.bunny.R
import ru.thepirate.bunny.data.ReplyStats
import kotlin.random.Random

private val CarrotRoundSaver = listSaver<CarrotRound, Int>(
    save = { listOf(it.score, it.timeLeft, it.target, if (it.playing) 1 else 0, it.best) },
    restore = { values ->
        CarrotRound(
            score = values[0],
            timeLeft = values[1],
            target = values[2],
            playing = values[3] == 1,
            best = values[4],
        )
    },
)

/** Простая мини-игра на время ожидания: поймать морковку в сетке 3x3. */
@Composable
fun CarrotCatchGame(onClose: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val stats = remember { ReplyStats.get(context) }
    var round by rememberSaveable(stateSaver = CarrotRoundSaver) {
        mutableStateOf(CarrotRules.start(stats.bestScore()))
    }
    val animationsEnabled = remember { ValueAnimator.areAnimatorsEnabled() }

    LaunchedEffect(round.playing) {
        if (!round.playing) {
            stats.recordBest(round.best)
            return@LaunchedEffect
        }
        while (round.playing) {
            delay(1000)
            round = CarrotRules.tick(round)
        }
    }
    LaunchedEffect(round.playing) {
        if (!round.playing) return@LaunchedEffect
        while (round.playing) {
            delay(CarrotRules.MOVE_INTERVAL_MS)
            if (round.playing) {
                round = round.copy(target = CarrotRules.nextTarget(round.target, Random.nextInt(8)))
            }
        }
    }
    val latestRound by rememberUpdatedState(round)
    DisposableEffect(Unit) {
        onDispose {
            val finished = CarrotRules.finish(latestRound)
            stats.recordBest(finished.best)
        }
    }
    val pulse = if (animationsEnabled) {
        val transition = rememberInfiniteTransition(label = "carrotPulse")
        val value by transition.animateFloat(
            initialValue = 0.92f,
            targetValue = 1.08f,
            animationSpec = infiniteRepeatable(tween(480), RepeatMode.Reverse),
            label = "carrotScale",
        )
        value
    } else {
        1f
    }
    val closeAndSave: () -> Unit = {
        val finished = CarrotRules.finish(round)
        round = finished
        stats.recordBest(finished.best)
        onClose()
    }

    Column(modifier = modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(R.string.chat_game_title),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
            if (round.playing) {
                Text(
                    text = stringResource(R.string.chat_game_score, round.score),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = stringResource(R.string.chat_game_time, round.timeLeft),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                )
                Spacer(Modifier.width(4.dp))
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .bouncyClickable(onClick = closeAndSave),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = ChatIcons.Close,
                        contentDescription = stringResource(R.string.chat_game_close),
                        modifier = Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        if (round.playing) {
            Spacer(Modifier.height(2.dp))
            Text(
                text = stringResource(R.string.chat_game_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(10.dp))
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                for (row in 0 until 3) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        for (col in 0 until 3) {
                            val index = row * 3 + col
                            val isTarget = index == round.target
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(50.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(
                                        if (isTarget) {
                                            MaterialTheme.colorScheme.primaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.surfaceVariant
                                        },
                                    )
                                    .bouncyClickable(scaleDown = 0.9f) {
                                        if (isTarget) {
                                            round = CarrotRules.catch(
                                                round,
                                                index,
                                                CarrotRules.nextTarget(index, Random.nextInt(8)),
                                            )
                                        }
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                if (isTarget) {
                                    Icon(
                                        imageVector = ChatIcons.Carrot,
                                        contentDescription = stringResource(R.string.chat_game_carrot),
                                        modifier = Modifier
                                            .size(30.dp)
                                            .graphicsLayer {
                                                scaleX = pulse
                                                scaleY = pulse
                                            },
                                        tint = Color.Unspecified,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        } else {
            Spacer(Modifier.height(6.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = stringResource(R.string.chat_game_finished, round.score),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = stringResource(R.string.chat_game_best, round.best),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BunnyButton(
                        text = stringResource(R.string.chat_game_again),
                        onClick = { round = CarrotRules.restart(round) },
                        icon = ChatIcons.Play,
                        compact = true,
                    )
                    BunnyButton(
                        text = stringResource(R.string.chat_game_close),
                        onClick = closeAndSave,
                        primary = false,
                        compact = true,
                    )
                }
            }
        }
    }
}
