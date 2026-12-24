package ru.thepirate.bunny.data

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

private const val LOCAL_ID_PREFIX = "local-"
private const val LOCAL_MATCH_TOLERANCE_MS = 15_000L

/** Свежая порция истории, собранная от новых сообщений к старым до известного ID. */
internal data class RcSyncedHistory(
    val items: List<CloudMessage>,
    val nextCursor: String?,
    val hasMore: Boolean,
    val overlapFound: Boolean,
)

/**
 * Догрузка пропущенного хвоста истории. Сначала берётся последняя страница; если она
 * не пересекается с уже известными сообщениями, запрашиваются следующие страницы, пока
 * не найдётся известный ID или не кончится история. Повтор курсора, пустая страница и
 * страница без новых ID останавливают обход; незакрытая дыра тогда отдаётся курсором
 * самой старой страницы.
 */
internal suspend fun fetchMissingHistory(
    current: List<ChatMessage>,
    fetchPage: suspend (before: String?) -> CloudPage<CloudMessage>,
): RcSyncedHistory {
    val known = current.asSequence()
        .filterNot { it.id.startsWith(LOCAL_ID_PREFIX) }
        .map { it.id }
        .toSet()
    val pages = ArrayList<CloudPage<CloudMessage>>()
    val seenIds = HashSet<String>()
    var page = fetchPage(null)
    pages.add(page)
    page.items.forEach { seenIds.add(it.msgId) }
    var overlap = page.items.any { it.msgId in known }
    val visited = HashSet<String>()
    while (known.isNotEmpty() && !overlap && page.hasMore && !page.nextCursor.isNullOrBlank()) {
        currentCoroutineContext().ensureActive()
        val cursor = page.nextCursor
        if (!visited.add(cursor)) break
        val next = fetchPage(cursor)
        pages.add(next)
        if (next.items.isNotEmpty()) {
            overlap = next.items.any { it.msgId in known }
        }
        if (next.items.isEmpty()) break
        val newIds = next.items.count { seenIds.add(it.msgId) }
        if (newIds == 0) break
        page = next
    }
    val items = pages.asReversed().flatMap { it.items }.distinctBy { it.msgId }
    val oldest = pages.last()
    val next = oldest.nextCursor?.takeIf { it.isNotBlank() }
    return RcSyncedHistory(
        items = items,
        nextCursor = next,
        hasMore = oldest.hasMore && next != null,
        overlapFound = overlap,
    )
}

/** Склейка свежей страницы с уже загруженной перепиской без потери старых страниц и черновика. */
internal fun mergeSyncedHistory(
    current: ConversationState,
    sessionId: String,
    synced: RcSyncedHistory,
): ConversationState {
    val incoming = synced.items.mapNotNull { mapHistoryMessage(it) }.distinctBy { it.id }
    if (incoming.isEmpty() && current.historyLoaded && current.messages.isNotEmpty()) {
        return current.copy(
            sessionId = sessionId,
            loadingHistory = false,
            historyError = null,
        )
    }
    val gapUnresolved = incoming.isNotEmpty() &&
        !synced.overlapFound && synced.hasMore && synced.nextCursor != null
    if (!current.historyLoaded || current.messages.isEmpty() || gapUnresolved) {
        val hasMore = synced.hasMore && synced.nextCursor != null
        return current.copy(
            sessionId = sessionId,
            messages = withPendingLocals(current.messages, incoming),
            nextCursor = if (hasMore) synced.nextCursor else null,
            hasMore = hasMore,
            historyLoaded = true,
            loadingHistory = false,
            historyError = null,
        )
    }
    // Узкое окно дрейфа: overlapFound посчитан по переписке на момент fetchMissingHistory, а сюда
    // приходит уже обновлённое состояние. Если за время запроса переписку заменили так, что общего
    // якоря в ней больше нет, серверные сообщения, не попавшие в свежую порцию, отбрасываются
    // (прежняя версия их сохраняла). Вернуть их на экран можно только догрузкой старых страниц.
    val plan = mergePlan(current.messages, incoming, keepUnmatchedServer = false)
    val keepPagination = plan.olderCount > 0
    val hasMore = if (keepPagination) {
        current.hasMore
    } else {
        synced.hasMore && synced.nextCursor != null
    }
    val nextCursor = if (keepPagination) {
        current.nextCursor
    } else {
        synced.nextCursor.takeIf { hasMore }
    }
    return current.copy(
        sessionId = sessionId,
        messages = plan.messages,
        nextCursor = nextCursor,
        hasMore = hasMore,
        historyLoaded = true,
        loadingHistory = false,
        historyError = null,
    )
}

