package ru.thepirate.bunny.ui

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.thepirate.bunny.R
import ru.thepirate.bunny.data.AuthUiState
import ru.thepirate.bunny.data.BunnyController
import ru.thepirate.bunny.data.ChatController
import ru.thepirate.bunny.data.CloudSession
import ru.thepirate.bunny.data.SessionsUiState

@Composable
fun ChatScreen(controller: BunnyController, onOpenChats: () -> Unit) {
    when (controller.authState) {
        AuthUiState.LoggedIn -> ConversationScreen(
            chat = controller.chat,
            modelPicker = controller.chat,
            loggedIn = true,
            chatKey = ChatController.NEW_CHAT_KEY,
            sessionId = null,
            onOpenChats = onOpenChats,
            onNewChat = { controller.chat.newChat(ChatController.NEW_CHAT_KEY) },
            onSessionExpired = {},
        )
        else -> LoginPane(controller)
    }
}

@Composable
fun ChatsListScreen(
    controller: BunnyController,
    onOpenSession: (CloudSession) -> Unit,
    onSessionExpired: () -> Unit,
) {
    val loggedIn = controller.authState is AuthUiState.LoggedIn
    LaunchedEffect(loggedIn) {
        if (!loggedIn) onSessionExpired()
    }
    if (!loggedIn) {
        Box(Modifier.fillMaxSize())
        return
    }
    LaunchedEffect(Unit) { controller.loadSessions() }
    SessionsPane(controller, onOpenSession)
}

@Composable
private fun LoginPane(controller: BunnyController) {
    val state = controller.authState
    val context = LocalContext.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        when (state) {
            AuthUiState.LoggedOut -> {
                Text(
                    text = stringResource(R.string.sign_in_title),
                    style = MaterialTheme.typography.headlineSmall,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(16.dp))
                Text(
                    text = stringResource(R.string.sign_in_description),
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(24.dp))
                Button(onClick = { controller.startLogin() }) {
                    Text(stringResource(R.string.sign_in_button))
                }
            }

            AuthUiState.Starting -> {
                CircularProgressIndicator()
                Spacer(Modifier.height(16.dp))
                Text(stringResource(R.string.sign_in_requesting))
            }

            is AuthUiState.Waiting -> {
                val device = state.device
                val link = device.verificationUriComplete?.takeIf { it.isNotBlank() } ?: device.verificationUri
                Text(
                    text = stringResource(R.string.sign_in_page_prompt),
                    style = MaterialTheme.typography.titleMedium,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(12.dp))
                SelectionContainer {
                    Text(
                        text = device.userCode,
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 4.sp,
                    )
                }
                Spacer(Modifier.height(8.dp))
                SelectionContainer {
                    Text(
                        text = device.verificationUri,
                        style = MaterialTheme.typography.bodySmall,
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.height(16.dp))
                Button(onClick = {
                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(link))
                    try {
                        context.startActivity(intent)
                    } catch (e: ActivityNotFoundException) {
                        // Браузер не найден: ссылку можно скопировать кнопкой ниже.
                    }
                }) {
                    Text(stringResource(R.string.sign_in_open_browser))
                }
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = {
                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    clipboard?.setPrimaryClip(ClipData.newPlainText("sign-in link", link))
                    Toast.makeText(context, R.string.sign_in_link_copied, Toast.LENGTH_SHORT).show()
                }) {
                    Text(stringResource(R.string.sign_in_copy_link))
                }
                Spacer(Modifier.height(20.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.sign_in_waiting), style = MaterialTheme.typography.bodyMedium)
                }
                Spacer(Modifier.height(8.dp))
                TextButton(onClick = { controller.cancelLogin() }) {
                    Text(stringResource(R.string.sign_in_cancel))
                }
            }

            is AuthUiState.Failed -> {
                Text(
                    text = errorText(state.error),
                    style = MaterialTheme.typography.bodyLarge,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(16.dp))
                Button(onClick = { controller.startLogin() }) {
                    Text(stringResource(R.string.sign_in_retry))
                }
                Spacer(Modifier.height(4.dp))
                TextButton(onClick = { controller.cancelLogin() }) {
                    Text(stringResource(R.string.sign_in_cancel))
                }
            }

            AuthUiState.LoggedIn -> Unit
        }
    }
}

@Composable
private fun SessionsPane(controller: BunnyController, onOpenSession: (CloudSession) -> Unit) {
    val state = controller.sessionsState
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.End,
        ) {
            TextButton(onClick = { controller.loadSessions() }) {
                Text(stringResource(R.string.chat_refresh))
            }
            TextButton(onClick = { controller.logout() }) {
                Text(stringResource(R.string.chat_sign_out))
            }
        }
        when (state) {
            SessionsUiState.Idle, SessionsUiState.Loading -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }

            is SessionsUiState.Failed -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(errorText(state.error), textAlign = TextAlign.Center)
                        Spacer(Modifier.height(12.dp))
                        Button(onClick = { controller.loadSessions() }) {
                            Text(stringResource(R.string.chat_retry))
                        }
                    }
                }
            }

            is SessionsUiState.Ready -> {
                val sessions = state.sessions.distinctBy { it.sessionId }
                if (sessions.isEmpty()) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(stringResource(R.string.chat_empty))
                            Spacer(Modifier.height(12.dp))
                            Button(onClick = { controller.loadSessions() }) {
                                Text(stringResource(R.string.chat_refresh))
                            }
                        }
                    }
                } else {
                    LazyColumn(modifier = Modifier.fillMaxSize()) {
                        itemsIndexed(sessions, key = { _, item -> item.sessionId }) { index, session ->
                            SessionRow(session = session, onClick = { onOpenSession(session) })
                            if (index < sessions.lastIndex) {
                                HorizontalDivider()
                            }
                        }
                        if (state.hasMore || state.loadingMore || state.moreError != null) {
                            item(key = "load-more") {
                                LoadMoreRow(controller, state)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SessionRow(session: CloudSession, onClick: () -> Unit) {
    val title = session.title.takeIf { it.isNotBlank() } ?: stringResource(R.string.chat_untitled)
    val time = session.updatedAtMs ?: session.createdAtMs
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = time?.let { { Text(formatTimestamp(it)) } },
        modifier = Modifier.clickable(onClick = onClick),
    )
}

@Composable
private fun LoadMoreRow(controller: BunnyController, state: SessionsUiState.Ready) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        when {
            state.loadingMore -> {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.chat_loading_more))
                }
            }

            state.moreError != null -> {
                Text(errorText(state.moreError))
                Spacer(Modifier.height(4.dp))
                TextButton(onClick = { controller.loadMoreSessions() }) {
                    Text(stringResource(R.string.chat_retry))
                }
            }

            state.hasMore -> {
                Button(onClick = { controller.loadMoreSessions() }) {
                    Text(stringResource(R.string.chat_load_more))
                }
            }
        }
    }
}
