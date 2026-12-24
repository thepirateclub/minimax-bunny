package ru.thepirate.bunny.data

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.json.JSONObject

enum class ModelTarget { ASSISTANT, TASK }

data class ModelSettingsUiState(
    val loading: Boolean = false,
    val loaded: Boolean = false,
    val models: List<CloudModel> = emptyList(),
    val error: UiError? = null,
    val pcError: UiError? = null,
    val selecting: Boolean = false,
    val selectError: UiError? = null,
    val assistant: CloudModel? = null,
    val task: CloudModel? = null,
)

internal interface ModelSettingsHost {
    val authState: AuthUiState
    val pairedPcMainDialogId: String?
    suspend fun <T> authorized(block: suspend (String) -> T): T
    fun mapError(e: Exception): UiError
}

internal interface ModelSettingsStore {
    fun getString(key: String): String?
    fun putString(key: String, value: String)
    fun clear()
}

private class PrefsModelSettingsStore(private val prefs: SharedPreferences) : ModelSettingsStore {
    override fun getString(key: String): String? = prefs.getString(key, null)

    override fun putString(key: String, value: String) {
        prefs.edit().putString(key, value).apply()
    }

    override fun clear() {
        prefs.edit().clear().apply()
    }
}

/**
 * Выбор моделей Bunny из облачного config аккаунта и каталога моделей ПК.
 * При активном главном диалоге ПК выбор применяется к его сессии на ПК.
 */
