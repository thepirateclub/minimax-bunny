package ru.thepirate.bunny.data

/** Происхождение порождённой задачи по реальным полям purpose и assignment. */
enum class GeneratedOrigin { ASSIGNMENT, LOCAL_TASK, BACKGROUND_TASK }

data class GeneratedTask(
    val sessionId: String,
    val title: String,
    val projectKey: String,
    val projectName: String,
    val statusType: Int?,
    val statusMessage: String?,
    val updatedAtMs: Long?,
    val assignedAtMs: Long?,
    val createdAtMs: Long?,
    val origin: GeneratedOrigin,
    val agentName: String?,
    val purpose: String?,
    val parentSessionId: String? = null,
    val parentTitle: String? = null,
    val childCount: Int = 0,
) {
    val running: Boolean get() = statusType == 1 || taskStatusKind(statusType) == TaskStatusKind.RUNNING
    val statusKind: TaskStatusKind get() = taskStatusKind(statusType)
}

/**
 * Собирает порождённые задачи со всех проектов ПК: назначенные Bunny задачи,
 * локальные подзадачи и фоновые дочерние задачи. Ничего не синтезирует.
 */
fun buildGeneratedTasks(
    projects: List<RcProject>,
    fallbackSessions: List<RcPcSession> = emptyList(),
    fallbackProjectName: String,
): List<GeneratedTask> {
    val entries = ArrayList<SourceSession>()
    val seenProjects = HashSet<String>()
    projects.forEach { project ->
        val name = projectDisplayName(project, fallbackProjectName)
        project.sessions.forEach { session ->
            entries.add(SourceSession(session, project.key, name))
        }
        seenProjects.add(project.key)
    }
    val knownIds = entries.mapTo(HashSet()) { it.session.sessionId }
    fallbackSessions.forEach { session ->
        if (session.sessionId !in knownIds) {
            val key = session.projectKey?.takeIf { it.isNotBlank() } ?: "default"
            val name = session.projectName?.takeIf { it.isNotBlank() } ?: fallbackProjectName
            entries.add(SourceSession(session, key, name))
        }
    }

    val parents = HashMap<String, ParentRef>()
    entries.forEach { entry ->
        entry.session.childSessions.forEach { child ->
            if (child.sessionId != entry.session.sessionId) {
                parents.putIfAbsent(
                    child.sessionId,
                    ParentRef(entry.session.sessionId, entry.session.title),
                )
            }
        }
    }

    val tasks = LinkedHashMap<String, GeneratedTask>()
    entries.forEach { entry ->
        val session = entry.session
        if (session.visibility.equals("hidden", ignoreCase = true)) return@forEach
        val origin = originOf(session.purpose, session.assignment != null) ?: return@forEach
        val parent = parents[session.sessionId]?.takeIf { it.sessionId != session.sessionId }
        tasks.putIfAbsent(
            session.sessionId,
            GeneratedTask(
                sessionId = session.sessionId,
                title = session.title,
                projectKey = entry.projectKey,
                projectName = entry.projectName,
                statusType = session.statusType,
                statusMessage = session.statusMessage,
                updatedAtMs = session.updatedAtMs,
                assignedAtMs = session.assignment?.assignedAtMs,
                createdAtMs = session.createdAtMs,
                origin = origin,
                agentName = session.agentName,
                purpose = session.purpose,
                parentSessionId = parent?.sessionId,
                parentTitle = parent?.title,
                childCount = session.childSessions.size,
            ),
        )
    }
    entries.forEach { entry ->
        val session = entry.session
        session.childSessions.forEach { child ->
            val origin = originOf(child.purpose, false) ?: return@forEach
            if (child.sessionId in tasks) return@forEach
            tasks[child.sessionId] = GeneratedTask(
                sessionId = child.sessionId,
                title = child.title,
                projectKey = entry.projectKey,
                projectName = entry.projectName,
                statusType = child.statusType ?: if (child.running) 1 else 0,
                statusMessage = null,
                updatedAtMs = child.updatedAtMs,
                assignedAtMs = null,
                createdAtMs = null,
                origin = origin,
                agentName = child.agentName,
                purpose = child.purpose,
                parentSessionId = session.sessionId,
                parentTitle = session.title,
                childCount = 0,
            )
        }
    }
    return tasks.values.sortedWith(
        compareByDescending<GeneratedTask> { it.running }
            .thenByDescending { (it.updatedAtMs ?: it.assignedAtMs ?: Long.MIN_VALUE) }
            .thenBy { it.title.lowercase() },
    )
}

fun findGeneratedTask(
    projects: List<RcProject>,
    fallbackSessions: List<RcPcSession>,
    fallbackProjectName: String,
    sessionId: String?,
): GeneratedTask? {
    if (sessionId.isNullOrBlank()) return null
    return buildGeneratedTasks(projects, fallbackSessions, fallbackProjectName)
        .firstOrNull { it.sessionId == sessionId }
}

internal fun originOf(purpose: String?, hasAssignment: Boolean): GeneratedOrigin? {
    val value = purpose.orEmpty()
    return when {
        hasAssignment || value.startsWith("bunny-assignment:") -> GeneratedOrigin.ASSIGNMENT
        value.startsWith("local-background-task:") -> GeneratedOrigin.BACKGROUND_TASK
        value.startsWith("local-task:") -> GeneratedOrigin.LOCAL_TASK
        else -> null
    }
}

private data class SourceSession(
    val session: RcPcSession,
    val projectKey: String,
    val projectName: String,
)

private data class ParentRef(val sessionId: String, val title: String)
