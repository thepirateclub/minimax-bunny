package ru.thepirate.bunny.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ru.thepirate.bunny.R
import ru.thepirate.bunny.data.AuthUiState
import ru.thepirate.bunny.data.BunnyController
import ru.thepirate.bunny.data.FestiveSettingsController
import ru.thepirate.bunny.data.GeneratedTask
import ru.thepirate.bunny.data.RcSessionsUiState
import ru.thepirate.bunny.data.TaskStatusKind
import ru.thepirate.bunny.data.findGeneratedTask

/** Открытая порождённая задача: реальные метаданные и настоящая переписка с ПК. */
@Composable
fun WorkbenchTaskScreen(
    controller: BunnyController,
    sessionId: String,
    onOpenTask: (String) -> Unit,
    onSessionExpired: () -> Unit,
    onOpenChatLink: (String) -> Unit = {},
) {
    val state = controller.rcChat.sessionsState
    val ready = state as? RcSessionsUiState.Ready
    val fallbackName = stringResource(R.string.project_unnamed)
    val task = remember(ready?.projects, ready?.sessions, sessionId, fallbackName) {
        if (ready == null) {
            null
        } else {
            findGeneratedTask(
                projects = ready.projects,
                fallbackSessions = ready.sessions,
                fallbackProjectName = fallbackName,
                sessionId = sessionId,
            )
        }
    }
    val nowMs = remember(task) { System.currentTimeMillis() }
    ConversationScreen(
        chat = controller.rcChat,
        loggedIn = controller.authState is AuthUiState.LoggedIn,
        chatKey = sessionId,
        sessionId = sessionId,
        onNewChat = null,
        onSessionExpired = onSessionExpired,
        onChatLinkClick = onOpenChatLink,
        festive = FestiveSettingsController.get(LocalContext.current).enabled,
        banner = {
            if (task != null) {
                WorkbenchTaskBanner(task = task, nowMs = nowMs, onOpenTask = onOpenTask)
            }
        },
    )
}

@Composable
private fun WorkbenchTaskBanner(
    task: GeneratedTask,
    nowMs: Long,
    onOpenTask: (String) -> Unit,
) {
    val kind = task.statusKind
    val project = if (task.projectKey == "default" || task.projectName.equals("No project selected", true)) {
        stringResource(R.string.project_unnamed)
    } else {
        task.projectName
    }
    val origin = generatedOriginLabel(task.origin)
    val time = formatRelativeTime(task.updatedAtMs, nowMs)
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (kind == TaskStatusKind.RUNNING) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(11.dp),
                        strokeWidth = 1.8.dp,
                        color = MaterialTheme.colorScheme.primary,
                    )
                } else {
                    Spacer(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(taskStatusColor(kind)),
                    )
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    text = taskStatusLabel(kind),
                    style = MaterialTheme.typography.labelMedium,
                    color = taskStatusColor(kind),
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.weight(1f))
                if (time.isNotEmpty()) {
                    Text(
                        text = time,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Text(
                text = stringResource(R.string.workbench_task_banner_project, project) + " · " + origin,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (task.assignedAtMs != null) {
                Text(
                    text = stringResource(
                        R.string.workbench_task_banner_assigned,
                        formatRelativeTime(task.assignedAtMs, nowMs),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (task.childCount > 0) {
                Text(
                    text = stringResource(R.string.workbench_task_children, task.childCount),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            val parentId = task.parentSessionId
            val parentTitle = task.parentTitle
            if (!parentId.isNullOrBlank() && !parentTitle.isNullOrBlank()) {
                Text(
                    text = stringResource(R.string.workbench_task_banner_parent, parentTitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .padding(top = 2.dp)
                        .bouncyClickable { onOpenTask(parentId) },
                )
            }
        }
    }
}
