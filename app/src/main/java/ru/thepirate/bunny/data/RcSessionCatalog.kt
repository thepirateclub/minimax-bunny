package ru.thepirate.bunny.data

import kotlinx.coroutines.CancellationException

/** Итог загрузки каталога: диалоги ПК и ID из ссылок на назначения задач. */
internal data class RcCatalogResult(
    val sessions: List<RcPcSession>,
    val assignerIds: List<String>,
)

/**
 * Полный каталог диалогов привязанного ПК.
 * Основной источник - /remote-control/projects с догрузкой страниц каждого проекта через
 * /remote-control/project/sessions (пока has_more не станет false).
 * Главный диалог отмечается по строгим признакам (session_type == 1, agent_name == bunny,
 * visibility == hidden). Если под правило подходит больше одного диалога, метка не ставится
 * никому. Сохранённый ранее проверенный ID имеет приоритет.
 */
internal class RcSessionCatalog(private val api: RcApi) {
    suspend fun load(
        accessToken: String,
        deviceId: String,
        bindingId: Long,
        storedMainId: String?,
    ): RcCatalogResult {
        val loaded = try {
            loadFromProjects(accessToken, deviceId, bindingId)
        } catch (e: CloudApiException) {
            if (e.status != 404 && e.status != 501) throw e
            loadFromSidebar(accessToken, deviceId, bindingId)
        }
        val map = LinkedHashMap<String, RcPcSession>()
        loaded.sessions.forEach { map.putIfAbsent(it.sessionId, it) }
        val storedApplied = applyStoredMain(accessToken, deviceId, bindingId, map, storedMainId)
        if (!storedApplied) clearAmbiguousMain(map)
        return RcCatalogResult(sort(map.values.toList()), loaded.assignerIds)
    }

    private suspend fun loadFromProjects(
        accessToken: String,
        deviceId: String,
        bindingId: Long,
    ): RcCatalogResult {
        val page = api.listProjects(accessToken, deviceId, bindingId)
        val seen = LinkedHashMap<String, RcPcSession>()
        page.sessions.forEach { seen.putIfAbsent(it.sessionId, it) }
        val assigners = LinkedHashSet<String>(page.assignerIds)
        for (project in page.projects) {
            var cursor = project.nextSessionCursor
            val visited = HashSet<String>()
            var pages = 0
            while (project.hasMoreSessions && !cursor.isNullOrBlank() && pages < MAX_PROJECT_PAGES) {
                if (!visited.add(cursor)) break
                pages++
                val next = try {
                    api.listProjectSessions(accessToken, deviceId, bindingId, project.projectKey, cursor)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: CloudApiException) {
                    if (e.status == 401) throw e
                    break
                } catch (e: Exception) {
                    break
                }
                next.sessions.forEach { seen.putIfAbsent(it.sessionId, it) }
                assigners.addAll(next.assignerIds)
                if (!next.hasMore || next.nextCursor.isNullOrBlank()) break
                cursor = next.nextCursor
            }
        }
        for (assigner in assigners) {
            if (seen.containsKey(assigner)) continue
            val meta = fetchSessionSafe(accessToken, deviceId, bindingId, assigner) ?: continue
            if (meta.isMain) seen[assigner] = meta
        }
        return RcCatalogResult(seen.values.toList(), assigners.toList())
    }

    private suspend fun loadFromSidebar(
        accessToken: String,
        deviceId: String,
        bindingId: Long,
    ): RcCatalogResult {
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
        return RcCatalogResult(result.values.toList(), emptyList())
    }

    /** Ошибка проверки одного кандидата не должна ломать весь список. */
    private suspend fun fetchSessionSafe(
        accessToken: String,
        deviceId: String,
        bindingId: Long,
        sessionId: String,
    ): RcPcSession? = try {
        api.getSession(accessToken, deviceId, bindingId, sessionId)
    } catch (e: CancellationException) {
        throw e
    } catch (e: CloudApiException) {
        if (e.status == 401) throw e
        null
    } catch (e: Exception) {
        null
    }

    /** Сохранённый ID главного диалога: проверяем, что он существует и подходит под строгие признаки. */
    private suspend fun applyStoredMain(
        accessToken: String,
        deviceId: String,
        bindingId: Long,
        sessions: LinkedHashMap<String, RcPcSession>,
        storedMainId: String?,
    ): Boolean {
        val stored = storedMainId?.trim()?.takeIf { it.isNotEmpty() } ?: return false
        val meta = sessions[stored]?.takeIf { it.isMain }
            ?: fetchSessionSafe(accessToken, deviceId, bindingId, stored)
        if (meta == null || !meta.isMain) return false
        val id = meta.sessionId
        if (stored != id) sessions.remove(stored)
        sessions[id] = meta.copy(isMain = true)
        for (key in sessions.keys.toList()) {
            if (key != id) sessions[key] = sessions[key]!!.copy(isMain = false)
        }
        return true
    }

    /** Автоматическая метка ставится, только если строгий кандидат ровно один. */
    private fun clearAmbiguousMain(sessions: LinkedHashMap<String, RcPcSession>) {
        val strictIds = sessions.values.filter { it.isMain }.map { it.sessionId }
        if (strictIds.size == 1) return
        strictIds.forEach { id ->
            sessions[id]?.let { sessions[id] = it.copy(isMain = false) }
        }
    }

    private fun sort(sessions: List<RcPcSession>): List<RcPcSession> =
        sessions.sortedWith(
            compareByDescending<RcPcSession> { it.isMain }
                .thenByDescending { it.updatedAtMs ?: Long.MIN_VALUE }
                .thenBy { it.title.lowercase() },
        )

    private companion object {
        const val MAX_FALLBACK_PAGES = 5
        const val MAX_PROJECT_PAGES = 50
    }
}
