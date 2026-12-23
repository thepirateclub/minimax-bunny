package ru.thepirate.bunny.ui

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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import ru.thepirate.bunny.R
import ru.thepirate.bunny.data.ReplyStats
import kotlin.random.Random

private const val ROUND_SECONDS = 15
private const val MOVE_INTERVAL_MS = 850L

/** Простая мини-игра на время ожидания: поймать морковку в сетке 3x3. */
@Composable
fun CarrotCatchGame(onClose: () -> Unit, modifier: Modifier = Modifier) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val stats = remember { ReplyStats.get(context) }
    var score by rememberSaveable { mutableStateOf(0) }
    var timeLeft by rememberSaveable { mutableStateOf(ROUND_SECONDS) }
    var target by rememberSaveable { mutableStateOf(4) }
    var playing by rememberSaveable { mutableStateOf(true) }
    var best by rememberSaveable { mutableStateOf(stats.bestScore()) }

    LaunchedEffect(playing) {
        if (!playing) return@LaunchedEffect
        while (timeLeft > 0) {
            delay(1000)
            timeLeft -= 1
        }
        if (playing) {
            playing = false
            if (score > best) {
                best = score
                stats.recordBest(score)
            }
        }
    }
    LaunchedEffect(playing) {
        if (!playing) return@LaunchedEffect
        while (playing) {
            delay(MOVE_INTERVAL_MS)
            target = nextTarget(target)
        }
    }
    val transition = rememberInfiniteTransition(label = "carrotPulse")
    val pulse by transition.animateFloat(
        initialValue = 0.92f,
        targetValue = 1.08f,
        animationSpec = infiniteRepeatable(tween(480), RepeatMode.Reverse),
        label = "carrotScale",
    )

    Column(modifier = modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(R.string.chat_game_title),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
            if (playing) {
                Text(
                    text = stringResource(R.string.chat_game_score, score),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = stringResource(R.string.chat_game_time, timeLeft),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                )
                Spacer(Modifier.width(4.dp))
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .bouncyClickable(onClick = onClose),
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
        if (playing) {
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
                            val isTarget = index == target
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
                                            score += 1
                                            target = nextTarget(index)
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
                    text = stringResource(R.string.chat_game_finished, score),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = stringResource(R.string.chat_game_best, best),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BunnyButton(
                        text = stringResource(R.string.chat_game_again),
                        onClick = {
                            score = 0
                            timeLeft = ROUND_SECONDS
                            target = 4
                            playing = true
                        },
                        icon = ChatIcons.Play,
                        compact = true,
                    )
                    BunnyButton(
                        text = stringResource(R.string.chat_game_close),
                        onClick = onClose,
                        primary = false,
                        compact = true,
                    )
                }
            }
        }
    }
}

private fun nextTarget(current: Int): Int = (current + 1 + Random.nextInt(8)) % 9
