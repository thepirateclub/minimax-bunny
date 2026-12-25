package ru.thepirate.bunny.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Сценарии выбора модели ассистента на реальном пути загрузки каталога ПК.
 * Источник списка один: GET /remote-control/models. Выбор с ПК - истина, сохранённая
 * модель задач не подменяется моделью главного диалога.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ModelSelectionScenariosTest {
    private class Host(var pcMainDialogId: String? = "mvs_main") : ModelSettingsHost {
        override val authState: AuthUiState get() = AuthUiState.LoggedIn
        override val pairedPcMainDialogId: String? get() = pcMainDialogId
        override suspend fun <T> authorized(block: suspend (String) -> T): T = block("token")
        override fun mapError(e: Exception): UiError = toUiError(e)
    }

    private class Gateway(
        var pcModels: List<CloudModel>,
        var failure: Exception? = null,
    ) : RcModelsGateway {
        override suspend fun listConsumerBindings(
            accessToken: String,
            deviceId: String,
            consumerType: String,
        ): List<RcDeviceBinding> = listOf(RcDeviceBinding(22L, "PC", "windows", true))

        override suspend fun listModels(
            accessToken: String,
            deviceId: String,
            bindingId: Long,
            sessionId: String?,
        ): List<CloudModel> {
            failure?.let { throw it }
            return pcModels
        }

        override suspend fun selectModel(
            accessToken: String,
            deviceId: String,
            bindingId: Long,
            sessionId: String,
            model: CloudModel,
        ) = Unit
    }

    private class PrefsStore(private val prefs: SharedPreferences) : ModelSettingsStore {
        override fun getString(key: String): String? = prefs.getString(key, null)

        override fun putString(key: String, value: String) {
            prefs.edit().putString(key, value).apply()
        }

        override fun clear() {
            prefs.edit().clear().apply()
        }
    }

    private fun realPrefs(): SharedPreferences = RuntimeEnvironment.getApplication()
        .getSharedPreferences("bunny_models", Context.MODE_PRIVATE)
        .also { it.edit().clear().commit() }

    private fun pc(
        modelId: String,
        selected: Boolean = false,
        variant: String? = null,
        providerId: String = "minimax",
        providerName: String? = "MiniMax",
        effortOptions: List<String> = emptyList(),
        thinkingEffort: String? = null,
    ) = CloudModel(
        providerId = providerId,
        modelId = modelId,
        displayName = modelId,
        selected = selected,
        variant = variant,
        origin = ModelOrigin.PC,
        providerName = providerName,
        supportedVariants = if (variant == null) emptyList() else listOf("thinking", "none-thinking"),
        effortOptions = effortOptions,
        thinkingEffort = thinkingEffort,
    )

    private fun onRealPrefs(
        prefs: SharedPreferences,
        gateway: Gateway,
        host: Host = Host(),
    ): ModelSettingsController = ModelSettingsController(
        host = host,
        store = PrefsStore(prefs),
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
        rcModels = gateway,
        deviceId = { "phone-1" },
    )

    @Test
    fun pcSelectedEntryWinsAndKeepsVariantAndEffortFields() {
        val prefs = realPrefs()
        val catalog = listOf(
            pc("M3", variant = "none-thinking", effortOptions = listOf("low", "high")),
            pc("M3", selected = true, variant = "thinking", effortOptions = listOf("low", "high"), thinkingEffort = "high"),
        )
        val controller = onRealPrefs(prefs, Gateway(catalog)).also { it.load() }
        assertEquals("M3", controller.state.assistant?.modelId)
        assertEquals("thinking", controller.state.assistant?.variant)
        assertEquals("high", controller.state.assistant?.thinkingEffort)
        assertEquals(listOf("low", "high"), controller.state.assistant?.effortOptions)
        assertEquals(catalog, controller.state.models)
    }

    @Test
    fun selectedReasoningToggleSurvivesRestartThroughRealStorage() {
        val prefs = realPrefs()
        val catalog = listOf(
            pc("M3", selected = true, variant = "thinking", effortOptions = listOf("low")),
        )
        val first = onRealPrefs(prefs, Gateway(catalog)).also { it.load() }
        first.select(ModelTarget.ASSISTANT, withThinking(first.state.assistant!!, on = false))
        assertEquals("none-thinking", first.state.assistant?.variant)

        val restored = onRealPrefs(prefs, Gateway(catalog))
        assertEquals("M3", restored.state.assistant?.modelId)
        assertEquals("none-thinking", restored.state.assistant?.variant)
        assertEquals(listOf("thinking", "none-thinking"), restored.state.assistant?.supportedVariants)
    }

    @Test
    fun storedTaskModelStaysSelectedWhenCatalogMarksAnother() {
        val prefs = realPrefs()
        val catalog = listOf(pc("M4", selected = true), pc("M3"))
        val first = onRealPrefs(prefs, Gateway(catalog)).also { it.load() }
        prefs.edit().putString(
            "task_model",
            """{"provider_id":"minimax","model_id":"M3","display_name":"M3","origin":"pc"}""",
        ).commit()
        val reloaded = onRealPrefs(prefs, Gateway(catalog)).also { it.load() }
        assertEquals("M4", reloaded.state.assistant?.modelId)
        assertEquals("M3", reloaded.state.task?.modelId)
    }

    @Test
    fun taskWithoutStoredModelStaysNullEvenWithPcSelection() {
        val prefs = realPrefs()
        val controller = onRealPrefs(prefs, Gateway(listOf(pc("M4", selected = true)))).also { it.load() }
        assertEquals("M4", controller.state.assistant?.modelId)
        assertNull(controller.state.task)
    }

    @Test
    fun failedPcListKeepsStoredPcSelectionButClearsList() {
        val prefs = realPrefs()
        prefs.edit().putString(
            "assistant_model",
            """{"provider_id":"minimax","model_id":"M3","display_name":"M3","origin":"pc"}""",
        ).commit()
        val gateway = Gateway(listOf(pc("M4", selected = true)))
        val controller = onRealPrefs(prefs, gateway).also { it.load() }
        assertEquals("M4", controller.state.assistant?.modelId)
        gateway.failure = CloudApiException(409, "DEVICE_OFFLINE", null, "offline")
        controller.load()
        assertEquals(UiError.PcOffline, controller.state.error)
        assertEquals("M4", controller.state.assistant?.modelId)
        assertEquals(emptyList<CloudModel>(), controller.state.models)
    }
}
