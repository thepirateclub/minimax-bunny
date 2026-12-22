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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import ru.thepirate.bunny.R
import ru.thepirate.bunny.data.AuthUiState
import ru.thepirate.bunny.data.BunnyController
import ru.thepirate.bunny.data.ChatController
import ru.thepirate.bunny.data.ChatMessage
import ru.thepirate.bunny.data.ConversationState
import ru.thepirate.bunny.data.ModelsUiState
import ru.thepirate.bunny.data.UiError

/** Общий чат с Bunny или переписка в старом облачном чате. */
@Composable
fun ConversationScreen(
    controller: BunnyController,
    chatKey: String,
    sessionId: String?,
    onOpenChats: (() -> Unit)?,
    onSessionExpired: () -> Unit,
) {
    val loggedIn = controller.authState is AuthUiState.LoggedIn
    LaunchedEffect(loggedIn) {
        if (!loggedIn) onSessionExpired()
    }
    if (!loggedIn) {
        // Сессия сброшена: экран входа находится на вкладке Chat.
        Box(Modifier.fillMaxSize())
        return
    }
    val chat = controller.chat
    LaunchedEffect(chatKey, sessionId) {
        chat.ensureModelsLoaded()
        if (sessionId != null) chat.ensureConversationLoaded(chatKey, sessionId)
    }
    val state = chat.conversations[chatKey] ?: ConversationState()
    val historyLoading = sessionId != null && !state.historyLoaded &&
        state.historyError == null && state.messages.isEmpty()
    val historyReady = sessionId == null || (state.historyLoaded && state.sessionId == sessionId)
    Column(modifier = Modifier.fillMaxSize()) {
        ConversationHeader(chat, onOpenChats, state.sending)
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
        InputBar(chat, chatKey, sessionId, state, enabled = historyReady)
    }
}

@Composable
private fun ConversationHeader(chat: ChatController, onOpenChats: (() -> Unit)?, sending: Boolean) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ModelSelector(chat, sending)
        Spacer(Modifier.weight(1f))
        if (onOpenChats != null) {
            TextButton(onClick = onOpenChats) {
                Text(stringResource(R.string.chat_chats_button))
            }
        }
    }
}

@Composable
private fun ModelSelector(chat: ChatController, sending: Boolean) {
    val state = chat.modelsState
    val selected = chat.selectedModel
    var expanded by remember { mutableStateOf(false) }
    LaunchedEffect(sending) {
        if (sending) expanded = false
    }
    val label = when {
        state is ModelsUiState.Loading -> stringResource(R.string.chat_model_loading)
        selected != null -> selected.displayName
        else -> stringResource(R.string.chat_model_default)
    }
    Box {
        TextButton(
            onClick = { expanded = true },
            enabled = state !is ModelsUiState.Loading && !sending,
        ) {
            Text(label)
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            when (state) {
                ModelsUiState.Idle -> {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.chat_model_loading)) },
                        onClick = { chat.loadModels() },
                    )
                }

                ModelsUiState.Loading -> {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.chat_model_loading)) },
                        onClick = {},
                    )
                }

                is ModelsUiState.Failed -> {
                    DropdownMenuItem(
                        text = { Text(errorText(state.error)) },
                        onClick = { chat.loadModels() },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.chat_retry)) },
                        onClick = { chat.loadModels() },
                    )
                }

                is ModelsUiState.Ready -> {
                    if (state.models.isEmpty()) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.chat_model_default)) },
                            onClick = { expanded = false },
                        )
                    }
                    state.models.forEach { model ->
                        val isSelected = selected != null &&
                            selected.providerId == model.providerId &&
                            selected.modelId == model.modelId
                        DropdownMenuItem(
                            text = { Text(model.displayName) },
                            onClick = {
                                chat.selectModel(model)
                                expanded = false
                            },
                            enabled = !sending,
                            trailingIcon = if (isSelected) {
                                { Text(stringResource(R.string.chat_model_selected)) }
                            } else {
                                null
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MessageList(
    chat: ChatController,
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
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(reversed, key = { it.id }) { message ->
            MessageBubble(message)
        }
        if (showOlder) {
            item(key = "older") {
                OlderRow(chat, key, sessionId.orEmpty(), state)
            }
        }
    }
}

@Composable
private fun MessageBubble(message: ChatMessage) {
    val isUser = message.role == "user"
    val container = if (isUser) {
        MaterialTheme.colorScheme.secondaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceVariant
    }
    val summaries = actionSummaries(message)
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start,
    ) {
        Surface(
            color = container,
            shape = MaterialTheme.shapes.medium,
            modifier = Modifier.fillMaxWidth(0.92f),
        ) {
            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                if (!isUser) {
                    summaries.forEach { summary ->
                        Text(
                            text = stringResource(summary.labelRes, summary.count),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(bottom = 2.dp),
                        )
                    }
                    if (summaries.isNotEmpty() && (message.content.isNotBlank() || message.streaming)) {
                        Spacer(Modifier.height(4.dp))
                    }
                }
                if (message.content.isNotBlank()) {
                    SelectionContainer {
                        Text(text = message.content, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                if (!isUser && message.streaming) {
                    Row(
                        modifier = Modifier.padding(
                            top = if (message.content.isNotBlank() || summaries.isNotEmpty()) 6.dp else 0.dp,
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
                }
            }
        }
    }
}

@Composable
private fun HistoryError(
    chat: ChatController,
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
private fun SendErrorBar(chat: ChatController, key: String, state: ConversationState) {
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
private fun InputBar(
    chat: ChatController,
    key: String,
    sessionId: String?,
    state: ConversationState,
    enabled: Boolean,
) {
    val canSend = enabled && state.draft.isNotBlank() && !state.sending
    val send: () -> Unit = {
        if (canSend) chat.sendMessage(key, sessionId)
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        OutlinedTextField(
            value = state.draft,
            onValueChange = { chat.updateDraft(key, it) },
            modifier = Modifier.weight(1f),
            placeholder = { Text(stringResource(R.string.chat_input_placeholder)) },
            maxLines = 4,
            enabled = enabled && !state.sending,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
            keyboardActions = KeyboardActions(onSend = { send() }),
        )
        Spacer(Modifier.width(8.dp))
        if (state.sending) {
            Button(
                onClick = { chat.stop(key) },
                modifier = Modifier.padding(bottom = 4.dp),
            ) {
                Text(stringResource(R.string.chat_stop))
            }
        } else {
            Button(
                onClick = send,
                enabled = canSend,
                modifier = Modifier.padding(bottom = 4.dp),
            ) {
                Text(stringResource(R.string.chat_send))
            }
        }
    }
}

@Composable
private fun OlderRow(chat: ChatController, key: String, sessionId: String, state: ConversationState) {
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
