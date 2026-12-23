package ru.thepirate.bunny.data

/**
 * Полный каталог диалогов привязанного ПК.
 * Основной источник - /remote-control/projects: он отдаёт все диалоги, включая скрытый из
 * sidebar главный диалог, который обнаруживается по assignment.assigner_session_id и
 * проверяется через /session/{id} по session_type == 1.
 */
internal class RcSessionCatalog(private val api: RcApi) {
    suspend fun load(accessToken: String, deviceId: String, bindingId: Long): List<RcPcSession> {
        val sessions = try {
            loadFromProjects(accessToken, deviceId, bindingId)
        } catch (e: CloudApiException) {
            if (e.status != 404 && e.status != 501) throw e
            loadFromSidebar(accessToken, deviceId, bindingId)
        }
        return sort(sessions)
    }

    private suspend fun loadFromProjects(
        accessToken: String,
        deviceId: String,
        bindingId: Long,
    ): List<RcPcSession> {
        val page = api.listProjects(accessToken, deviceId, bindingId)
        val seen = LinkedHashMap<String, RcPcSession>()
        page.sessions.forEach { seen.putIfAbsent(it.sessionId, it) }
        for (assigner in page.assignerIds) {
            if (seen.containsKey(assigner)) continue
            val meta = try {
                api.getSession(accessToken, deviceId, bindingId, assigner)
            } catch (e: CloudApiException) {
                if (e.status == 404) null else throw e
            }
            if (meta != null && meta.isMain) seen[assigner] = meta
        }
        return seen.values.toList()
    }

    private suspend fun loadFromSidebar(
        accessToken: String,
        deviceId: String,
        bindingId: Long,
    ): List<RcPcSession> {
        val result = LinkedHashMap<String, RcPcSession>()
        var cursor: String? = null
        var pages = 0
        while (pages < MAX_FALLBACK_PAGES) {
            pages++
            val page = api.listSessions(accessToken, deviceId, bindingId, cursor)
            page.items.forEach { result.putIfAbsent(it.sessionId, it) }
            val next = page.nextCursor
            if (!page.hasMore || next.isNullOrBlank() || next == cursor) break
            cursor = next
        }
        return result.values.toList()
    }

    private fun sort(sessions: List<RcPcSession>): List<RcPcSession> =
        sessions.sortedWith(
            compareByDescending<RcPcSession> { it.isMain }
                .thenByDescending { it.updatedAtMs ?: Long.MIN_VALUE }
                .thenBy { it.title.lowercase() },
        )

    private companion object {
        const val MAX_FALLBACK_PAGES = 5
    }
}
