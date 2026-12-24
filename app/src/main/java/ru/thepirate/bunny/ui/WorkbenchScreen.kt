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
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ru.thepirate.bunny.R
import ru.thepirate.bunny.data.AuthUiState
import ru.thepirate.bunny.data.BunnyController
import ru.thepirate.bunny.data.GeneratedTask
import ru.thepirate.bunny.data.RcSessionsUiState
import ru.thepirate.bunny.data.TaskStatusKind
import ru.thepirate.bunny.data.UiError
import ru.thepirate.bunny.data.buildGeneratedTasks

/** История: плоский список порождённых задач Bunny с ПК и переход к их содержанию. */
@Composable
fun WorkbenchScreen(
    controller: BunnyController,
    onOpenTask: (String) -> Unit,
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
    LaunchedEffect(Unit) {
        controller.rc.ensureBindingsLoaded()
        rcChat.loadSessions()
    }
    val state = rcChat.sessionsState
    val ready = state as? RcSessionsUiState.Ready
    val fallbackName = stringResource(R.string.project_unnamed)
    val nowMs = remember(ready?.projects, ready?.sessions) { System.currentTimeMillis() }
    val tasks = remember(ready?.projects, ready?.sessions, fallbackName) {
        ready?.let {
            buildGeneratedTasks(
                projects = it.projects,
                fallbackSessions = it.sessions,
                fallbackProjectName = fallbackName,
            )
        }.orEmpty()
    }
    Column(modifier = Modifier.fillMaxSize()) {
        WorkbenchHeader(
            count = if (state is RcSessionsUiState.Ready) tasks.size else null,
            loading = state is RcSessionsUiState.Loading,
            onRefresh = { rcChat.loadSessions() },
        )
        when {
            state is RcSessionsUiState.Idle || state is RcSessionsUiState.Loading -> {
                LoadingState(text = stringResource(R.string.workbench_loading))
            }

            state is RcSessionsUiState.Failed -> {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    ErrorState(
                        message = errorText(state.error),
                        retryLabel = stringResource(R.string.chat_retry),
                        onRetry = { rcChat.loadSessions() },
                    )
                    if (state.error == UiError.NotBound) {
                        BunnyButton(
                            text = stringResource(R.string.projects_connect_pc),
                            onClick = onOpenRemoteControl,
                            primary = false,
                            compact = true,
                        )
                    }
                }
            }

            state is RcSessionsUiState.Ready -> {
                if (tasks.isEmpty()) {
                    EmptyState(
                        icon = ChatIcons.History,
                        title = stringResource(R.string.workbench_empty_title),
                        message = stringResource(R.string.workbench_empty_message),
                        actionLabel = stringResource(R.string.chat_refresh),
                        actionIcon = ChatIcons.Refresh,
                        onAction = { rcChat.loadSessions() },
                        modifier = Modifier.padding(top = 20.dp),
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        items(tasks, key = { it.sessionId }) { task ->
                            WorkbenchTaskCard(
                                task = task,
                                onClick = { onOpenTask(task.sessionId) },
                                nowMs = nowMs,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WorkbenchHeader(
    count: Int?,
    loading: Boolean,
    onRefresh: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconBadge(icon = ChatIcons.History, size = 38.dp, iconSize = 19.dp)
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = if (count != null) {
                    stringResource(R.string.workbench_generated_count, count)
                } else {
                    stringResource(R.string.workbench_generated_title)
                },
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = stringResource(R.string.workbench_generated_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        IconButton(onClick = onRefresh, enabled = !loading) {
            if (loading) {
                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
            } else {
                Icon(
                    imageVector = ChatIcons.Refresh,
                    contentDescription = stringResource(R.string.workbench_refresh),
                )
            }
        }
    }
}

@Composable
private fun WorkbenchTaskCard(
    task: GeneratedTask,
    onClick: () -> Unit,
    nowMs: Long,
) {
    val kind = task.statusKind
    val title = task.title.ifBlank { stringResource(R.string.task_untitled) }
    val time = formatRelativeTime(task.updatedAtMs, nowMs)
    val project = if (task.projectKey == "default" || task.projectName.equals("No project selected", true)) {
        stringResource(R.string.project_unnamed)
    } else {
        task.projectName
    }
    val origin = generatedOriginLabel(task.origin)
    val secondary = "$project · $origin"
    BunnyCard(
        onClick = onClick,
        padding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier.size(16.dp),
                contentAlignment = Alignment.Center,
            ) {
                if (kind == TaskStatusKind.RUNNING) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(11.dp),
                        strokeWidth = 1.8.dp,
                        color = MaterialTheme.colorScheme.primary,
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(statusDot(kind)),
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = secondary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!task.parentTitle.isNullOrBlank()) {
                    Text(
                        text = stringResource(R.string.workbench_task_banner_parent, task.parentTitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = taskStatusLabel(kind),
                    style = MaterialTheme.typography.labelSmall,
                    color = taskStatusColor(kind),
                )
                if (time.isNotEmpty()) {
                    Text(
                        text = time,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun statusDot(kind: TaskStatusKind): Color = when (kind) {
    TaskStatusKind.RUNNING -> MaterialTheme.colorScheme.primary
    TaskStatusKind.ERROR -> MaterialTheme.colorScheme.error
    TaskStatusKind.STOPPED -> MaterialTheme.colorScheme.tertiary
    TaskStatusKind.DONE -> MaterialTheme.colorScheme.onSurfaceVariant
}
