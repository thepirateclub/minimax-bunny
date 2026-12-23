package ru.thepirate.bunny.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import ru.thepirate.bunny.R
import ru.thepirate.bunny.data.ConversationState
import ru.thepirate.bunny.data.needsAnswerRefresh

private const val ARRIVED_NOTICE_MS = 5000L
private const val CLOCK_TICK_MS = 500L

/**
 * Пасхалка над полем ввода. Предлагает мини-игру в двух случаях:
 * ответ идёт дольше 20 секунд (в том числе когда текст уже печатается),
 * или в переписке больше 45 секунд ничего не происходит.
 * Панель встроена в поток над полем ввода и не перекрывает ввод и чтение.
 */
@Composable
fun ChatGameEasterEgg(
    chatKey: String,
    state: ConversationState,
    enabled: Boolean,
    modifier: Modifier = Modifier,
) {
    var nowMs by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(chatKey) {
        while (true) {
            nowMs = System.currentTimeMillis()
            delay(CLOCK_TICK_MS)
        }
    }
    val streamingAssistant = state.messages.lastOrNull { it.role == "assistant" && it.streaming }
    val waiting = chatIsWaiting(state.sending, streamingAssistant != null)
    val lastMessage = state.messages.lastOrNull()
    var waitStartedAt by remember(chatKey) { mutableStateOf<Long?>(null) }
    LaunchedEffect(chatKey, waiting) {
        if (waiting) {
            waitStartedAt = waitStartedAt ?: System.currentTimeMillis()
        } else {
            waitStartedAt = null
        }
    }
    val waitStartMs = streamingAssistant?.timestampMs ?: waitStartedAt ?: nowMs
    val waitElapsed = elapsedSecondsSince(nowMs, waitStartMs)

    var idleStartMs by remember(chatKey) { mutableStateOf(System.currentTimeMillis()) }
    var gameOpen by rememberSaveable(chatKey) { mutableStateOf(false) }
    var gameInWait by rememberSaveable(chatKey) { mutableStateOf(false) }
    var waitDismissed by rememberSaveable(chatKey) { mutableStateOf(false) }
    var idleSuppressedUntil by rememberSaveable(chatKey) { mutableStateOf(0L) }
    var arrivedNotice by rememberSaveable(chatKey) { mutableStateOf(false) }

    val activitySignature = listOf(
        enabled,
        state.draft,
        state.sending,
        state.messages.size,
        lastMessage?.id.orEmpty(),
        lastMessage?.content?.length ?: 0,
        lastMessage?.streaming ?: false,
    )
    LaunchedEffect(chatKey, activitySignature) {
        idleStartMs = System.currentTimeMillis()
        if (gameOpen && !gameInWait) {
            gameOpen = false
        }
    }
    LaunchedEffect(chatKey, streamingAssistant?.id) {
        waitDismissed = false
    }
    LaunchedEffect(chatKey, waiting) {
        if (!waiting) waitDismissed = false
    }
    LaunchedEffect(waiting, gameOpen, gameInWait) {
        if (waitGameAutoClose(gameOpen, gameInWait, waiting)) {
            val wasGameOpen = gameOpen
            gameOpen = false
            gameInWait = false
            val candidate = state.messages.lastOrNull { it.role == "assistant" && !it.streaming }
            val preparing = state.refreshingAnswer || state.needsAnswerRefresh()
            if (arrivalNoticeVisible(wasGameOpen, candidate?.outcome, displayMessageText(candidate?.content.orEmpty()).isNotBlank(), candidate?.streaming ?: true, candidate != null && candidate.id == state.messages.lastOrNull()?.id, preparing)) {
                arrivedNotice = true
            }
        }
    }
    LaunchedEffect(arrivedNotice) {
        if (arrivedNotice) {
            delay(ARRIVED_NOTICE_MS)
            arrivedNotice = false
        }
    }
    val suppressed = cooldownActive(nowMs, idleSuppressedUntil)
    val waitOffer = hostWaitGameOfferVisible(
        enabled = enabled,
        waiting = waiting,
        streamingTextStarted = streamingAssistant?.content?.isNotBlank() == true,
        elapsedSeconds = waitElapsed,
        dismissed = waitDismissed,
        gameOpen = gameOpen,
    )
    val idleOffer = idleGameOfferVisible(
        enabled = enabled,
        idleSeconds = elapsedSecondsSince(nowMs, idleStartMs),
        hasMessages = state.messages.isNotEmpty(),
        waiting = waiting,
        hasDraft = state.draft.isNotBlank(),
        suppressed = suppressed,
        gameOpen = gameOpen,
    )
    val offerVisible = gameOpen || waitOffer || idleOffer || arrivedNotice
    AnimatedVisibility(
        visible = offerVisible,
        enter = fadeIn(tween(220)) + expandVertically(tween(260)),
        exit = fadeOut(tween(160)) + shrinkVertically(tween(220)),
        modifier = modifier,
    ) {
        Column {
            when {
                gameOpen -> {
                    BunnyCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        padding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                    ) {
                        CarrotCatchGame(
                            onClose = {
                                if (gameInWait) {
                                    waitDismissed = true
                                } else {
                                    idleSuppressedUntil = suppressGameUntil(System.currentTimeMillis())
                                }
                                gameOpen = false
                                gameInWait = false
                            },
                        )
                    }
                }

                arrivedNotice -> {
                    AnswerArrivedNotice(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }

                waitOffer -> {
                    GameOfferCard(
                        title = stringResource(R.string.chat_game_offer_title),
                        text = stringResource(R.string.chat_game_offer_text),
                        onPlay = {
                            gameOpen = true
                            gameInWait = true
                        },
                        onDismiss = { waitDismissed = true },
                    )
                }

                idleOffer -> {
                    GameOfferCard(
                        title = stringResource(R.string.chat_game_idle_title),
                        text = stringResource(R.string.chat_game_idle_text),
                        onPlay = {
                            gameOpen = true
                            gameInWait = false
                        },
                        onDismiss = { idleSuppressedUntil = suppressGameUntil(System.currentTimeMillis()) },
                    )
                }
            }
        }
    }
}

@Composable
private fun GameOfferCard(
    title: String,
    text: String,
    onPlay: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BunnyCard(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp),
        padding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = ChatIcons.Carrot,
                contentDescription = null,
                modifier = Modifier.size(28.dp),
                tint = Color.Unspecified,
            )
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = text,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BunnyButton(
                text = stringResource(R.string.chat_game_play),
                onClick = onPlay,
                icon = ChatIcons.Play,
                compact = true,
            )
            BunnyButton(
                text = stringResource(R.string.chat_game_dismiss),
                onClick = onDismiss,
                primary = false,
                compact = true,
            )
        }
    }
}
