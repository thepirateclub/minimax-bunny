package ru.thepirate.bunny.data

/** Секции экрана «Проекты» по реальным данным: выполнение, свежесть и наличие задач. */
enum class ProjectSectionKind { ACTIVE, RECENT, IDLE, EARLIER }

enum class TaskStatusKind { RUNNING, ERROR, STOPPED, DONE }

fun taskStatusKind(statusType: Int?): TaskStatusKind = when (statusType) {
    1 -> TaskStatusKind.RUNNING
    2 -> TaskStatusKind.ERROR
    3 -> TaskStatusKind.STOPPED
    else -> TaskStatusKind.DONE
}

/** Имя проекта из шлюза; для служебного default используется русская подпись. */
fun projectDisplayName(project: RcProject, fallback: String): String {
    if (project.key == "default" || project.name.equals("No project selected", ignoreCase = true)) {
        return fallback
    }
    project.name.trim().takeIf { it.isNotEmpty() }?.let { return it }
    return folderName(project.workspaceDir) ?: fallback
}

private fun folderName(path: String?): String? {
    if (path.isNullOrBlank()) return null
    val trimmed = path.trimEnd('\\', '/')
    val index = trimmed.indexOfLast { it == '\\' || it == '/' }
    return if (index >= 0) trimmed.substring(index + 1).takeIf { it.isNotBlank() } else trimmed
}

/** Группа проекта с разделением чатов на выполняющиеся и завершённые. */
data class ProjectTaskGroup(
    val key: String,
    val name: String,
    val workspaceDir: String?,
    val running: List<RcPcSession>,
    val ended: List<RcPcSession>,
    val latestActivityAtMs: Long?,
    val reportedSessions: Int?,
    val archived: Boolean,
) {
    val chatCount: Int get() = running.size + ended.size
    val runningCount: Int get() = running.size
    val endedCount: Int get() = ended.size
    val errorCount: Int get() = ended.count { taskStatusKind(it.statusType) == TaskStatusKind.ERROR }
    val hasPartialLoad: Boolean get() = reportedSessions != null && reportedSessions > chatCount
}

data class ProjectSection(
    val kind: ProjectSectionKind,
    val groups: List<ProjectTaskGroup>,
)

data class ProjectsModel(
    val sections: List<ProjectSection>,
    val totalGroups: Int,
    val totalChats: Int,
) {
    val isEmpty: Boolean get() = totalGroups == 0
}

/** Состояние раскрытия групп, списка завершённых задач и секции «Ранее». */
data class ProjectExpansionState(
    val expandedGroups: Set<String> = emptySet(),
    val endedGroups: Set<String> = emptySet(),
    val earlierOpen: Boolean = false,
    val initialized: Boolean = false,
) {
    fun isExpanded(key: String): Boolean = key in expandedGroups

    fun isEndedExpanded(key: String): Boolean = key in endedGroups

    fun toggleGroup(key: String): ProjectExpansionState = copy(
        expandedGroups = if (key in expandedGroups) expandedGroups - key else expandedGroups + key,
    )

    fun toggleEnded(key: String): ProjectExpansionState = copy(
        endedGroups = if (key in endedGroups) endedGroups - key else endedGroups + key,
    )

    fun toggleEarlier(): ProjectExpansionState = copy(earlierOpen = !earlierOpen)

    /** При первой загрузке раскрываются только группы с выполняющимися задачами. */
    fun withDefaultExpanded(projects: List<RcProject>): ProjectExpansionState {
        if (initialized) return this
        val defaults = projects
            .filter { project -> project.sessions.any { it.running || it.statusType == 1 } }
            .map { it.key }
            .toSet()
        return copy(expandedGroups = expandedGroups + defaults, initialized = true)
    }
}

private const val DEFAULT_RECENT_WINDOW_MS = 7L * 24L * 60L * 60L * 1000L

/**
 * Собирает двухуровневый список «Проекты»: группы-проекты и их чаты-задачи.
 * Все counts, время и статусы берутся из ответа шлюза, без выдуманных значений.
 */
