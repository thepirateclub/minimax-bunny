package ru.thepirate.bunny.data

/** Состояние поиска и фильтров списка чатов ПК. */
data class ChatFilterState(
    val query: String = "",
    val mainOnly: Boolean = false,
    val runningOnly: Boolean = false,
    val hideService: Boolean = false,
) {
    val normalizedQuery: String get() = normalizeChatQuery(query)
    val isActive: Boolean get() = normalizedQuery.isNotEmpty() || mainOnly || runningOnly || hideService
}

/**
 * Надёжные признаки служебных диалогов задач: поле purpose, которое уже отдаёт шлюз ПК.
 * bunny-assignment создают задачи Bunny, local-task и local-background-task - фоновые задачи,
 * miniapp - служебные сессии мини-приложений. suggestion-session не скрывается:
 * такой диалог мог открыть сам пользователь.
 */
internal val SERVICE_PURPOSE_PREFIXES = listOf(
    "bunny-assignment:",
    "local-task:",
    "local-background-task:",
    "miniapp:",
)

/** Обрезает пробелы по краям и приводит к нижнему регистру для поиска по русскому и латинице. */
internal fun normalizeChatQuery(raw: String): String = raw.trim().lowercase()

/** Название диалога ровно такое, каким его видит пользователь в списке. */
internal fun visibleChatTitle(session: RcPcSession, mainLabel: String, untitledLabel: String): String =
    if (session.isMain) mainLabel else session.title.trim().ifBlank { untitledLabel }

internal fun isServiceSession(session: RcPcSession): Boolean {
    if (session.isMain) return false
    val purpose = session.purpose?.trim()?.lowercase().orEmpty()
    return purpose.isNotEmpty() && SERVICE_PURPOSE_PREFIXES.any { purpose.startsWith(it) }
}

internal fun countServiceSessions(sessions: List<RcPcSession>): Int = sessions.count(::isServiceSession)

/** Сортировка каталога: главный диалог всегда первый, дальше свежие, затем по названию. */
internal fun sortPcSessions(sessions: List<RcPcSession>): List<RcPcSession> =
    sessions.distinctBy { it.sessionId }.sortedWith(
        compareByDescending<RcPcSession> { it.isMain }
            .thenByDescending { it.updatedAtMs ?: Long.MIN_VALUE }
            .thenBy { it.title.lowercase() },
    )

/** Поиск по видимому названию и фильтры по реальным полям; порядок переданного списка сохраняется. */
internal fun filterPcSessions(
    sessions: List<RcPcSession>,
    filters: ChatFilterState,
    mainLabel: String,
    untitledLabel: String,
): List<RcPcSession> {
    val query = filters.normalizedQuery
    return sessions.filter { session ->
        if (filters.mainOnly && !session.isMain) return@filter false
        if (filters.runningOnly && !session.running) return@filter false
        if (filters.hideService && isServiceSession(session)) return@filter false
        query.isEmpty() ||
            visibleChatTitle(session, mainLabel, untitledLabel).lowercase().contains(query)
    }
}

internal data class MergedSessionPage(val sessions: List<RcPcSession>, val advanced: Boolean)

/** Склейка страниц каталога без дублей: список растёт, только если пришли новые диалоги. */
internal fun mergeSessionPage(existing: List<RcPcSession>, incoming: List<RcPcSession>): MergedSessionPage {
    val merged = (existing + incoming).distinctBy { it.sessionId }
    return MergedSessionPage(merged, merged.size > existing.size)
}
