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

data class RcDeviceBinding(
    val bindingId: Long,
    val deviceName: String?,
    val platform: String?,
    val online: Boolean?,
)

data class RcUiState(
    val loading: Boolean = false,
    val confirming: Boolean = false,
    val bindings: List<RcDeviceBinding> = emptyList(),
    val loaded: Boolean = false,
    val error: UiError? = null,
    val pairingError: UiError? = null,
)

/** Тихий повтор загрузки: уже есть успешные данные, экран не переводится в Checking. */
internal fun RcUiState.isQuietBindingsRefresh(): Boolean = loaded && error == null && !loading

/** Начало загрузки привязок: первая загрузка и повтор после ошибки показывают Checking. */
internal fun RcUiState.beginBindingsLoad(): RcUiState =
    if (isQuietBindingsRefresh()) this else copy(loading = true, error = null, pairingError = null)

internal fun RcUiState.bindingsLoadSucceeded(bindings: List<RcDeviceBinding>): RcUiState =
    copy(loading = false, bindings = bindings, error = null, loaded = true)

/** Ошибка тихого обновления сохраняет последний известный статус; первая загрузка даёт Unknown. */
internal fun RcUiState.bindingsLoadFailed(error: UiError, quiet: Boolean): RcUiState =
    if (quiet) copy(loading = false) else copy(loading = false, error = error, loaded = true)

/** Привязка телефона к ПК через Remote Control. */
class RcController internal constructor(
    context: Context,
    private val owner: BunnyController,
    private val api: RcApi = RcApi(),
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var loadJob: Job? = null
    private var confirmJob: Job? = null

    var state by mutableStateOf(RcUiState())
        private set

    fun reset() {
        loadJob?.cancel()
        loadJob = null
        confirmJob?.cancel()
        confirmJob = null
        state = RcUiState()
    }

    /** Однократная загрузка привязок для стартового экрана Bunny. */
    fun ensureBindingsLoaded() {
        if (state.loaded || state.loading || state.confirming) return
        loadBindings()
    }

    fun loadBindings() {
        if (owner.authState !is AuthUiState.LoggedIn) return
        val quiet = state.isQuietBindingsRefresh()
        loadJob?.cancel()
        state = state.beginBindingsLoad()
        loadJob = scope.launch {
            try {
                val deviceId = RcIdentity.deviceId(appContext)
                val bindings = owner.authorized { token ->
                    api.listConsumerBindings(token, deviceId, CONSUMER_TYPE)
                }
                state = state.bindingsLoadSucceeded(bindings)
                owner.rcCheck.onBindings(bindings)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                state = state.bindingsLoadFailed(owner.mapError(e), quiet)
            }
        }
    }

    fun confirmPairing(code: String) {
        val digits = code.filter { it.isDigit() }
        if (digits.length != 4 || state.confirming) return
        if (owner.authState !is AuthUiState.LoggedIn) return
        confirmJob?.cancel()
        state = state.copy(confirming = true, error = null, pairingError = null)
        confirmJob = scope.launch {
            try {
                val deviceId = RcIdentity.deviceId(appContext)
                owner.authorized { token ->
                    api.confirmPairing(
                        accessToken = token,
                        pairingCode = digits,
                        deviceId = deviceId,
                        consumerType = CONSUMER_TYPE,
                        platform = RcIdentity.platform(),
                        deviceName = RcIdentity.deviceName(),
                    )
                }
                state = state.copy(confirming = false, error = null, pairingError = null)
                loadBindings()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                state = state.copy(confirming = false, pairingError = owner.mapError(e))
            }
        }
    }

    companion object {
        const val CONSUMER_TYPE = "phone"
    }
}
