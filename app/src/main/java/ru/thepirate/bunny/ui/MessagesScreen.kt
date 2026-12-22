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
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import ru.thepirate.bunny.R
import ru.thepirate.bunny.data.AuthUiState
import ru.thepirate.bunny.data.BunnyController
import ru.thepirate.bunny.data.CloudMessage
import ru.thepirate.bunny.data.MessagesUiState

@Composable
fun MessagesScreen(controller: BunnyController, sessionId: String, onSessionExpired: () -> Unit) {
    val loggedIn = controller.authState is AuthUiState.LoggedIn
    LaunchedEffect(loggedIn) {
        if (!loggedIn) onSessionExpired()
    }
    if (!loggedIn) {
        // Сессия сброшена: уходим на Chat, где показывается экран входа.
        Box(Modifier.fillMaxSize())
        return
    }
    LaunchedEffect(sessionId) { controller.ensureMessages(sessionId) }
    val state = controller.messagesState[sessionId]
    when (state) {
        null, MessagesUiState.Loading -> {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        }

        is MessagesUiState.Failed -> {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(errorText(state.error), textAlign = TextAlign.Center)
                    Spacer(Modifier.height(12.dp))
                    Button(onClick = { controller.reloadMessages(sessionId) }) {
                        Text(stringResource(R.string.chat_retry))
                    }
                }
            }
        }

        is MessagesUiState.Ready -> {
            if (state.messages.isEmpty() && !state.hasMore) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(stringResource(R.string.messages_empty))
                }
            } else {
                MessageList(controller, sessionId, state)
            }
        }
    }
}

@Composable
private fun MessageList(controller: BunnyController, sessionId: String, state: MessagesUiState.Ready) {
    val reversed = state.messages.asReversed().distinctBy { it.msgId }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        reverseLayout = true,
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(reversed, key = { it.msgId }) { message ->
            MessageCard(message)
        }
        if (state.hasMore || state.loadingOlder || state.olderError != null) {
            item(key = "older") {
                OlderRow(controller, sessionId, state)
            }
        }
    }
}

@Composable
private fun MessageCard(message: CloudMessage) {
    val isUser = message.role.equals("user", ignoreCase = true)
    val container = if (isUser) {
        MaterialTheme.colorScheme.secondaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceVariant
    }
    Surface(
        color = container,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = roleLabel(message.role),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                message.timestampMs?.let { time ->
                    Text(
                        text = formatTimestamp(time),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (message.content.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(text = message.content, style = MaterialTheme.typography.bodyMedium)
            }
            message.toolCalls.forEach { call ->
                Spacer(Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.messages_tool, call.toolName),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun roleLabel(role: String): String = when (role.lowercase()) {
    "user" -> stringResource(R.string.messages_role_user)
    "assistant" -> stringResource(R.string.messages_role_assistant)
    "system" -> stringResource(R.string.messages_role_system)
    else -> if (role.isBlank()) stringResource(R.string.messages_role_unknown) else role
}

@Composable
private fun OlderRow(controller: BunnyController, sessionId: String, state: MessagesUiState.Ready) {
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
                    TextButton(onClick = { controller.loadOlderMessages(sessionId) }) {
                        Text(stringResource(R.string.chat_retry))
                    }
                }
            }

            state.hasMore -> {
                TextButton(onClick = { controller.loadOlderMessages(sessionId) }) {
                    Text(stringResource(R.string.messages_load_older))
                }
            }
        }
    }
}
