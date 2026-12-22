package ru.thepirate.bunny.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ru.thepirate.bunny.R
import ru.thepirate.bunny.data.ChatMessage
import ru.thepirate.bunny.data.ChatUiController
import ru.thepirate.bunny.data.ConversationState
import ru.thepirate.bunny.data.ModelPicker
import ru.thepirate.bunny.data.UiError

/** Переписка с Bunny: общий облачный чат, старый облачный чат или диалог на ПК. */
@Composable
fun ConversationScreen(
    chat: ChatUiController,
    modelPicker: ModelPicker?,
    loggedIn: Boolean,
    chatKey: String,
    sessionId: String?,
    onOpenChats: (() -> Unit)?,
    onNewChat: (() -> Unit)?,
    onSessionExpired: () -> Unit,
) {
    LaunchedEffect(loggedIn) {
        if (!loggedIn) onSessionExpired()
    }
    if (!loggedIn) {
        // Сессия сброшена: экран входа находится на вкладке Chat.
        Box(Modifier.fillMaxSize())
        return
    }
    LaunchedEffect(chatKey, sessionId) {
        modelPicker?.ensureModelsLoaded()
        if (sessionId != null) chat.ensureConversationLoaded(chatKey, sessionId)
    }
    val state = chat.conversations[chatKey] ?: ConversationState()
    val historyLoading = sessionId != null && !state.historyLoaded &&
        state.historyError == null && state.messages.isEmpty()
    val historyReady = sessionId == null || (state.historyLoaded && state.sessionId == sessionId)
    Column(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            val historyError = state.historyError
            when {
                historyLoading -> {
                    CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                }

                sessionId != null && historyError != null &&
                    !state.historyLoaded && state.messages.isEmpty() -> {
                    HistoryError(
                        chat = chat,
                        key = chatKey,
                        sessionId = sessionId,
                        error = historyError,
                        modifier = Modifier.align(Alignment.Center),
                    )
                }

                state.messages.isEmpty() && !state.sending -> {
                    val textRes = if (sessionId != null) R.string.messages_empty else R.string.chat_empty_title
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            text = stringResource(textRes),
                            style = MaterialTheme.typography.titleMedium,
                            textAlign = TextAlign.Center,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(24.dp),
                        )
                    }
                }

                else -> MessageList(chat, chatKey, sessionId, state)
            }
        }
        SendErrorBar(chat, chatKey, state)
        ChatInputBar(
            chat = chat,
            modelPicker = modelPicker,
            key = chatKey,
            sessionId = sessionId,
            state = state,
            enabled = historyReady,
            onOpenChats = onOpenChats,
            onNewChat = onNewChat,
        )
    }
}

@Composable
private fun MessageList(
    chat: ChatUiController,
    key: String,
    sessionId: String?,
    state: ConversationState,
) {
    val listState = rememberLazyListState()
    val messages = state.messages.distinctBy { it.id }
    val reversed = messages.asReversed()
    val showOlder = (state.hasMore || state.loadingOlder || state.olderError != null) && sessionId != null
    val lastMessage = messages.lastOrNull()
    LaunchedEffect(lastMessage?.id) {
        if (messages.isNotEmpty()) {
            listState.scrollToItem(0)
        }
    }
    LaunchedEffect(
        lastMessage?.content?.length,
        lastMessage?.streaming,
        lastMessage?.toolCalls?.size,
        lastMessage?.thinkingCount,
    ) {
        val atBottom = listState.firstVisibleItemIndex == 0 &&
            listState.firstVisibleItemScrollOffset <= AUTO_SCROLL_THRESHOLD_PX
        if (atBottom && messages.isNotEmpty()) {
            listState.scrollToItem(0)
        }
    }
    LazyColumn(
        state = listState,
        reverseLayout = true,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        itemsIndexed(reversed, key = { _, item -> item.id }) { revIndex, message ->
            val originalIndex = messages.lastIndex - revIndex
            val precedingUser = messages.getOrNull(originalIndex - 1)?.takeIf { it.role == "user" }
            MessageItem(
                message = message,
                canRegenerate = chat.supportsRegenerate &&
                    message.role == "assistant" &&
                    revIndex == 0 &&
                    precedingUser != null &&
                    !state.sending,
                onRegenerate = { chat.regenerate(key, message.id) },
            )
        }
        if (showOlder) {
            item(key = "older") {
                OlderRow(chat, key, sessionId.orEmpty(), state)
            }
        }
    }
}

