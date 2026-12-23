package ru.thepirate.bunny.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import ru.thepirate.bunny.R
import ru.thepirate.bunny.data.GeneratedOrigin
import ru.thepirate.bunny.data.RcAssignment
import ru.thepirate.bunny.data.TaskStatusKind

@Composable
fun taskStatusLabel(kind: TaskStatusKind): String = when (kind) {
    TaskStatusKind.RUNNING -> stringResource(R.string.task_status_running)
    TaskStatusKind.ERROR -> stringResource(R.string.task_status_error)
    TaskStatusKind.STOPPED -> stringResource(R.string.task_status_stopped)
    TaskStatusKind.DONE -> stringResource(R.string.task_status_done)
}

@Composable
fun taskStatusColor(kind: TaskStatusKind): Color = when (kind) {
    TaskStatusKind.RUNNING -> MaterialTheme.colorScheme.primary
    TaskStatusKind.ERROR -> MaterialTheme.colorScheme.error
    TaskStatusKind.STOPPED -> MaterialTheme.colorScheme.tertiary
    TaskStatusKind.DONE -> MaterialTheme.colorScheme.onSurfaceVariant
}

@Composable
fun generatedOriginLabel(origin: GeneratedOrigin): String = when (origin) {
    GeneratedOrigin.ASSIGNMENT -> stringResource(R.string.task_origin_assignment)
    GeneratedOrigin.LOCAL_TASK -> stringResource(R.string.task_origin_local)
    GeneratedOrigin.BACKGROUND_TASK -> stringResource(R.string.task_origin_background)
}

/** Реальная строка происхождения чата: назначение Bunny, подзадача или дочерние задачи. */
@Composable
fun sessionOriginLabel(
    purpose: String?,
    assignment: RcAssignment?,
    childCount: Int,
): String? {
    val value = purpose.orEmpty()
    val base = when {
        assignment != null || value.startsWith("bunny-assignment:") ->
            stringResource(R.string.task_origin_assignment)
        value.startsWith("local-background-task:") ->
            stringResource(R.string.task_origin_background)
        value.startsWith("local-task:") ->
            stringResource(R.string.task_origin_local)
        else -> null
    }
    return when {
        base != null && childCount > 0 ->
            stringResource(R.string.task_origin_with_children, base, childCount)
        base != null -> base
        childCount > 0 -> stringResource(R.string.task_children_count, childCount)
        else -> null
    }
}
