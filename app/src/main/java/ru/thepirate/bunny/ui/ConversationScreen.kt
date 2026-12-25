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
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
    onOpenModels: (() -> Unit)? = null,
    onChatLinkClick: (String) -> Unit = {},
    festive: Boolean = true,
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
    val chatAnswers = remember(state.messages) { collectQuestionAnswers(state.messages) }
    val localAnswers = remember(chatKey) { mutableStateMapOf<String, String>() }
    val sendQuestionAnswer: (String) -> Boolean = { text ->
        val current = chat.conversations[chatKey] ?: ConversationState()
        val canSend = !current.sending &&
            (sessionId == null || (current.historyLoaded && current.sessionId == sessionId))
        if (!canSend) {
            false
        } else {
            val previousDraft = current.draft
            chat.updateDraft(chatKey, text)
            chat.sendMessage(chatKey, sessionId)
            val after = chat.conversations[chatKey]
            val started = after?.draft?.isBlank() == true && after.messages.size > current.messages.size
            if (!started || previousDraft.isNotBlank()) chat.updateDraft(chatKey, previousDraft)
            started
        }
    }
    val timeSource = LocalBunnyTimeSource.current
    val needsRefresh = state.needsAnswerRefresh()
    val preparing = state.refreshingAnswer || needsRefresh
    var turnState by remember(chatKey) { mutableStateOf(TurnState()) }
    val snapshots = state.messages.map { AnswerSnapshot(it.id, it.role, it.streaming, it.outcome, hasVisibleMessageContent(it.content)) }
    val historySeedReady = sessionId == null || state.historyLoaded
    val turnInput = TurnInput(
        snapshots = snapshots,
        sending = state.sending,
        historySeedReady = historySeedReady,
        latestId = state.messages.lastOrNull()?.id.orEmpty(),
        preparing = state.refreshingAnswer || state.needsAnswerRefresh(),
        nowMs = timeSource.nowMs(),
    )
    LaunchedEffect(chatKey, TurnOwner.effectKey(turnInput)) {
        turnState = TurnOwner.reduce(turnState, turnInput)
    }
    val turnUi = TurnOwner.ui(turnState, turnInput)
    LaunchedEffect(chatKey, sessionId, needsRefresh) {
        if (needsRefresh) chat.refreshMissingAnswer(chatKey, sessionId ?: state.sessionId.orEmpty())
    }
    val context = LocalContext.current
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
            if (festive) {
                FallingLightLayer(modifier = Modifier.matchParentSize())
            }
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
                            icon = UiIcon.Picture(R.drawable.game_carrot),
                            title = stringResource(R.string.chat_empty_title),
                            message = stringResource(R.string.chat_empty_message),
                            modifier = Modifier.align(Alignment.Center),
                        )
                    }
                }

                else -> MessageList(
                    chat, chatKey, sessionId, state, preparing,
                    turnUi = turnUi,
                    chatAnswers = chatAnswers,
                    localAnswers = localAnswers,
                    onSendQuestionAnswer = sendQuestionAnswer,
                    onChatLinkClick = onChatLinkClick,
                    onGameOpenChange = { open ->
                        turnState = if (open) TurnOwner.openGame(turnState, inWait = true) else TurnOwner.closeGame(turnState)
                    },
                )
            }
        }
        if (state.remoteRunning && !state.sending && !preparing && sessionId != null) {
            RemoteWaitingRow(modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
        }
        val failureShown = state.failedAssistantMessageId != null &&
            state.messages.any { it.id == state.failedAssistantMessageId && !it.streaming }
        SendErrorBar(chat, chatKey, state, hidden = failureShown)
        ModelBlockedBar(key = chatKey, state = state, onOpenModels = onOpenModels, chat = chat)
        ChatInputBar(
            chat = chat,
            key = chatKey,
            sessionId = sessionId,
            state = state,
            enabled = historyReady,
            onNewChat = onNewChat,
            turnUi = turnUi,
            onGameOpenChange = { open, inWait ->
                turnState = if (open) TurnOwner.openGame(turnState, inWait) else TurnOwner.closeGame(turnState)
            },
            festive = festive,
        )
    }
}

