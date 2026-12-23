package ru.thepirate.bunny.data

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
