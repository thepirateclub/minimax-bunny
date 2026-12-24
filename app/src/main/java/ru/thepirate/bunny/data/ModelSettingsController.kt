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
import org.json.JSONObject

enum class ModelTarget { ASSISTANT, TASK }

data class ModelSettingsUiState(
    val loading: Boolean = false,
    val loaded: Boolean = false,
    val models: List<CloudModel> = emptyList(),
    val error: UiError? = null,
    val pcError: UiError? = null,
    val assistant: CloudModel? = null,
    val task: CloudModel? = null,
)

/**
 * Выбор моделей Bunny из облачного config аккаунта и каталога моделей ПК.
 * Выбор сохраняется в приватных SharedPreferences и применяется к облачному чату.
 */
class ModelSettingsController internal constructor(
    context: Context,
    private val owner: BunnyController,
    private val api: CloudApi = CloudApi(),
    private val rcApi: RcApi = RcApi(),
) {
    private val appContext = context.applicationContext
    private val prefs = appContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var loadJob: Job? = null

    private val pcSource = PcModelSource(
        deviceId = { RcIdentity.deviceId(appContext) },
        bindings = { token, deviceId ->
            rcApi.listConsumerBindings(token, deviceId, RcController.CONSUMER_TYPE)
        },
        models = { token, deviceId, bindingId ->
            rcApi.listModels(token, deviceId, bindingId)
        },
    )

    private val catalogLoader = ModelCatalogLoader(
        cloudSource = { token -> api.listModels(token) },
        pcSource = { token -> pcSource.load(token) },
    )

    var state by mutableStateOf(
        ModelSettingsUiState(
            assistant = decode(prefs.getString(KEY_ASSISTANT, null)),
            task = decode(prefs.getString(KEY_TASK, null)),
        )
    )
        private set

    fun reset() {
        loadJob?.cancel()
        loadJob = null
        prefs.edit().clear().apply()
        state = ModelSettingsUiState()
    }

    fun ensureLoaded() {
        if (state.loaded || state.loading || state.error != null) return
        if (owner.authState !is AuthUiState.LoggedIn) return
        load()
    }

    fun load() {
        if (owner.authState !is AuthUiState.LoggedIn) return
        loadJob?.cancel()
        state = state.copy(loading = true, error = null, pcError = null)
        loadJob = scope.launch {
            try {
                val result = owner.authorized { token -> catalogLoader.load(token) }
                val pcAvailable = result.pcLoaded && result.pcError == null
                val assistant = resolveModel(
                    state.assistant,
                    result.models,
                    KEY_ASSISTANT,
                    pcAvailable = pcAvailable,
                )
                val task = resolveModel(
                    state.task,
                    result.models,
                    KEY_TASK,
                    fallback = assistant,
                    pcAvailable = pcAvailable,
                )
                state = ModelSettingsUiState(
                    loading = false,
                    loaded = true,
                    models = result.models,
                    error = null,
                    pcError = result.pcError?.let { owner.mapError(it) },
                    assistant = assistant,
                    task = task,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                state = state.copy(loading = false, error = owner.mapError(e), pcError = null)
            }
        }
    }

    fun select(target: ModelTarget, model: CloudModel) {
        when (target) {
            ModelTarget.ASSISTANT -> {
                prefs.edit().putString(KEY_ASSISTANT, encode(model)).apply()
                state = state.copy(assistant = model)
            }

            ModelTarget.TASK -> {
                prefs.edit().putString(KEY_TASK, encode(model)).apply()
                state = state.copy(task = model)
            }
        }
    }

    fun selected(target: ModelTarget): CloudModel? = when (target) {
        ModelTarget.ASSISTANT -> state.assistant
        ModelTarget.TASK -> state.task
    }

    private fun resolveModel(
        stored: CloudModel?,
        models: List<CloudModel>,
        key: String,
        fallback: CloudModel? = null,
        pcAvailable: Boolean = true,
    ): CloudModel? {
        val chosen = resolveModelSelection(stored, models, fallback, pcAvailable)
        if (chosen != null && chosen != stored) {
            prefs.edit().putString(key, encode(chosen)).apply()
        }
        return chosen
    }

    private fun encode(model: CloudModel): String = JSONObject().apply {
        put("provider_id", model.providerId)
        put("model_id", model.modelId)
        put("display_name", model.displayName)
        model.variant?.takeIf { it.isNotBlank() }?.let { put("variant", it) }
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
