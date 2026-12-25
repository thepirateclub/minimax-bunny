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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ru.thepirate.bunny.R
import ru.thepirate.bunny.data.AuthUiState
import ru.thepirate.bunny.data.BunnyController
import ru.thepirate.bunny.data.ProjectExpansionState
import ru.thepirate.bunny.data.ProjectSection
import ru.thepirate.bunny.data.ProjectSectionKind
import ru.thepirate.bunny.data.ProjectTaskGroup
import ru.thepirate.bunny.data.ProjectsModel
import ru.thepirate.bunny.data.RcPcSession
import ru.thepirate.bunny.data.RcSessionsUiState
import ru.thepirate.bunny.data.TaskStatusKind
import ru.thepirate.bunny.data.UiError
import ru.thepirate.bunny.data.buildProjectsModel
import ru.thepirate.bunny.data.taskStatusKind

/** Раздел «Проекты»: группы-пространства ПК и вложенные чаты-задачи. */
@Composable
fun ProjectsScreen(
    controller: BunnyController,
    onOpenSession: (String) -> Unit,
    onOpenRemoteControl: () -> Unit,
    onSessionExpired: () -> Unit,
    searchOpen: Boolean,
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
        controller.rc.loadBindings()
        rcChat.loadSessions()
    }
    var query by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(searchOpen) {
        if (!searchOpen) query = ""
    }
    var expansion by remember { mutableStateOf(ProjectExpansionState()) }
    val state = rcChat.sessionsState
    val ready = state as? RcSessionsUiState.Ready
    val fallbackName = stringResource(R.string.project_unnamed)
    val nowMs = remember(ready?.projects, ready?.sessions) { System.currentTimeMillis() }
    val model = remember(ready?.projects, ready?.sessions, query, nowMs, fallbackName) {
        ready?.let {
            buildProjectsModel(
                projects = it.projects,
                fallbackSessions = it.sessions,
                query = query,
                nowMs = nowMs,
                fallbackProjectName = fallbackName,
            )
        }
    }
    LaunchedEffect(ready?.projects) {
        ready?.projects?.let { projects ->
            expansion = expansion.withDefaultExpanded(projects)
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        if (searchOpen) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                placeholder = { Text(stringResource(R.string.projects_search_placeholder)) },
                leadingIcon = {
                    BunnyIcon(imageVector = ChatIcons.Search, contentDescription = null, modifier = Modifier.size(BunnyIconSize.Medium))
                },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { query = "" }) {
                            BunnyIcon(
                                imageVector = ChatIcons.Close,
                                contentDescription = stringResource(R.string.projects_search_clear),
                                modifier = Modifier.size(BunnyIconSize.Small),
                            )
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(BunnyRadius.Control),
            )
        }
        when {
            state is RcSessionsUiState.Idle || state is RcSessionsUiState.Loading -> {
                LoadingState(
                    text = stringResource(R.string.projects_loading),
                    modifier = Modifier.padding(top = 32.dp),
                )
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

            model != null -> {
                if (model.isEmpty) {
                    if (query.isNotBlank()) {
                        EmptyState(
                            icon = ChatIcons.Search,
                            title = stringResource(R.string.projects_search_empty_title),
                            message = stringResource(R.string.projects_search_empty_message),
                            actionLabel = stringResource(R.string.projects_reset_search),
                            onAction = { query = "" },
                            modifier = Modifier.padding(top = 24.dp),
                        )
                    } else {
                        EmptyState(
                            icon = ChatIcons.Projects,
                            title = stringResource(R.string.projects_empty_title),
                            message = stringResource(R.string.projects_empty_message),
                            actionLabel = stringResource(R.string.chat_refresh),
                            actionIcon = ChatIcons.Refresh,
                            onAction = { rcChat.loadSessions() },
                            modifier = Modifier.padding(top = 24.dp),
                        )
                    }
                } else {
                    ProjectsList(
                        model = model,
                        expansion = expansion,
                        onExpansionChange = { expansion = it },
                        onOpenSession = onOpenSession,
                        nowMs = nowMs,
                    )
                }
            }
        }
    }
}

