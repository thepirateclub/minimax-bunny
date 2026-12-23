package ru.thepirate.bunny.data

/** Назначение задачи, созданной Bunny на ПК (поле assignment сессии). */
data class RcAssignment(
    val assignerSessionId: String?,
    val assignerAgentName: String?,
    val assignedAtMs: Long?,
    val via: String?,
    val depth: Int?,
    val reportBack: Boolean?,
)

/** Дочерняя задача, порождённая внутри диалога ПК (child_sessions). */
data class RcChildSession(
    val sessionId: String,
    val title: String,
    val updatedAtMs: Long?,
    val running: Boolean,
    val purpose: String?,
    val agentName: String?,
    val sessionKind: Int?,
    val archived: Boolean,
    val statusType: Int? = null,
) {
    /** Признак порождённой задачи по реальному полю purpose. */
    val isGenerated: Boolean
        get() = purpose?.let { prefix ->
            GENERATED_PURPOSE_PREFIXES.any { prefix.startsWith(it) }
        } ?: false
}

/** Диалог Bunny на привязанном ПК (из списка sidebar, projects или проверенного главного ID). */
data class RcPcSession(
    val sessionId: String,
    val title: String,
    val updatedAtMs: Long?,
    val running: Boolean,
    val isMain: Boolean = false,
    val agentName: String? = null,
    val sessionType: Int? = null,
    val visibility: String? = null,
    /** Назначение сессии с ПК: bunny-assignment для диалогов задач, созданных Bunny. */
    val purpose: String? = null,
    val assignment: RcAssignment? = null,
    val childSessions: List<RcChildSession> = emptyList(),
    val createdAtMs: Long? = null,
    val archived: Boolean = false,
    val sessionKind: Int? = null,
    val projectKey: String? = null,
    val projectName: String? = null,
    /** Статус из шлюза: 0 покой, 1 выполняется, 2 ошибка, 3 остановлено. */
    val statusType: Int? = null,
    val statusMessage: String? = null,
)

/** Проект (пространство) ПК со своими сессиями. */
data class RcProject(
    val key: String,
    val name: String,
    val workspaceDir: String?,
    val sessionCount: Int?,
    val latestActivityAtMs: Long?,
    val archived: Boolean = false,
    val hidden: Boolean = false,
    val pinned: Boolean = false,
    val sessions: List<RcPcSession> = emptyList(),
)

/** Проект ПК с признаком недогруженных сессий. */
data class RcProjectPage(
    val projectKey: String,
    val hasMoreSessions: Boolean,
    val nextSessionCursor: String?,
)

/** Страница списка диалогов проектов ПК и кандидаты в главный диалог. */
data class RcProjectSessions(
    val sessions: List<RcPcSession>,
    val assignerIds: List<String>,
    val projects: List<RcProjectPage> = emptyList(),
    val groups: List<RcProject> = emptyList(),
)

/** Страница диалогов одного проекта ПК (GET /remote-control/project/sessions). */
data class RcProjectSessionPage(
    val sessions: List<RcPcSession>,
    val assignerIds: List<String>,
    val nextCursor: String?,
    val hasMore: Boolean,
)

/** Ответ шлюза на доставку сообщения в диалог ПК через remote-message. */
data class RcRemoteMessageResult(
    val mode: String?,
    val turnId: String?,
    val queueItemId: String?,
)

/** Префиксы purpose, по которым шлюз помечает порождённые задачи. */
internal val GENERATED_PURPOSE_PREFIXES = listOf(
    "bunny-assignment:",
    "local-task:",
    "local-background-task:",
)

/**
 * Строгий признак главного диалога Bunny на ПК: root-сессия агента bunny, скрытая из списков.
 * Название не проверяется, чтобы переименование не ломало поиск. Уникальность кандидата
 * проверяет каталог: если под правило подходит больше одного диалога, метка не ставится.
 */
internal fun isMainDialog(
    sessionType: Int?,
    visibility: String?,
    agentName: String?,
): Boolean = sessionType == 1 &&
    visibility.equals("hidden", ignoreCase = true) &&
    agentName.equals("bunny", ignoreCase = true)