@Composable
private fun MessageList(
    chat: ChatUiController,
    key: String,
    sessionId: String?,
    state: ConversationState,
    preparing: Boolean,
    turnUi: TurnUi = TurnUi(),
    chatAnswers: Map<String, String> = emptyMap(),
    localAnswers: MutableMap<String, String> = mutableMapOf(),
    onSendQuestionAnswer: (String) -> Boolean = { false },
    onChatLinkClick: (String) -> Unit = {},
    onGameOpenChange: (Boolean) -> Unit = {},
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
            val isLatest = message.id == latestId
            val hasQuestions = message.role == "assistant" &&
                remember(message.toolCalls) { message.toolCalls.any { parseAskUserPrompt(it) != null } }
            val hasText = message.role == "assistant" && (hasVisibleMessageContent(message.content) || hasQuestions)
            val preparingLatest = preparing && isLatest && message.role == "assistant" &&
                !message.streaming && !hasText
            val presentation = answerPresentation(
                role = message.role,
                streaming = message.streaming,
                outcome = message.outcome,
                hasText = hasText,
                isLatest = isLatest,
                durationMs = message.durationMs,
                preparing = preparingLatest,
            )
            val displayOutcome = presentation.shownOutcome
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
                preparing = preparingLatest,
            )
            MessageItem(
                message = message,
                showOutcome = displayOutcome != null,
                displayOutcome = displayOutcome,
                failureText = failureText,
                actions = actions,
                turnUi = turnUi,
                onChatLinkClick = onChatLinkClick,
                onGameOpenChange = onGameOpenChange,
                chatAnswers = chatAnswers,
                localAnswers = localAnswers,
                onSendQuestionAnswer = onSendQuestionAnswer,
                answersEnabled = !state.sending,
                isLatest = isLatest,
                preparing = preparingLatest,
                presentation = presentation,
                onRepeat = { chat.repeat(key, message.id) },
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
    presentation: AnswerPresentation,
    turnUi: TurnUi,
    onChatLinkClick: (String) -> Unit,
    onGameOpenChange: (Boolean) -> Unit,
    chatAnswers: Map<String, String>,
    localAnswers: MutableMap<String, String>,
    onSendQuestionAnswer: (String) -> Boolean,
    answersEnabled: Boolean,
    isLatest: Boolean,
    preparing: Boolean,
    onRepeat: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (message.role == "user") {
        UserBubble(message, modifier, onChatLinkClick)
    } else {
        AssistantMessage(
            message = message,
            showOutcome = showOutcome,
            displayOutcome = displayOutcome,
            failureText = failureText,
            actions = actions,
            presentation = presentation,
            turnUi = turnUi,
            onChatLinkClick = onChatLinkClick,
            onGameOpenChange = onGameOpenChange,
            chatAnswers = chatAnswers,
            localAnswers = localAnswers,
            onSendQuestionAnswer = onSendQuestionAnswer,
            answersEnabled = answersEnabled,
            isLatest = isLatest,
            preparing = preparing,
            onRepeat = onRepeat,
            modifier = modifier,
        )
    }
}

@Composable
private fun UserBubble(
    message: ChatMessage,
    modifier: Modifier = Modifier,
    onChatLinkClick: (String) -> Unit = {},
) {
    val segments = remember(message.content) { messageSegments(message.content) }
    if (segments.isEmpty()) return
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
                MessageSegmentsView(
                    segments = segments,
                    textColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    onChatLinkClick = onChatLinkClick,
                )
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
    presentation: AnswerPresentation,
    turnUi: TurnUi,
    onChatLinkClick: (String) -> Unit,
    onGameOpenChange: (Boolean) -> Unit,
    chatAnswers: Map<String, String>,
    localAnswers: MutableMap<String, String>,
    onSendQuestionAnswer: (String) -> Boolean,
    answersEnabled: Boolean,
    isLatest: Boolean,
    preparing: Boolean,
    onRepeat: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val segments = remember(message.content) { messageSegments(message.content) }
    val text = remember(message.content) { displayMessageText(message.content) }
    val questions = remember(message.toolCalls) {
        message.toolCalls.mapNotNull { call -> parseAskUserPrompt(call)?.let { call to it } }
    }
    val steps = if (message.streaming && message.content.isBlank()) {
        emptyList()
    } else {
        activitySteps(message)
    }
    // Игру закрывает только владелец экрана; дочерний эффект игру не трогает.
    Column(modifier = modifier.fillMaxWidth()) {
        if (steps.isNotEmpty()) {
            StepsBlock(steps = steps, live = message.streaming, modifier = Modifier.padding(bottom = 4.dp))
        }
        if (segments.isNotEmpty()) {
            MessageSegmentsView(
                segments = segments,
                textColor = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.fillMaxWidth(),
                onChatLinkClick = onChatLinkClick,
            )
        }
        questions.forEach { (call, prompt) ->
            val preAnswers = remember(call.result) {
                answersFromToolResult(call)?.map { if (it.skipped) null else it.answer }.orEmpty()
            }
            QuestionCard(
                prompt = prompt,
                messageId = message.id,
                toolCallId = call.id,
                preAnswers = preAnswers,
                chatAnswers = chatAnswers,
                localAnswers = localAnswers,
                enabled = answersEnabled,
                onAnswer = onSendQuestionAnswer,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
        if (message.streaming) {
            if (message.content.isBlank() || gameVisibleWhileWaiting(message.streaming, turnUi.gameOpen)) {
                BunnyWaitCard(
                    message = message,
                    modifier = Modifier.padding(top = 4.dp),
                    turnUi = turnUi,
                    onGameOpenChange = onGameOpenChange,
                )
            } else {
                BunnyTypingRow(message = message)
            }
        } else if (preparing) {
            AnswerPreparingRow(modifier = Modifier.padding(top = 8.dp))
        } else if (showOutcome && displayOutcome != null) {
            val detail = failureText ?: if (displayOutcome == MessageOutcome.NO_ANSWER) {
                stringResource(R.string.result_no_answer_detail)
            } else {
                null
            }
            OutcomeCard(
                outcome = displayOutcome,
                modifier = Modifier.padding(top = 8.dp),
                timeText = presentation.cardTimeMs?.let { formatAnswerTime(it) },
                detail = detail,
                onCopy = if (actions.canCopy && text.isNotBlank()) {
                    { copyAnswer(context, text) }
                } else {
                    null
                },
                onRepeat = if (actions.canRetry) onRepeat else null,
            )
        } else if (segments.isNotEmpty() || steps.isNotEmpty()) {
            AssistantActions(
                content = text,
                canCopy = actions.canCopy && text.isNotBlank(),
                durationMs = message.durationMs,
            )
        }
    }
}