@Composable
private fun ProjectsList(
    model: ProjectsModel,
    expansion: ProjectExpansionState,
    onExpansionChange: (ProjectExpansionState) -> Unit,
    onOpenSession: (String) -> Unit,
    nowMs: Long,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        model.sections.forEach { section ->
            item(key = "header-${section.kind}") {
                SectionHeader(
                    section = section,
                    expanded = expansion.earlierOpen,
                    onToggle = if (section.kind == ProjectSectionKind.EARLIER) {
                        { onExpansionChange(expansion.toggleEarlier()) }
                    } else {
                        null
                    },
                )
            }
            if (section.kind != ProjectSectionKind.EARLIER || expansion.earlierOpen) {
                items(
                    items = section.groups,
                    key = { group -> "group-${section.kind}-${group.key}" },
                ) { group ->
                    ProjectGroupCard(
                        group = group,
                        expanded = expansion.isExpanded(group.key),
                        endedExpanded = expansion.isEndedExpanded(group.key),
                        onToggle = { onExpansionChange(expansion.toggleGroup(group.key)) },
                        onToggleEnded = { onExpansionChange(expansion.toggleEnded(group.key)) },
                        onOpenSession = onOpenSession,
                        nowMs = nowMs,
                    )
                }
            }
        }
    }
}

@Composable
private fun SectionHeader(
    section: ProjectSection,
    expanded: Boolean,
    onToggle: (() -> Unit)?,
) {
    val title = when (section.kind) {
        ProjectSectionKind.ACTIVE -> stringResource(R.string.projects_section_active_count, section.groups.size)
        ProjectSectionKind.RECENT -> stringResource(R.string.projects_section_recent_count, section.groups.size)
        ProjectSectionKind.IDLE -> stringResource(R.string.projects_section_idle_count, section.groups.size)
        ProjectSectionKind.EARLIER -> stringResource(R.string.projects_section_earlier_count, section.groups.size)
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 6.dp)
            .then(if (onToggle != null) Modifier.bouncyClickable(onClick = onToggle) else Modifier),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        if (onToggle != null) {
            Icon(
                imageVector = ChatIcons.ChevronRightMono,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .size(BunnyIconSize.Small)
                    .rotate(if (expanded) 90f else 0f),
            )
        }
    }
}

@Composable
private fun ProjectGroupCard(
    group: ProjectTaskGroup,
    expanded: Boolean,
    endedExpanded: Boolean,
    onToggle: () -> Unit,
    onToggleEnded: () -> Unit,
    onOpenSession: (String) -> Unit,
    nowMs: Long,
) {
    BunnyCard(padding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .bouncyClickable(onClick = onToggle)
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = group.name,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    val countLabel = " · ${group.chatCount}"
                    Text(
                        text = countLabel,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.width(2.dp))
                    Icon(
                        imageVector = ChatIcons.ChevronRightMono,
                        contentDescription = stringResource(
                            if (expanded) R.string.project_collapse else R.string.project_expand,
                        ),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .size(BunnyIconSize.Small)
                            .rotate(if (expanded) 90f else 0f),
                    )
                }
                val secondary = buildList {
                    group.workspaceDir?.takeIf { it.isNotBlank() }?.let { add(it) }
                    if (group.hasPartialLoad && group.reportedSessions != null) {
                        add(stringResource(R.string.project_partial_load, group.chatCount, group.reportedSessions))
                    }
                }.joinToString(" · ")
                if (secondary.isNotEmpty()) {
                    Text(
                        text = secondary,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Column(horizontalAlignment = Alignment.End) {
                when {
                    group.runningCount > 0 -> Text(
                        text = stringResource(R.string.project_running_count, group.runningCount),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    group.errorCount > 0 -> Text(
                        text = stringResource(R.string.project_error_count, group.errorCount),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                val time = formatRelativeTime(group.latestActivityAtMs, nowMs)
                if (time.isNotEmpty()) {
                    Text(
                        text = time,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        if (expanded) {
            Spacer(Modifier.size(6.dp))
            if (group.chatCount == 0) {
                Text(
                    text = stringResource(R.string.project_no_chats),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp),
                )
            }
            group.running.forEach { session ->
                ProjectTaskCard(
                    session = session,
                    onClick = { onOpenSession(session.sessionId) },
                    nowMs = nowMs,
                )
                Spacer(Modifier.size(6.dp))
            }
            if (group.endedCount > 0) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .bouncyClickable(onClick = onToggleEnded)
                        .padding(horizontal = 4.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.project_ended_toggle, group.endedCount),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    Icon(
                        imageVector = ChatIcons.ChevronRightMono,
                        contentDescription = stringResource(
                            if (endedExpanded) R.string.project_ended_collapse else R.string.project_ended_expand,
                        ),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .size(BunnyIconSize.Small)
                            .rotate(if (endedExpanded) 90f else 0f),
                    )
                }
                if (endedExpanded) {
                    group.ended.forEach { session ->
                        ProjectTaskCard(
                            session = session,
                            onClick = { onOpenSession(session.sessionId) },
                            nowMs = nowMs,
                        )
                        Spacer(Modifier.size(6.dp))
                    }
                }
            }
        }
    }
}

