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

sealed interface RcMainIdState {
    data object Idle : RcMainIdState
    data object Empty : RcMainIdState
    data object Checking : RcMainIdState
    data class Valid(val session: RcPcSession) : RcMainIdState
    data class NotMain(val session: RcPcSession) : RcMainIdState
    data object NotFound : RcMainIdState
    data class Failed(val error: UiError) : RcMainIdState
}

/**
 * Ручной ввод ID главного диалога ПК.
 * Проверяет диалог через GET /session/{id}, сохраняет ID и отдаёт его каталогу,
 * чтобы главный диалог появлялся в списке даже на ПК без ссылок на назначения.
 */
class RcMainDialogController internal constructor(
    context: Context,
    private val owner: BunnyController,
    private val api: RcApi = RcApi(),
) {
    private val appContext = context.applicationContext
    private val store = RcMainDialogStore(appContext)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var job: Job? = null

    var manualMainId by mutableStateOf(store.get())
        private set
    var state by mutableStateOf<RcMainIdState>(RcMainIdState.Idle)
        private set

    fun reset() {
        job?.cancel()
        job = null
        manualMainId = store.get()
        state = RcMainIdState.Idle
    }

    fun check(rawId: String, onValid: (RcPcSession) -> Unit) {
        val id = rawId.trim()
        if (id.isEmpty()) {
            state = RcMainIdState.Empty
            return
        }
        if (owner.authState !is AuthUiState.LoggedIn) {
            state = RcMainIdState.Failed(UiError.AuthRequired)
            return
        }
        job?.cancel()
        state = RcMainIdState.Checking
        job = scope.launch {
            try {
                val binding = currentBinding() ?: throw NotBoundException()
                val meta = owner.authorized { token ->
                    api.getSession(token, RcIdentity.deviceId(appContext), binding, id)
                }
                when {
                    meta == null -> state = RcMainIdState.NotFound
                    !isMainDialog(meta.sessionType, meta.visibility, meta.agentName) ->
                        state = RcMainIdState.NotMain(meta)
                    else -> {
                        store.save(meta.sessionId)
                        manualMainId = meta.sessionId
                        state = RcMainIdState.Valid(meta)
                        onValid(meta.copy(isMain = true))
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: CloudApiException) {
                state = if (e.status == 404) {
                    RcMainIdState.NotFound
                } else {
                    RcMainIdState.Failed(owner.mapError(e))
                }
            } catch (e: Exception) {
                state = RcMainIdState.Failed(owner.mapError(e))
            }
        }
    }

    private fun currentBinding(): Long? {
        val bindings = owner.rc.state.bindings
        return (bindings.firstOrNull { it.online == true } ?: bindings.firstOrNull())?.bindingId
    }
}
