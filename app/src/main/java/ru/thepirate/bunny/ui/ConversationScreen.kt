package ru.thepirate.bunny.ui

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
import androidx.compose.foundation.background
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ru.thepirate.bunny.R
import ru.thepirate.bunny.data.ChatMessage
import ru.thepirate.bunny.data.ChatUiController
import ru.thepirate.bunny.data.ConversationState
import ru.thepirate.bunny.data.MessageOutcome
import ru.thepirate.bunny.data.ReplyStats
import ru.thepirate.bunny.data.needsAnswerRefresh
import ru.thepirate.bunny.data.UiError

/** Переписка с Bunny: общий облачный чат, старый облачный чат или диалог на ПК. */
@Composable
fun ConversationScreen(
    chat: ChatUiController,
    loggedIn: Boolean,
    chatKey: String,
    sessionId: String?,
    onNewChat: (() -> Unit)?,
    onSessionExpired: () -> Unit,
    banner: (@Composable () -> Unit)? = null,
) {
    LaunchedEffect(loggedIn) {
        if (!loggedIn) onSessionExpired()
    }
    if (!loggedIn) {
        // Сессия сброшена: экран входа находится на вкладке Chat.
        Box(Modifier.fillMaxSize())
        return
    }
    DisposableEffect(chat, chatKey) {
        chat.setConversationVisible(chatKey)
        onDispose { chat.clearConversationVisible(chatKey) }
    }
    LaunchedEffect(chatKey, sessionId) {
        if (sessionId != null) chat.ensureConversationLoaded(chatKey, sessionId)
    }
    val state = chat.conversations[chatKey] ?: ConversationState()
    val needsRefresh = state.needsAnswerRefresh()
    val preparing = state.refreshingAnswer || needsRefresh
    LaunchedEffect(chatKey, sessionId, needsRefresh) {
        if (needsRefresh) chat.refreshMissingAnswer(chatKey, sessionId ?: state.sessionId.orEmpty())
    }
    val context = LocalContext.current
    var writeMoreRequests by remember { mutableStateOf(0) }
    val askWriteMore: () -> Unit = { writeMoreRequests++ }
    LaunchedEffect(state.messages) {
        state.messages.forEach { message ->
            val duration = message.durationMs
            if (message.role == "assistant" && !message.streaming &&
                message.outcome == MessageOutcome.DONE && duration != null
            ) {
                ReplyStats.recordOnce(context, message.id, duration)
            }
        }
    }
    val historyLoading = sessionId != null && !state.historyLoaded &&
        state.historyError == null && state.messages.isEmpty()
    val historyReady = sessionId == null || (state.historyLoaded && state.sessionId == sessionId)
    Column(modifier = Modifier.fillMaxSize()) {
        banner?.invoke()
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            val historyError = state.historyError
            when {
                historyLoading -> {
                    LoadingState(
                        text = stringResource(R.string.chat_loading_history),
                        modifier = Modifier.align(Alignment.Center),
                    )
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
                    if (sessionId != null) {
                        EmptyState(
                            icon = ChatIcons.Chats,
                            title = stringResource(R.string.messages_empty_title),
                            message = stringResource(R.string.messages_empty_message),
                            modifier = Modifier.align(Alignment.Center),
                        )
                    } else {
                        EmptyState(
                            icon = ChatIcons.Carrot,
                            title = stringResource(R.string.chat_empty_title),
                            message = stringResource(R.string.chat_empty_message),
                            modifier = Modifier.align(Alignment.Center),
                            colorIcon = true,
                        )
                    }
                }

                else -> MessageList(chat, chatKey, sessionId, state, askWriteMore, preparing)
            }
        }
        val failureShown = state.failedAssistantMessageId != null &&
            state.messages.any { it.id == state.failedAssistantMessageId && !it.streaming }
        SendErrorBar(chat, chatKey, state, hidden = failureShown)
        ChatInputBar(
            chat = chat,
            key = chatKey,
            sessionId = sessionId,
            state = state,
            enabled = historyReady,
            onNewChat = onNewChat,
            focusRequest = writeMoreRequests,
        )
    }
}

