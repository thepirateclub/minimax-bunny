package ru.thepirate.bunny.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ru.thepirate.bunny.R
import ru.thepirate.bunny.data.ChatUiController
import ru.thepirate.bunny.data.ConversationState
import ru.thepirate.bunny.data.MessageOutcome
import ru.thepirate.bunny.data.UiError

@Composable
internal fun HistoryError(
    chat: ChatUiController,
    key: String,
    sessionId: String,
    error: UiError,
    modifier: Modifier = Modifier,
) {
    ErrorState(
        message = errorText(error),
        modifier = modifier,
        retryLabel = stringResource(R.string.chat_retry),
        onRetry = { chat.loadHistory(key, sessionId) },
    )
}

@Composable
internal fun SendErrorBar(
    chat: ChatUiController,
    key: String,
    state: ConversationState,
    hidden: Boolean,
) {
    val error = state.sendError ?: return
    if (hidden) return
    val canRetry = state.failedUserText != null && !state.sending
    OutcomeCard(
        outcome = MessageOutcome.FAILED,
        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
        detail = errorText(error),
        onRepeat = if (canRetry) {
            { chat.retry(key) }
        } else {
            null
        },
    )
}

@Composable
internal fun OlderRow(chat: ChatUiController, key: String, sessionId: String, state: ConversationState) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(8.dp),
        contentAlignment = Alignment.Center,
    ) {
        when {
            state.loadingOlder -> {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TypingDots(dotSize = 5.dp)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.messages_loading_older),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            state.olderError != null -> {
                InlineError(
                    message = errorText(state.olderError),
                    actionLabel = stringResource(R.string.chat_retry),
                    onAction = { chat.loadOlder(key, sessionId) },
                )
            }

            state.hasMore -> {
                BunnyButton(
                    text = stringResource(R.string.messages_load_older),
                    onClick = { chat.loadOlder(key, sessionId) },
                    primary = false,
                    compact = true,
                )
            }
        }
    }
}

internal const val AUTO_SCROLL_THRESHOLD_PX = 80
