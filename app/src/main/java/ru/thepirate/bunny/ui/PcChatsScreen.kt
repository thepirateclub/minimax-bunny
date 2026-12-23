package ru.thepirate.bunny.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ru.thepirate.bunny.R
import ru.thepirate.bunny.data.AuthUiState
import ru.thepirate.bunny.data.BunnyController
import ru.thepirate.bunny.data.PcStatus
import ru.thepirate.bunny.data.RcChatController
import ru.thepirate.bunny.data.RcPcSession
import ru.thepirate.bunny.data.RcSessionsUiState

/** Раздел Chats: диалоги Bunny на привязанном ПК. */
@Composable
fun PcChatsScreen(
    controller: BunnyController,
    onOpenSession: (String) -> Unit,
    onOpenRemoteControl: () -> Unit,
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
    val rc = controller.rc
    LaunchedEffect(Unit) {
        rc.ensureBindingsLoaded()
        rcChat.loadSessions()
    }
    val status = controller.pcStatus
    val onStatusAction: (PcStatusAction) -> Unit = { action ->
        when (action) {
            PcStatusAction.OpenRemoteControl -> onOpenRemoteControl()
            PcStatusAction.Retry -> controller.retryPcStatus()
            PcStatusAction.None -> Unit
        }
    }
    val sessionsState = rcChat.sessionsState
    val sessions = (sessionsState as? RcSessionsUiState.Ready)
        ?.sessions
        ?.distinctBy { it.sessionId }
        ?.sortedWith(compareByDescending<RcPcSession> { it.isMain })
        .orEmpty()
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "sessions-header") {
            SessionsHeader(
                rcChat = rcChat,
                state = sessionsState,
                count = if (sessionsState is RcSessionsUiState.Ready) sessions.size else null,
            )
        }
        item(key = "pc-status") {
            PcStatusCard(status = status, onAction = onStatusAction)
        }
        when (sessionsState) {
            RcSessionsUiState.Idle, RcSessionsUiState.Loading -> {
                if (status != PcStatus.Checking) {
                    item(key = "sessions-loading") {
                        LoadingState(text = stringResource(R.string.chats_loading))
                    }
                }
            }

            is RcSessionsUiState.Failed -> {
                if (status == PcStatus.Connected) {
                    item(key = "sessions-failed") {
                        ErrorState(
                            message = errorText(sessionsState.error),
                            retryLabel = stringResource(R.string.chat_retry),
                            onRetry = { rcChat.loadSessions() },
                        )
                    }
                }
            }

            is RcSessionsUiState.Ready -> {
                if (sessions.isEmpty()) {
                    item(key = "sessions-empty") {
                        EmptyState(
                            icon = ChatIcons.Inbox,
                            title = stringResource(R.string.chats_empty_title),
                            message = stringResource(R.string.chats_empty_message),
                            modifier = Modifier.padding(top = 24.dp),
                        )
                    }
                }
                items(sessions, key = { it.sessionId }) { session ->
                    SessionRow(
                        session = session,
                        onClick = { onOpenSession(session.sessionId) },
                        modifier = Modifier.animateItem(),
                    )
                }
                when {
                    sessionsState.loadingMore -> {
                        item(key = "sessions-more-loading") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 8.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                TypingDots(dotSize = 5.dp)
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = stringResource(R.string.chat_loading_more),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }

                    sessionsState.moreError != null -> {
                        item(key = "sessions-more-error") {
                            InlineError(
                                message = errorText(sessionsState.moreError),
                                actionLabel = stringResource(R.string.chat_retry),
                                onAction = { rcChat.loadMoreSessions() },
                            )
                        }
                    }

                    sessionsState.hasMore -> {
                        item(key = "sessions-more") {
                            Box(
                                modifier = Modifier.fillMaxWidth(),
                                contentAlignment = Alignment.Center,
                            ) {
                                BunnyButton(
                                    text = stringResource(R.string.chat_load_more),
                                    onClick = { rcChat.loadMoreSessions() },
                                    primary = false,
                                    compact = true,
                                )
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
            .padding(top = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconBadge(
            icon = ChatIcons.Chats,
            size = 38.dp,
            iconSize = 19.dp,
        )
        Spacer(Modifier.width(10.dp))
        Text(
            text = if (count != null) {
                stringResource(R.string.rc_sessions_title_count, count)
            } else {
                stringResource(R.string.rc_sessions_title)
            },
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f),
        )
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .bouncyClickable(enabled = state !is RcSessionsUiState.Loading) { rcChat.loadSessions() },
            contentAlignment = Alignment.Center,
        ) {
            if (state is RcSessionsUiState.Loading) {
                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
            } else {
                Icon(
                    imageVector = ChatIcons.Refresh,
                    contentDescription = stringResource(R.string.rc_refresh),
                    modifier = Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun SessionRow(
    session: RcPcSession,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val details = buildList {
        if (session.running) add(stringResource(R.string.rc_sessions_running))
        session.updatedAtMs?.let { add(formatTimestamp(it)) }
    }.joinToString(" · ")
    BunnyCard(
        modifier = modifier.fillMaxWidth(),
        onClick = onClick,
        highlighted = session.isMain,
        padding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(
                icon = when {
                    session.isMain -> ChatIcons.Carrot
                    session.running -> ChatIcons.Play
                    else -> ChatIcons.Chats
                },
                size = 42.dp,
                iconSize = if (session.isMain) 24.dp else 19.dp,
                background = if (session.running && !session.isMain) {
                    MaterialTheme.colorScheme.tertiaryContainer
                } else {
                    MaterialTheme.colorScheme.primaryContainer
                },
                tint = if (session.running && !session.isMain) {
                    MaterialTheme.colorScheme.onTertiaryContainer
                } else {
                    MaterialTheme.colorScheme.onPrimaryContainer
                },
                colorIcon = session.isMain,
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (session.isMain) {
                        stringResource(R.string.chat_main_title)
                    } else {
                        session.title.ifBlank { stringResource(R.string.chat_untitled) }
                    },
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (details.isNotBlank()) {
                    Spacer(Modifier.size(2.dp))
                    Text(
                        text = details,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Icon(
                imageVector = ChatIcons.ChevronRight,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