/** Склейка свежей первой страницы с уже показанной перепиской для опроса ответа. */
internal fun mergeFetchedMessages(
    existing: List<ChatMessage>,
    incoming: List<ChatMessage>,
): List<ChatMessage> {
    if (existing.isEmpty()) return incoming
    if (incoming.isEmpty()) return existing
    return mergePlan(existing, incoming, keepUnmatchedServer = true).messages
}

private data class HistoryMergePlan(
    val messages: List<ChatMessage>,
    val olderCount: Int,
)

private fun mergePlan(
    existing: List<ChatMessage>,
    incoming: List<ChatMessage>,
    keepUnmatchedServer: Boolean,
): HistoryMergePlan {
    val incomingIds = incoming.mapTo(HashSet()) { it.id }
    val existingServer = existing.filterNot { it.id.startsWith(LOCAL_ID_PREFIX) }
    val anchor = existing.indexOfFirst { it.id in incomingIds }
    val firstTimestamp = incoming.firstOrNull()?.timestampMs
    val older = when {
        anchor >= 0 -> existing.subList(0, anchor).filter {
            !it.id.startsWith(LOCAL_ID_PREFIX) && it.id !in incomingIds
        }
        keepUnmatchedServer -> existingServer.filter {
            it.id !in incomingIds && (
                firstTimestamp == null || it.timestampMs == null || it.timestampMs <= firstTimestamp
                )
        }
        else -> emptyList()
    }
    val server = (older + incoming).distinctBy { it.id }
    val locals = existing.filter { it.id.startsWith(LOCAL_ID_PREFIX) && !it.streaming }
        .filter { isPendingLocal(it, server) }
    return HistoryMergePlan(
        messages = (server + locals).distinctBy { it.id },
        olderCount = older.size,
    )
}

private fun withPendingLocals(
    existing: List<ChatMessage>,
    server: List<ChatMessage>,
): List<ChatMessage> {
    val locals = existing.filter { it.id.startsWith(LOCAL_ID_PREFIX) && !it.streaming }
        .filter { isPendingLocal(it, server) }
    return (server + locals).distinctBy { it.id }
}

private fun isPendingLocal(local: ChatMessage, server: List<ChatMessage>): Boolean {
    if (local.role != "user" && local.content.isBlank()) return false
    val matched = server.any { message ->
        message.role == local.role &&
            message.content.trim() == local.content.trim() &&
            (
                local.timestampMs == null || message.timestampMs == null ||
                    message.timestampMs >= local.timestampMs - LOCAL_MATCH_TOLERANCE_MS
                )
    }
    return !matched
}

/** Обновление одного диалога в готовом каталоге без потери метки главного и порядка списка. */
internal fun mergeSessionIntoReady(
    ready: RcSessionsUiState.Ready,
    meta: RcPcSession,
): RcSessionsUiState.Ready {
    if (ready.sessions.none { it.sessionId == meta.sessionId }) return ready
    val sessions = ready.sessions.map { existing ->
        if (existing.sessionId == meta.sessionId) mergeSessionMeta(existing, meta) else existing
    }
    val projects = ready.projects.map { project ->
        if (project.sessions.none { it.sessionId == meta.sessionId }) {
            project
        } else {
            project.copy(
                sessions = project.sessions.map { existing ->
                    if (existing.sessionId == meta.sessionId) {
                        mergeSessionMeta(existing, meta)
                    } else {
                        existing
                    }
                },
            )
        }
    }
    return ready.copy(
        sessions = sortCatalogSessions(sessions),
        projects = projects.map { project ->
            project.copy(sessions = sortCatalogProjectSessions(project.sessions))
        },
    )
}

private fun mergeSessionMeta(existing: RcPcSession, meta: RcPcSession): RcPcSession = meta.copy(
    title = meta.title.ifBlank { existing.title },
    isMain = existing.isMain || meta.isMain,
    projectKey = meta.projectKey ?: existing.projectKey,
    projectName = meta.projectName ?: existing.projectName,
)
