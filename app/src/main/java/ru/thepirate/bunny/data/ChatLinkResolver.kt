package ru.thepirate.bunny.data

/** Итог поиска чата по ID из ссылки в сообщении. */
sealed interface ChatLinkLookup {
    /** Чат есть среди доступных приложению чатов. */
    data class Found(val sessionId: String) : ChatLinkLookup

    /** Каталог загружен, но чата с таким ID в нём нет. */
    data class Missing(val sessionId: String) : ChatLinkLookup

    /** Каталог чатов не загружен или загрузка не удалась. */
    data class Unavailable(val error: UiError?) : ChatLinkLookup
}

/**
 * Ищет чат по ID в загруженном каталоге ПК: разделы «Проекты» и «История», список чатов ПК
 * и дочерние задачи. Открытые и подтверждённые диалоги учитываются до готовности каталога.
 */
fun lookupChatLink(
    sessionId: String,
    state: RcSessionsUiState,
    extraKnownIds: Set<String> = emptySet(),
): ChatLinkLookup {
    if (sessionId in extraKnownIds) return ChatLinkLookup.Found(sessionId)
    val ready = state as? RcSessionsUiState.Ready
        ?: return ChatLinkLookup.Unavailable((state as? RcSessionsUiState.Failed)?.error)
    if (catalogContains(ready, sessionId)) return ChatLinkLookup.Found(sessionId)
    return ChatLinkLookup.Missing(sessionId)
}

private fun catalogContains(ready: RcSessionsUiState.Ready, sessionId: String): Boolean {
    fun matches(session: RcPcSession): Boolean =
        session.sessionId == sessionId || session.childSessions.any { it.sessionId == sessionId }
    if (ready.sessions.any(::matches)) return true
    return ready.projects.any { project -> project.sessions.any(::matches) }
}
