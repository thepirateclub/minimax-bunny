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
import org.json.JSONArray
import org.json.JSONObject

enum class ModelTarget { ASSISTANT, TASK }

data class ModelSettingsUiState(
    val loading: Boolean = false,
    val loaded: Boolean = false,
    val models: List<CloudModel> = emptyList(),
    val error: UiError? = null,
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
 * Выбор моделей Bunny из каталога моделей привязанного ПК.
 * Другого источника списка нет: только GET /remote-control/models через шлюз.
 * Выбор assistant применяется к главному диалогу ПК через PUT /remote-control/models/select;
 * если применить модель нельзя, выбор не меняется и показывается честная ошибка.
 */
class ModelSettingsController internal constructor(
    private val host: ModelSettingsHost,
    private val store: ModelSettingsStore,
    private val scope: CoroutineScope,
    private val rcModels: RcModelsGateway,
    private val deviceId: () -> String,
) {
    internal constructor(
        context: Context,
        owner: BunnyController,
        rcApi: RcApi = RcApi(),
    ) : this(
        host = owner.toModelSettingsHost(),
        store = PrefsModelSettingsStore(
            context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        ),
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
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
        state = state.copy(loading = true, error = null, selectError = null)
        loadJob = scope.launch {
            try {
                val pcMainId = host.pairedPcMainDialogId
                val models = host.authorized { token -> loadPcModels(token, pcMainId) }
                val assistant = resolveAssistantSelection(state.assistant, models, pcAvailable = true)
                val task = resolveTaskSelection(state.task, models, pcAvailable = true)
                saveIfChanged(KEY_ASSISTANT, state.assistant, assistant)
                saveIfChanged(KEY_TASK, state.task, task)
                state = ModelSettingsUiState(
                    loading = false,
                    loaded = true,
                    models = models,
                    error = null,
                    assistant = assistant,
                    task = task,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                state = state.copy(
                    loading = false,
                    loaded = false,
                    models = emptyList(),
                    error = host.mapError(e),
                )
            }
        }
    }

    fun select(target: ModelTarget, model: CloudModel) {
        if (state.selecting) return
        when (target) {
            ModelTarget.TASK -> {
                state = state.copy(selectError = UiError.PcTaskModelUnavailable)
            }

            ModelTarget.ASSISTANT -> {
                val sessionId = host.pairedPcMainDialogId
                if (sessionId.isNullOrBlank()) {
                    state = state.copy(selectError = UiError.PcModelUnavailable)
                } else {
                    applyOnPc(target, sessionId, model)
                }
            }
        }
    }

    fun selected(target: ModelTarget): CloudModel? = when (target) {
        ModelTarget.ASSISTANT -> state.assistant
        ModelTarget.TASK -> state.task
    }

    private suspend fun loadPcModels(token: String, sessionId: String?): List<CloudModel> {
        val consumerDevice = deviceId()
        val foundBindings = rcModels.listConsumerBindings(token, consumerDevice, RcController.CONSUMER_TYPE)
        val selectedBinding = foundBindings.firstOrNull { it.online == true } ?: foundBindings.firstOrNull()
            ?: throw NotBoundException()
        return rcModels.listModels(token, consumerDevice, selectedBinding.bindingId, sessionId)
    }

    private fun applyOnPc(target: ModelTarget, sessionId: String, model: CloudModel) {
        selectJob?.cancel()
        state = state.copy(selecting = true, selectError = null)
        selectJob = scope.launch {
            try {
                host.authorized { token -> selectPcModel(token, sessionId, model) }
                state = state.copy(selecting = false, selectError = null)
                applySelection(target, model)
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
        model.variant?.let { put("variant", it) }
        model.providerName?.takeIf { it.isNotBlank() }?.let { put("provider_name", it) }
        if (model.supportedVariants.isNotEmpty()) {
            put("supported_variants", JSONArray(model.supportedVariants))
        }
        if (!model.thinkingMode.isNullOrBlank()) {
            put("thinking_config", JSONObject().apply {
                put("mode", model.thinkingMode)
                model.thinkingDefault?.takeIf { it.isNotBlank() }?.let { put("default_value", it) }
            })
        }
        if (model.effortOptions.isNotEmpty()) {
            put("effort_options", JSONArray(model.effortOptions))
        }
        model.defaultEffort?.takeIf { it.isNotBlank() }?.let { put("default_effort", it) }
        model.thinkingEffort?.takeIf { it.isNotBlank() }?.let { effort ->
            put("thinking", JSONObject().put("effort", effort))
        }
        put("origin", "pc")
    }.toString()

    private fun decode(raw: String?): CloudModel? {
        if (raw.isNullOrBlank()) return null
        return try {
            val json = JSONObject(raw)
            if (json.str("origin") != "pc") return null
            parsePcModelList(JSONObject().put("models", JSONArray().put(json))).firstOrNull()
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