class ModelSettingsController internal constructor(
    private val host: ModelSettingsHost,
    private val store: ModelSettingsStore,
    private val scope: CoroutineScope,
    private val cloudSource: suspend (String) -> List<CloudModel>,
    private val rcModels: RcModelsGateway,
    private val deviceId: () -> String,
) {
    internal constructor(
        context: Context,
        owner: BunnyController,
        api: CloudApi = CloudApi(),
        rcApi: RcApi = RcApi(),
    ) : this(
        host = owner.toModelSettingsHost(),
        store = PrefsModelSettingsStore(
            context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        ),
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
        cloudSource = { token ->
            val models = api.listModels(token)
            models
        },
        rcModels = rcApi,
        deviceId = { RcIdentity.deviceId(context.applicationContext) },
    )

    private var loadJob: Job? = null
    private var selectJob: Job? = null

    var state by mutableStateOf(
        ModelSettingsUiState(
            assistant = decode(store.getString(KEY_ASSISTANT)),
            task = decode(store.getString(KEY_TASK)),
        )
    )
        private set

    fun reset() {
        loadJob?.cancel()
        loadJob = null
        selectJob?.cancel()
        selectJob = null
        store.clear()
        state = ModelSettingsUiState()
    }

    fun ensureLoaded() {
        if (state.loaded || state.loading || state.error != null) return
        if (host.authState !is AuthUiState.LoggedIn) return
        load()
    }

    fun load() {
        if (host.authState !is AuthUiState.LoggedIn) return
        loadJob?.cancel()
        state = state.copy(loading = true, error = null, pcError = null, selectError = null)
        loadJob = scope.launch {
            try {
                val pcMainId = host.pairedPcMainDialogId
                val result = host.authorized { token -> loadCatalogs(token, pcMainId) }
                val pcAvailable = result.pcLoaded
                val assistant = resolveAssistantSelection(
                    state.assistant,
                    result.models,
                    pcMainActive = pcMainId != null,
                    pcAvailable = pcAvailable,
                )
                val task = resolveTaskSelection(
                    state.task,
                    result.models,
                    fallback = assistant,
                    pcAvailable = pcAvailable,
                )
                saveIfChanged(KEY_ASSISTANT, state.assistant, assistant)
                saveIfChanged(KEY_TASK, state.task, task)
                state = ModelSettingsUiState(
                    loading = false,
                    loaded = true,
                    models = result.models,
                    error = null,
                    pcError = result.pcError?.let { host.mapError(it) },
                    assistant = assistant,
                    task = task,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                state = state.copy(loading = false, error = host.mapError(e), pcError = null)
            }
        }
    }

    fun select(target: ModelTarget, model: CloudModel) {
        if (state.selecting) return
        when (val plan = planModelSelection(target, model, host.pairedPcMainDialogId)) {
            ModelSelectionPlan.Local -> {
                applySelection(target, model)
                state = state.copy(selectError = null)
            }

            ModelSelectionPlan.PcChatUnavailable -> {
                state = state.copy(selectError = UiError.PcModelUnavailable)
            }

            is ModelSelectionPlan.PcSession -> applyOnPc(target, plan.sessionId, model)
        }
    }

    fun selected(target: ModelTarget): CloudModel? = when (target) {
        ModelTarget.ASSISTANT -> state.assistant
        ModelTarget.TASK -> state.task
    }

    /** Модель аккаунта для явной отправки из облачного чата, когда выбрана модель ПК. */
    fun accountFallbackModel(): CloudModel? = accountSelection(state.models)
        ?: state.models.firstOrNull { it.origin == ModelOrigin.ACCOUNT }

    /** Явная отправка из облачного чата: при активном ПК выбор асинхронный, поэтому отказ. */
    fun selectForCloudSend(model: CloudModel): UiError? {
        val error = UiError.ChatModelUnavailable
        if (host.pairedPcMainDialogId != null || state.selecting || model.origin != ModelOrigin.ACCOUNT) {
            state = state.copy(selectError = error)
            return error
        }
        applySelection(ModelTarget.ASSISTANT, model)
        state = state.copy(selectError = null)
        return null
    }

    private suspend fun loadCatalogs(token: String, pcMainId: String?): ModelCatalogResult {
        val account = cloudSource(token)
        val pc = try {
            loadPcModels(token, pcMainId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return ModelCatalogResult(account, pcLoaded = false, pcError = e)
        }
        return ModelCatalogResult(mergeModelLists(account, pc), pcLoaded = true)
    }

    private suspend fun loadPcModels(token: String, sessionId: String?): List<CloudModel> {
        val consumerDevice = deviceId()
        val foundBindings = rcModels.listConsumerBindings(token, consumerDevice, RcController.CONSUMER_TYPE)
        val selectedBinding = foundBindings.firstOrNull { it.online == true } ?: foundBindings.firstOrNull()
            ?: return emptyList()
        return rcModels.listModels(token, consumerDevice, selectedBinding.bindingId, sessionId)
    }

    private fun applyOnPc(target: ModelTarget, sessionId: String, model: CloudModel) {
        selectJob?.cancel()
        state = state.copy(selecting = true, selectError = null)
        selectJob = scope.launch {
            try {
                host.authorized { token -> selectPcModel(token, sessionId, model) }
                applySelection(target, model)
                state = state.copy(selecting = false, selectError = null)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val error = if (e is CloudApiException && e.upstreamCode?.startsWith("MODEL_SELECTION") == true) {
                    UiError.PcModelUnavailable
                } else {
                    host.mapError(e)
                }
                state = state.copy(selecting = false, selectError = error)
            }
        }
    }

    private suspend fun selectPcModel(token: String, sessionId: String, model: CloudModel) {
        val device = deviceId()
        val bindings = rcModels.listConsumerBindings(token, device, RcController.CONSUMER_TYPE)
        val binding = bindings.firstOrNull { it.online == true } ?: bindings.firstOrNull()
            ?: throw NotBoundException()
        rcModels.selectModel(token, device, binding.bindingId, sessionId, model)
    }

    private fun applySelection(target: ModelTarget, model: CloudModel) {
        when (target) {
            ModelTarget.ASSISTANT -> {
                store.putString(KEY_ASSISTANT, encode(model))
                state = state.copy(assistant = model)
            }

            ModelTarget.TASK -> {
                store.putString(KEY_TASK, encode(model))
                state = state.copy(task = model)
            }
        }
    }

    private fun saveIfChanged(key: String, old: CloudModel?, new: CloudModel?) {
        if (new != null && new != old) store.putString(key, encode(new))
    }

    private fun encode(model: CloudModel): String = JSONObject().apply {
        put("provider_id", model.providerId)
        put("model_id", model.modelId)
        put("display_name", model.displayName)
        model.variant?.takeIf { it.isNotBlank() }?.let { put("variant", it) }
        model.providerName?.takeIf { it.isNotBlank() }?.let { put("provider_name", it) }
        if (model.origin == ModelOrigin.PC) put("origin", "pc")
    }.toString()

    private fun decode(raw: String?): CloudModel? {
        if (raw.isNullOrBlank()) return null
        return try {
            val json = JSONObject(raw)
            val providerId = json.str("provider_id")?.trim().orEmpty()
            val modelId = json.str("model_id")?.trim().orEmpty()
            if (providerId.isEmpty() || modelId.isEmpty()) return null
            val origin = if (json.str("origin") == "pc" || providerId.startsWith("custom_provider:")) {
                ModelOrigin.PC
            } else {
                ModelOrigin.ACCOUNT
            }
            CloudModel(
                providerId = providerId,
                modelId = modelId,
                displayName = json.str("display_name")?.trim().orEmpty().ifEmpty { modelId },
                selected = false,
                variant = json.str("variant")?.trim()?.takeIf { it.isNotEmpty() },
                origin = origin,
                providerName = json.str("provider_name")?.trim()?.takeIf { it.isNotEmpty() },
            )
        } catch (e: Exception) {
            null
        }
    }

    private companion object {
        const val PREFS_NAME = "bunny_models"
        const val KEY_ASSISTANT = "assistant_model"
        const val KEY_TASK = "task_model"
    }
}

private fun BunnyController.toModelSettingsHost(): ModelSettingsHost = object : ModelSettingsHost {
    override val authState: AuthUiState get() = this@toModelSettingsHost.authState
    override val pairedPcMainDialogId: String? get() = this@toModelSettingsHost.pairedPcMainDialogId
    override suspend fun <T> authorized(block: suspend (String) -> T): T =
        this@toModelSettingsHost.authorized(block)

    override fun mapError(e: Exception): UiError = this@toModelSettingsHost.mapError(e)
}