@Composable
private fun MessageItem(
    message: ChatMessage,
    canRegenerate: Boolean,
    onRegenerate: () -> Unit,
) {
    if (message.role == "user") {
        UserBubble(message)
    } else {
        AssistantMessage(message, canRegenerate, onRegenerate)
    }
}

@Composable
private fun UserBubble(message: ChatMessage) {
    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
        Surface(
            color = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
            shape = RoundedCornerShape(
                topStart = 20.dp,
                topEnd = 20.dp,
                bottomStart = 20.dp,
                bottomEnd = 6.dp,
            ),
            modifier = Modifier.widthIn(max = 320.dp),
        ) {
            Box(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                SelectionContainer {
                    Text(text = message.content, style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
    }
}

@Composable
private fun AssistantMessage(
    message: ChatMessage,
    canRegenerate: Boolean,
    onRegenerate: () -> Unit,
) {
    val summaries = actionSummaries(message)
    Column(modifier = Modifier.fillMaxWidth()) {
        summaries.forEach { summary ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = summary.icon,
                    contentDescription = null,
                    modifier = Modifier.size(14.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = stringResource(summary.labelRes, summary.count),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (message.content.isNotBlank()) {
            SelectionContainer {
                Text(
                    text = message.content,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
        if (message.streaming) {
            Row(
                modifier = Modifier.padding(
                    top = if (message.content.isNotBlank() || summaries.isNotEmpty()) 8.dp else 0.dp,
                ),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                if (message.content.isBlank() && summaries.isEmpty()) {
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.chat_waiting),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        } else if (message.content.isNotBlank() || summaries.isNotEmpty()) {
            AssistantActions(message, canRegenerate, onRegenerate)
        }
    }
}

@Composable
private fun AssistantActions(
    message: ChatMessage,
    canRegenerate: Boolean,
    onRegenerate: () -> Unit,
) {
    val context = LocalContext.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ActionIconButton(
            icon = ChatIcons.Copy,
            description = stringResource(R.string.chat_action_copy),
        ) {
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            clipboard?.setPrimaryClip(ClipData.newPlainText("Bunny answer", message.content))
            Toast.makeText(context, R.string.chat_copied, Toast.LENGTH_SHORT).show()
        }
        if (canRegenerate) {
            ActionIconButton(
                icon = ChatIcons.Refresh,
                description = stringResource(R.string.chat_action_regenerate),
                onClick = onRegenerate,
            )
        }
        val duration = message.durationMs
        if (duration != null && duration >= 0) {
            Spacer(Modifier.width(4.dp))
            Text(
                text = formatAnswerTime(duration),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun formatAnswerTime(durationMs: Long): String {
    val seconds = (durationMs / 1000L).coerceAtLeast(1L).toInt()
    return if (seconds < 60) {
        stringResource(R.string.chat_answer_time_seconds, seconds)
    } else {
        stringResource(R.string.chat_answer_time_minutes, seconds / 60, seconds % 60)
    }
}

@Composable
private fun ActionIconButton(icon: ImageVector, description: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(34.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = description,
            modifier = Modifier.size(17.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun HistoryError(
    chat: ChatUiController,
    key: String,
    sessionId: String,
    error: UiError,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(text = errorText(error), textAlign = TextAlign.Center)
        Spacer(Modifier.height(12.dp))
        Button(onClick = { chat.loadHistory(key, sessionId) }) {
            Text(stringResource(R.string.chat_retry))
        }
    }
}

@Composable
private fun SendErrorBar(chat: ChatUiController, key: String, state: ConversationState) {
    val error = state.sendError
    if (error != null) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 4.dp),
        ) {
            Text(
                text = errorText(error),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
            if (state.failedUserText != null && !state.sending) {
                TextButton(
                    onClick = { chat.retry(key) },
                    contentPadding = PaddingValues(horizontal = 0.dp),
                ) {
                    Text(stringResource(R.string.chat_retry))
                }
            }
        }
    }
}

@Composable
private fun OlderRow(chat: ChatUiController, key: String, sessionId: String, state: ConversationState) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(8.dp),
        contentAlignment = Alignment.Center,
    ) {
        when {
            state.loadingOlder -> {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.messages_loading_older))
                }
            }

            state.olderError != null -> {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(errorText(state.olderError))
                    TextButton(onClick = { chat.loadOlder(key, sessionId) }) {
                        Text(stringResource(R.string.chat_retry))
                    }
                }
            }

            state.hasMore -> {
                TextButton(onClick = { chat.loadOlder(key, sessionId) }) {
                    Text(stringResource(R.string.messages_load_older))
                }
            }
        }
    }
}

private const val AUTO_SCROLL_THRESHOLD_PX = 80