@Composable
private fun MessageList(
    chat: ChatUiController,
    key: String,
    sessionId: String?,
    state: ConversationState,
    onWriteMore: () -> Unit,
    preparing: Boolean,
) {
    val listState = rememberLazyListState()
    val messages = state.messages.distinctBy { it.id }
    val reversed = messages.asReversed()
    val latestId = messages.lastOrNull()?.id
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
        lastMessage?.toolCalls?.joinToString { it.status.orEmpty() },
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
            val isLatest = message.id == latestId
            val hasText = message.role == "assistant" && displayMessageText(message.content).isNotBlank()
            val preparingLatest = preparing && isLatest && message.role == "assistant" &&
                !message.streaming && !hasText
            val displayOutcome = shownOutcome(
                role = message.role,
                streaming = message.streaming,
                outcome = message.outcome,
                hasText = hasText,
                isLatest = isLatest,
                preparing = preparingLatest,
            )
            val failureText = if (message.id == state.failedAssistantMessageId) {
                state.sendError?.let { errorText(it) }
            } else {
                null
            }
            val actions = answerActions(
                role = message.role,
                hasText = hasText,
                streaming = message.streaming,
                outcome = displayOutcome,
                isLatest = isLatest,
                sending = state.sending,
                hasPrecedingUser = precedingUser != null,
                supportsRegenerate = chat.supportsRegenerate,
                hasLink = firstResultLink(message.content) != null,
                preparing = preparingLatest,
            )
            MessageItem(
                message = message,
                showOutcome = displayOutcome != null,
                displayOutcome = displayOutcome,
                failureText = failureText,
                actions = actions,
                preparing = preparingLatest,
                onRegenerate = { chat.regenerate(key, message.id) },
                onRepeat = { chat.repeat(key, message.id) },
                onWriteMore = onWriteMore,
                modifier = Modifier.animateItem(),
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
    showOutcome: Boolean,
    displayOutcome: MessageOutcome?,
    failureText: String?,
    actions: AnswerActions,
    preparing: Boolean,
    onRegenerate: () -> Unit,
    onRepeat: () -> Unit,
    onWriteMore: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (message.role == "user") {
        UserBubble(message, modifier)
    } else {
        AssistantMessage(
            message = message,
            showOutcome = showOutcome,
            displayOutcome = displayOutcome,
            failureText = failureText,
            actions = actions,
            preparing = preparing,
            onRegenerate = onRegenerate,
            onRepeat = onRepeat,
            onWriteMore = onWriteMore,
            modifier = modifier,
        )
    }
}

@Composable
private fun UserBubble(message: ChatMessage, modifier: Modifier = Modifier) {
    val text = remember(message.content) { displayMessageText(message.content) }
    if (text.isBlank()) return
    Box(modifier = modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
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
                    Text(text = text, style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
    }
}

@Composable
private fun AssistantMessage(
    message: ChatMessage,
    showOutcome: Boolean,
    displayOutcome: MessageOutcome?,
    failureText: String?,
    actions: AnswerActions,
    preparing: Boolean,
    onRegenerate: () -> Unit,
    onRepeat: () -> Unit,
    onWriteMore: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val text = remember(message.content) { displayMessageText(message.content) }
    val steps = if (message.streaming && message.content.isBlank()) {
        emptyList()
    } else {
        activitySteps(message)
    }
    var gameOpen by rememberSaveable(message.id) { mutableStateOf(false) }
    var answerArrived by rememberSaveable(message.id) { mutableStateOf(false) }
    LaunchedEffect(message.streaming, displayOutcome) {
        if (!message.streaming) {
            val next = finishWaitingGame(gameOpen, displayOutcome)
            gameOpen = next.gameOpen
            if (next.answerArrived) answerArrived = true
        }
    }
    Column(modifier = modifier.fillMaxWidth()) {
        if (steps.isNotEmpty()) {
            ActivityLines(steps = steps, modifier = Modifier.padding(bottom = 4.dp))
        }
        if (text.isNotBlank()) {
            SelectionContainer {
                Text(
                    text = text,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
        if (message.streaming) {
            if (message.content.isBlank() || gameVisibleWhileWaiting(message.streaming, gameOpen)) {
                BunnyWaitCard(
                    message = message,
                    modifier = Modifier.padding(top = 4.dp),
                    gameOpen = gameOpen,
                    onGameOpenChange = { gameOpen = it },
                )
            } else {
                BunnyTypingRow(message = message)
            }
        } else if (preparing) {
            AnswerPreparingRow(modifier = Modifier.padding(top = 8.dp))
        } else if (showOutcome && displayOutcome != null) {
            if (answerArrived) {
                AnswerArrivedNotice(modifier = Modifier.padding(bottom = 8.dp))
            }
            val link = firstResultLink(message.content)
            val detail = failureText ?: if (displayOutcome == MessageOutcome.NO_ANSWER) {
                stringResource(R.string.result_no_answer_detail)
            } else {
                null
            }
            OutcomeCard(
                outcome = displayOutcome,
                modifier = Modifier.padding(top = 8.dp),
                timeText = if (displayOutcome == MessageOutcome.NO_ANSWER) {
                    null
                } else {
                    message.durationMs?.takeIf { it >= 0 }?.let { formatAnswerTime(it) }
                },
                detail = detail,
                onCopy = if (actions.canCopy) {
                    { copyAnswer(context, text) }
                } else {
                    null
                },
                onRegenerate = if (actions.canAgain) onRegenerate else null,
                onRepeat = if (actions.canRetry) onRepeat else null,
                onWriteMore = if (actions.canWriteMore) onWriteMore else null,
                onOpenResult = if (actions.canOpenResult && link != null) {
                    { openResultLink(context, link) }
                } else {
                    null
                },
            )
        } else if (text.isNotBlank() || steps.isNotEmpty()) {
            AssistantActions(
                content = text,
                canCopy = actions.canCopy,
                canAgain = actions.canAgain,
                durationMs = message.durationMs,
                onRegenerate = onRegenerate,
            )
        }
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
    ErrorState(
        message = errorText(error),
        modifier = modifier,
        retryLabel = stringResource(R.string.chat_retry),
        onRetry = { chat.loadHistory(key, sessionId) },
    )
}

@Composable
private fun SendErrorBar(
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

private const val AUTO_SCROLL_THRESHOLD_PX = 80
