package ru.thepirate.bunny.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

internal const val SYNC_POLL_INTERVAL_MS = 5_000L

/** Чтение состояния диалога ПК для синхронизации: история постранично и метаданные сессии. */
internal interface RcSyncGateway {
    suspend fun fetchPage(sessionId: String, before: String?): CloudPage<CloudMessage>

    suspend fun fetchSession(sessionId: String): RcPcSession?
}

/**
 * Синхронизация открытого диалога ПК: сразу при открытии и возврате в приложение,
 * затем опросом, пока диалог видим и приложение на переднем плане. Скрытый диалог
 * не опрашивается; фоновых сервисов нет.
 */
internal class RcChatSync(
    private val scope: CoroutineScope,
    private val gateway: RcSyncGateway,
    private val stateOf: (String) -> ConversationState?,
    private val update: (String, (ConversationState) -> ConversationState) -> Unit,
    private val visibility: VisibilityGate,
    private val onSessionMeta: (String, RcPcSession) -> Unit = { _, _ -> },
    private val onNeedLoad: (String, String) -> Unit = { _, _ -> },
    private val pollIntervalMs: Long = SYNC_POLL_INTERVAL_MS,
    private val maxGapPages: Int = SYNC_MAX_GAP_PAGES,
) {
    private var visibleKey: String? = null
    private var visibleSessionId: String? = null
    private var paused = false
    private var loopJob: Job? = null

    fun reset() {
        loopJob?.cancel()
        loopJob = null
        visibleKey = null
        visibleSessionId = null
        paused = false
    }

    /** Экран диалога открыт: сразу подтягиваем пропущенное и запускаем опрос. */
    fun onVisible(key: String, sessionId: String) {
        visibleKey = key
        visibleSessionId = sessionId.ifBlank { key }
        if (!paused) restartLoop()
    }

    /** Повторная проверка при уже открытом экране (например, после загрузки истории). */
    fun requestSync(key: String, sessionId: String) {
        if (visibleKey != key) return
        if (sessionId.isNotBlank()) visibleSessionId = sessionId
        if (paused || !visibility.isVisible(key)) return
        if (loopJob?.isActive == true) return
        restartLoop()
    }

    fun onHidden(key: String) {
        if (visibleKey != key) return
        visibleKey = null
        visibleSessionId = null
        loopJob?.cancel()
        loopJob = null
    }

    /** Приложение ушло в фон: опрос останавливается до возврата. */
    fun pause() {
        paused = true
        loopJob?.cancel()
        loopJob = null
    }

    /** Приложение вернулось на передний план: немедленная синхронизация и новый цикл опроса. */
    fun resume() {
        paused = false
        val key = visibleKey ?: return
        if (!visibility.isVisible(key)) return
        restartLoop()
    }

    private fun restartLoop() {
        loopJob?.cancel()
        val key = visibleKey ?: return
        val sessionId = visibleSessionId ?: key
        loopJob = scope.launch {
            try {
                syncOnce(key, sessionId, allowLoad = true)
                while (isActive && !paused && visibleKey == key) {
                    delay(pollIntervalMs)
                    if (!isActive || paused || visibleKey != key) break
                    syncOnce(key, sessionId)
                }
            } catch (e: CancellationException) {
                throw e
            }
        }
    }

    internal suspend fun syncOnce(key: String, sessionId: String, allowLoad: Boolean = false) {
        if (paused || visibleKey != key || !visibility.isVisible(key)) return
        val before = stateOf(key)
        if (before?.sending == true) return
        try {
            val meta = try {
                gateway.fetchSession(sessionId)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            if (meta != null && visibleKey == key && !paused) {
                onSessionMeta(key, meta)
                update(key) { current ->
                    if (current.sessionId != null && current.sessionId != meta.sessionId) {
                        current
                    } else {
                        current.copy(
                            remoteRunning = meta.running,
                            remoteStatusType = meta.statusType,
                            remoteStatusMessage = meta.statusMessage,
                            remoteUpdatedAtMs = meta.updatedAtMs,
                        )
                    }
                }
            }
            val current = stateOf(key)
            if (current == null || !current.historyLoaded) {
                if (allowLoad && current?.loadingHistory != true && current?.sending != true) {
                    onNeedLoad(key, sessionId)
                }
                return
            }
            if (current.loadingHistory || current.sending) return
            val synced = fetchMissingHistory(
                current = current.messages,
                fetchPage = { beforeCursor -> gateway.fetchPage(sessionId, beforeCursor) },
                maxPages = maxGapPages,
            )
            if (paused || visibleKey != key || !visibility.isVisible(key)) return
            update(key) { latest ->
                if (latest.sending || latest.loadingHistory) {
                    latest
                } else {
                    mergeSyncedHistory(latest, sessionId, synced)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Фоновая синхронизация не ломает экран: следующий тик повторит запрос.
        }
    }
}