fun buildProjectsModel(
    projects: List<RcProject>,
    fallbackSessions: List<RcPcSession> = emptyList(),
    query: String = "",
    nowMs: Long,
    fallbackProjectName: String,
    recentWindowMs: Long = DEFAULT_RECENT_WINDOW_MS,
): ProjectsModel {
    val normalized = query.trim().lowercase()
    val sourceGroups = if (projects.isNotEmpty()) {
        projects.filterNot { it.hidden }.map { project ->
            val resolved = projectDisplayName(project, fallbackProjectName)
            RawGroup(
                key = project.key,
                name = resolved,
                workspaceDir = project.workspaceDir,
                reported = project.sessionCount,
                archived = project.archived,
                projectLatest = project.latestActivityAtMs,
                sessions = project.sessions,
                query = normalized,
            )
        }
    } else if (fallbackSessions.isNotEmpty()) {
        listOf(
            RawGroup(
                key = "default",
                name = fallbackProjectName,
                workspaceDir = null,
                reported = null,
                archived = false,
                projectLatest = null,
                sessions = fallbackSessions,
                query = normalized,
            )
        )
    } else {
        emptyList()
    }

    val groups = sourceGroups.mapNotNull { raw -> raw.toGroup() }
    val active = groups.filter { it.runningCount > 0 }
        .sortedWith(
            compareByDescending<ProjectTaskGroup> { it.runningCount }
                .thenByDescending { it.latestActivityAtMs ?: Long.MIN_VALUE }
                .thenBy { it.name.lowercase() },
        )
    val recent = groups.filter { group ->
        group.runningCount == 0 &&
            group.chatCount > 0 &&
            group.latestActivityAtMs != null &&
            nowMs - group.latestActivityAtMs <= recentWindowMs
    }.sortedWith(
        compareByDescending<ProjectTaskGroup> { it.latestActivityAtMs ?: Long.MIN_VALUE }
            .thenBy { it.name.lowercase() },
    )
    val idle = groups.filter { group ->
        group.runningCount == 0 &&
            group !in recent &&
            (group.chatCount == 0 || group.latestActivityAtMs == null)
    }.sortedBy { it.name.lowercase() }
    val earlier = groups.filter { group ->
        group.runningCount == 0 &&
            group !in recent &&
            group !in idle
    }.sortedWith(
        compareByDescending<ProjectTaskGroup> { it.latestActivityAtMs ?: Long.MIN_VALUE }
            .thenBy { it.name.lowercase() },
    )
    val sections = buildList {
        if (active.isNotEmpty()) add(ProjectSection(ProjectSectionKind.ACTIVE, active))
        if (recent.isNotEmpty()) add(ProjectSection(ProjectSectionKind.RECENT, recent))
        if (idle.isNotEmpty()) add(ProjectSection(ProjectSectionKind.IDLE, idle))
        if (earlier.isNotEmpty()) add(ProjectSection(ProjectSectionKind.EARLIER, earlier))
    }
    return ProjectsModel(
        sections = sections,
        totalGroups = groups.size,
        totalChats = groups.sumOf { it.chatCount },
    )
}

/** Поиск чата по ID в загруженном каталоге (включая дочерние задачи). */
fun findSessionTitleInState(state: RcSessionsUiState, sessionId: String?): String? {
    if (sessionId == null) return null
    val ready = state as? RcSessionsUiState.Ready ?: return null
    val direct = ready.sessions.firstOrNull { it.sessionId == sessionId }?.title
    if (!direct.isNullOrBlank()) return direct
    ready.sessions.forEach { session ->
        session.childSessions.firstOrNull { it.sessionId == sessionId }?.title
            ?.takeIf { it.isNotBlank() }
            ?.let { return it }
    }
    ready.projects.forEach { project ->
        project.sessions.firstOrNull { it.sessionId == sessionId }?.title
            ?.takeIf { it.isNotBlank() }
            ?.let { return it }
        project.sessions.forEach { session ->
            session.childSessions.firstOrNull { it.sessionId == sessionId }?.title
                ?.takeIf { it.isNotBlank() }
                ?.let { return it }
        }
    }
    return null
}

private data class RawGroup(
    val key: String,
    val name: String,
    val workspaceDir: String?,
    val reported: Int?,
    val archived: Boolean,
    val projectLatest: Long?,
    val sessions: List<RcPcSession>,
    val query: String,
) {
    fun toGroup(): ProjectTaskGroup? {
        val visible = sessions
            .filterNot { it.visibility.equals("hidden", ignoreCase = true) }
            .distinctBy { it.sessionId }
        val projectMatches = query.isEmpty() ||
            name.lowercase().contains(query) ||
            workspaceDir?.lowercase()?.contains(query) == true
        val matched = when {
            query.isEmpty() || projectMatches -> visible
            else -> visible.filter { it.title.lowercase().contains(query) }
        }
        if (!projectMatches && matched.isEmpty()) return null
        val sorted = matched.sortedWith(
            compareByDescending<RcPcSession> { it.running || it.statusType == 1 }
                .thenByDescending { it.updatedAtMs ?: Long.MIN_VALUE }
                .thenBy { it.title.lowercase() },
        )
        val running = sorted.filter { it.running || it.statusType == 1 }
        val ended = sorted.filterNot { it.running || it.statusType == 1 }
        val sessionLatest = matched.mapNotNull { it.updatedAtMs }.maxOrNull()
        val latest = maxOfNullable(projectLatest, sessionLatest)
        val reportedCount = if (query.isEmpty()) {
            reported?.let { maxOf(it, visible.size) }
        } else {
            null
        }
        return ProjectTaskGroup(
            key = key,
            name = name,
            workspaceDir = workspaceDir,
            running = running,
            ended = ended,
            latestActivityAtMs = latest,
            reportedSessions = reportedCount,
            archived = archived,
        )
    }
}

private fun maxOfNullable(first: Long?, second: Long?): Long? = when {
    first == null -> second
    second == null -> first
    else -> maxOf(first, second)
}
