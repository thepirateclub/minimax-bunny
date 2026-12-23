package ru.thepirate.bunny.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ru.thepirate.bunny.R
import ru.thepirate.bunny.data.RcPcSession
import ru.thepirate.bunny.data.TaskStatusKind
import ru.thepirate.bunny.data.taskStatusKind

/** Вложенная карточка чата-задачи в группе проекта. */
@Composable
fun ProjectTaskCard(
    session: RcPcSession,
    onClick: () -> Unit,
    nowMs: Long,
) {
    val kind = taskStatusKind(session.statusType)
    val title = session.title.ifBlank { stringResource(R.string.task_untitled) }
    val origin = sessionOriginLabel(session.purpose, session.assignment, session.childSessions.size)
    val time = formatRelativeTime(session.updatedAtMs, nowMs)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 4.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            modifier = Modifier
                .padding(top = 14.dp, end = 8.dp)
                .size(14.dp),
            contentAlignment = Alignment.Center,
        ) {
            if (kind == TaskStatusKind.RUNNING) {
                CircularProgressIndicator(
                    modifier = Modifier.size(10.dp),
                    strokeWidth = 1.8.dp,
                    color = MaterialTheme.colorScheme.primary,
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(dotColor(kind)),
                )
            }
        }
        Surface(
            modifier = Modifier
                .weight(1f)
                .clip(RoundedCornerShape(16.dp))
                .bouncyClickable(onClick = onClick),
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceVariant,
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (origin != null) {
                        Text(
                            text = origin,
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
}

@Composable
private fun dotColor(kind: TaskStatusKind): Color = when (kind) {
    TaskStatusKind.RUNNING -> MaterialTheme.colorScheme.primary
    TaskStatusKind.ERROR -> MaterialTheme.colorScheme.error
    TaskStatusKind.STOPPED -> MaterialTheme.colorScheme.tertiary
    TaskStatusKind.DONE -> MaterialTheme.colorScheme.onSurfaceVariant
}
