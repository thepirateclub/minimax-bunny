package ru.thepirate.bunny.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ru.thepirate.bunny.R
import ru.thepirate.bunny.data.AuthUiState
import ru.thepirate.bunny.data.BunnyController
import ru.thepirate.bunny.data.RcChatController
import ru.thepirate.bunny.data.RcPcSession
import ru.thepirate.bunny.data.RcSessionsUiState

/** Раздел Chats: диалоги Bunny на привязанном ПК. */
@Composable
fun PcChatsScreen(
    controller: BunnyController,
    onOpenSession: (String) -> Unit,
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
    val rcChat = controller.rcChat
    LaunchedEffect(Unit) { rcChat.loadSessions() }
    val sessionsState = rcChat.sessionsState
    val sessions = (sessionsState as? RcSessionsUiState.Ready)
        ?.sessions
        ?.distinctBy { it.sessionId }
        .orEmpty()
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
    ) {
        item(key = "sessions-header") {
            SessionsHeader(
                rcChat = rcChat,
                state = sessionsState,
                count = if (sessionsState is RcSessionsUiState.Ready) sessions.size else null,
            )
        }
        when (sessionsState) {
            RcSessionsUiState.Idle, RcSessionsUiState.Loading -> {
                item(key = "sessions-loading") { LoadingRow() }
            }

            is RcSessionsUiState.Failed -> {
                item(key = "sessions-failed") {
                    Column(Modifier.padding(vertical = 8.dp)) {
                        Text(
                            text = errorText(sessionsState.error),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                        TextButton(onClick = { rcChat.loadSessions() }) {
                            Text(stringResource(R.string.chat_retry))
                        }
                    }
                }
            }

            is RcSessionsUiState.Ready -> {
                if (sessions.isEmpty()) {
                    item(key = "sessions-empty") {
                        Text(
                            text = stringResource(R.string.rc_sessions_empty),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 8.dp),
                        )
                    }
                }
                items(sessions, key = { it.sessionId }) { session ->
                    SessionRow(
                        session = session,
                        onClick = { onOpenSession(session.sessionId) },
                    )
                    HorizontalDivider()
                }
                when {
                    sessionsState.loadingMore -> {
                        item(key = "sessions-more-loading") { LoadingMoreRow() }
                    }

                    sessionsState.moreError != null -> {
                        item(key = "sessions-more-error") {
                            Column(Modifier.padding(vertical = 8.dp)) {
                                Text(
                                    text = errorText(sessionsState.moreError),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error,
                                )
                                TextButton(onClick = { rcChat.loadMoreSessions() }) {
                                    Text(stringResource(R.string.chat_retry))
                                }
                            }
                        }
                    }

                    sessionsState.hasMore -> {
                        item(key = "sessions-more") {
                            TextButton(onClick = { rcChat.loadMoreSessions() }) {
                                Text(stringResource(R.string.chat_load_more))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SessionsHeader(rcChat: RcChatController, state: RcSessionsUiState, count: Int?) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = if (count != null) {
                stringResource(R.string.rc_sessions_title_count, count)
            } else {
                stringResource(R.string.rc_sessions_title)
            },
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.weight(1f),
        )
        TextButton(
            onClick = { rcChat.loadSessions() },
            enabled = state !is RcSessionsUiState.Loading,
        ) {
            if (state is RcSessionsUiState.Loading) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.rc_checking))
                }
            } else {
                Text(stringResource(R.string.rc_refresh))
            }
        }
    }
}

@Composable
private fun SessionRow(
    session: RcPcSession,
    onClick: () -> Unit,
) {
    val details = buildList {
        if (session.isMain) add(stringResource(R.string.rc_sessions_main_badge))
        if (session.running) add(stringResource(R.string.rc_sessions_running))
        session.updatedAtMs?.let { add(formatTimestamp(it)) }
    }.joinToString(" · ")
    ListItem(
        headlineContent = {
            Text(session.title.ifBlank { stringResource(R.string.chat_untitled) })
        },
        supportingContent = if (details.isNotBlank()) {
            { Text(details) }
        } else {
            null
        },
        modifier = Modifier.clickable(onClick = onClick),
    )
}

@Composable
private fun LoadingRow() {
    Row(
        modifier = Modifier.padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
        Spacer(Modifier.width(8.dp))
        Text(stringResource(R.string.rc_checking), style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun LoadingMoreRow() {
    Row(
        modifier = Modifier.padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
        Spacer(Modifier.width(8.dp))
        Text(stringResource(R.string.chat_loading_more), style = MaterialTheme.typography.bodySmall)
    }
}
