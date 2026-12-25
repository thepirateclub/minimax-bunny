package ru.thepirate.bunny.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

internal class NotBoundException : Exception("no_pc_binding")

sealed interface RcSessionsUiState {
    data object Idle : RcSessionsUiState
    data object Loading : RcSessionsUiState
    data class Ready(
        val sessions: List<RcPcSession>,
        val nextCursor: String?,
        val hasMore: Boolean,
        val loadingMore: Boolean = false,
        val moreError: UiError? = null,
        val projects: List<RcProject> = emptyList(),
    ) : RcSessionsUiState
    data class Failed(val error: UiError) : RcSessionsUiState
}

/** Список и каталог диалогов ПК: загрузка, догрузка и пометка главного диалога. */
internal class RcSessionsManager(
    context: Context,
    private val owner: BunnyController,
    private val api: RcApi,
) {
    private val appContext = context.applicationContext
    private val catalog = RcSessionCatalog(api)
    private val mainStore = RcMainDialogStore(appContext)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var sessionsJob: Job? = null

    @Volatile
    private var bindingId: Long? = null

    var state by mutableStateOf<RcSessionsUiState>(RcSessionsUiState.Idle)
        private set

    fun reset() {
        sessionsJob?.cancel()
        sessionsJob = null
        state = RcSessionsUiState.Idle
        bindingId = null
    }

    fun sessionTitle(sessionId: String?): String? {
        if (sessionId == null) return null
        val current = state as? RcSessionsUiState.Ready ?: return null
        return current.sessions.firstOrNull { it.sessionId == sessionId }?.title?.takeIf { it.isNotBlank() }
    }

    fun load() {
        if (owner.authState !is AuthUiState.LoggedIn) return
        val previous = state as? RcSessionsUiState.Ready
        sessionsJob?.cancel()
        if (previous == null) state = RcSessionsUiState.Loading
        sessionsJob = scope.launch {
            try {
                val result = owner.authorized { token -> loadCatalog(token) }
                state = RcSessionsUiState.Ready(
                    sessions = result.sessions,
                    nextCursor = null,
                    hasMore = false,
                    projects = result.projects,
                )
                owner.rcCheck.onSessionsLoaded(result.sessions, result.assignerIds)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val error = owner.mapError(e)
                if (previous == null || error == UiError.AuthRequired) {
                    state = RcSessionsUiState.Failed(error)
                }
            }
        }
    }

    /** Обновление каталога без очистки уже показанного списка. */
    fun refreshIfLoaded() {
        val current = state
        if (current is RcSessionsUiState.Ready || current is RcSessionsUiState.Failed) load()
    }

    /** Свежие метаданные одного диалога (статус, время обновления) в готовом каталоге. */
    fun updateSession(meta: RcPcSession) {
        val current = state as? RcSessionsUiState.Ready ?: return
        state = mergeSessionIntoReady(current, meta)
    }

    fun loadMore() {
        val current = state as? RcSessionsUiState.Ready ?: return
        if (current.loadingMore || !current.hasMore || current.nextCursor == null) return
        sessionsJob?.cancel()
        state = current.copy(loadingMore = true, moreError = null)
        sessionsJob = scope.launch {
            try {
                val page = owner.authorized { token -> loadSessionsPage(token, current.nextCursor) }
                val merged = mergeSessionPage(current.sessions, page.items)
                val advanced = merged.advanced
                state = current.copy(
                    sessions = merged.sessions,
                    nextCursor = if (advanced) page.nextCursor else null,
                    hasMore = page.hasMore && advanced,
                    loadingMore = false,
                    moreError = null,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                state = current.copy(loadingMore = false, moreError = owner.mapError(e))
            }
        }
    }

    /** Сохранение проверенного главного диалога: постоянное хранилище и метка в списке. */
    fun adoptMainDialog(meta: RcPcSession) {
        mainStore.save(meta.sessionId)
        val current = state as? RcSessionsUiState.Ready
        if (current == null) {
            load()
            return
        }
        val marked = meta.copy(isMain = true)
        val merged = (current.sessions.filterNot { it.sessionId == marked.sessionId } + marked)
            .map { if (it.sessionId == marked.sessionId) it.copy(isMain = true) else it.copy(isMain = false) }
            .sortedWith(
                compareByDescending<RcPcSession> { it.isMain }
                    .thenByDescending { it.updatedAtMs ?: Long.MIN_VALUE }
                    .thenBy { it.title.lowercase() },
            )
        state = current.copy(sessions = merged)
    }

    private suspend fun loadCatalog(token: String): RcCatalogResult {
        val binding = resolveBinding(token)
        return catalog.load(token, deviceId(), binding, mainStore.get())
    }

    private suspend fun loadSessionsPage(token: String, cursor: String?): CloudPage<RcPcSession> {
        val binding = resolveBinding(token)
        return api.listSessions(token, deviceId(), binding, cursor)
    }

    suspend fun resolveBinding(token: String): Long {
        bindingId?.let { return it }
        val bindings = api.listConsumerBindings(token, deviceId(), RcController.CONSUMER_TYPE)
        val chosen = bindings.firstOrNull { it.online == true } ?: bindings.firstOrNull()
        val id = chosen?.bindingId ?: throw NotBoundException()
        bindingId = id
        return id
    }

    fun deviceId(): String = RcIdentity.deviceId(appContext)
}
