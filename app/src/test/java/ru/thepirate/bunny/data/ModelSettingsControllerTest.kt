package ru.thepirate.bunny.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelSettingsControllerTest {
    private class FakeHost(var pcMainDialogId: String? = null) : ModelSettingsHost {
        var loggedIn = true

        override val authState: AuthUiState
            get() = if (loggedIn) AuthUiState.LoggedIn else AuthUiState.LoggedOut

        override val pairedPcMainDialogId: String?
            get() = pcMainDialogId

        override suspend fun <T> authorized(block: suspend (String) -> T): T = block("token")

        override fun mapError(e: Exception): UiError = toUiError(e)
    }

    private class MemoryStore(initial: Map<String, String> = emptyMap()) : ModelSettingsStore {
        val values = mutableMapOf<String, String>().apply { putAll(initial) }

        override fun getString(key: String): String? = values[key]

        override fun putString(key: String, value: String) {
            values[key] = value
        }

        override fun clear() {
            values.clear()
        }
    }

    private class FakeGateway : RcModelsGateway {
        data class ListCall(val token: String, val deviceId: String, val bindingId: Long, val sessionId: String?)
        data class SelectCall(
            val token: String,
            val deviceId: String,
            val bindingId: Long,
            val sessionId: String,
            val model: CloudModel,
        )

        var bindings: List<RcDeviceBinding> = listOf(RcDeviceBinding(22L, "PC", "windows", true))
        var pcModels: List<CloudModel> = emptyList()
        var listError: Exception? = null
        var selectError: Exception? = null
        var bindingsError: Exception? = null
        val listCalls = mutableListOf<ListCall>()
        val selectCalls = mutableListOf<SelectCall>()

        override suspend fun listConsumerBindings(
            accessToken: String,
            deviceId: String,
            consumerType: String,
        ): List<RcDeviceBinding> {
            assertEquals("token", accessToken)
            assertEquals("phone-1", deviceId)
            assertEquals("phone", consumerType)
            bindingsError?.let { throw it }
            return bindings
        }

        override suspend fun listModels(
            accessToken: String,
            deviceId: String,
            bindingId: Long,
            sessionId: String?,
        ): List<CloudModel> {
            listCalls.add(ListCall(accessToken, deviceId, bindingId, sessionId))
            listError?.let { throw it }
            return pcModels
        }

        override suspend fun selectModel(
            accessToken: String,
            deviceId: String,
            bindingId: Long,
            sessionId: String,
            model: CloudModel,
        ) {
            selectCalls.add(SelectCall(accessToken, deviceId, bindingId, sessionId, model))
            selectError?.let { throw it }
        }
    }

    private val m4 = CloudModel(
        providerId = "minimax",
        modelId = "MiniMax-M4",
        displayName = "M4",
        selected = true,
        variant = "thinking",
        origin = ModelOrigin.PC,
        providerName = "MiniMax",
        supportedVariants = listOf("thinking", "none-thinking"),
        thinkingMode = "switchable",
        thinkingDefault = "true",
        effortOptions = listOf("low", "high"),
        defaultEffort = "high",
        thinkingEffort = "low",
    )
    private val ember = CloudModel(
        providerId = "custom_provider:openrouter",
        modelId = "fireworks/ember-1",
        displayName = "Ember-1",
        selected = false,
        variant = "thinking",
        origin = ModelOrigin.PC,
        providerName = "OpenRouter",
        effortOptions = listOf("low", "high"),
        thinkingEffort = "high",
    )
    private val plain = CloudModel(
        providerId = "custom_provider:local",
        modelId = "plain-1",
        displayName = "Plain-1",
        selected = false,
        variant = null,
        origin = ModelOrigin.PC,
    )

    private fun controller(
        host: FakeHost,
        store: MemoryStore,
        gateway: FakeGateway,
    ): ModelSettingsController = ModelSettingsController(
        host = host,
        store = store,
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
        rcModels = gateway,
        deviceId = { "phone-1" },
    )

    private fun ids(models: List<CloudModel>): List<String> =
        models.map { it.providerId + "/" + it.modelId }

    @Test
    fun loadUsesOnlyPcListWithMainDialogSession() {
        val host = FakeHost(pcMainDialogId = "mvs_main")
        val store = MemoryStore()
        val gateway = FakeGateway().apply {
            bindings = listOf(
                RcDeviceBinding(11L, "PC", "windows", false),
                RcDeviceBinding(22L, "PC", "windows", true),
            )
            pcModels = listOf(m4, ember)
        }
        val modelController = controller(host, store, gateway)
        modelController.load()
        val state = modelController.state
        assertTrue(state.loaded)
        assertFalse(state.loading)
        assertNull(state.error)
        assertEquals(listOf("minimax/MiniMax-M4", "custom_provider:openrouter/fireworks/ember-1"), ids(state.models))
        val call = gateway.listCalls.single()
        assertEquals("token", call.token)
        assertEquals("phone-1", call.deviceId)
        assertEquals(22L, call.bindingId)
        assertEquals("mvs_main", call.sessionId)
        assertEquals(m4, state.assistant)
        assertNotNull(store.values["assistant_model"])
        assertFalse("модель задач не подставляется из главной", store.values.containsKey("task_model"))
    }

    @Test
    fun loadWithoutBindingsShowsNotBoundAndKeepsStoredPcSelection() {
        val stored = """{"provider_id":"minimax","model_id":"MiniMax-M4","display_name":"M4","origin":"pc"}"""
        val host = FakeHost()
        val store = MemoryStore(mapOf("assistant_model" to stored))
        val gateway = FakeGateway().apply { bindings = emptyList() }
        val modelController = controller(host, store, gateway)
        modelController.load()
        val state = modelController.state
        assertEquals(UiError.NotBound, state.error)
        assertTrue(state.models.isEmpty())
        assertFalse(state.loaded)
        assertFalse(state.loading)
        assertTrue(gateway.listCalls.isEmpty())
        assertEquals("MiniMax-M4", state.assistant?.modelId)
    }

    @Test
    fun loadFailureClearsListAndShowsErrorInsteadOfSubstitute() {
        val host = FakeHost(pcMainDialogId = "mvs_main")
        val store = MemoryStore()
        val gateway = FakeGateway().apply {
            pcModels = listOf(m4)
        }
        val modelController = controller(host, store, gateway)
        modelController.load()
        assertEquals(listOf("minimax/MiniMax-M4"), ids(modelController.state.models))
        gateway.listError = CloudApiException(409, "DEVICE_OFFLINE", null, "offline")
        gateway.pcModels = emptyList()
        modelController.load()
        val state = modelController.state
        assertEquals(UiError.PcOffline, state.error)
        assertTrue(state.models.isEmpty())
        assertFalse(state.loaded)
        assertEquals(m4, state.assistant)
    }

    @Test
    fun selectAssistantAppliesOnPcAndPersistsFullModel() {
        val host = FakeHost(pcMainDialogId = "mvs_main")
        val store = MemoryStore()
        val gateway = FakeGateway().apply {
            pcModels = listOf(m4, ember)
        }
        val modelController = controller(host, store, gateway)
        modelController.load()
        modelController.select(ModelTarget.ASSISTANT, ember)
        val call = gateway.selectCalls.single()
        assertEquals("token", call.token)
        assertEquals("phone-1", call.deviceId)
        assertEquals(22L, call.bindingId)
        assertEquals("mvs_main", call.sessionId)
        assertEquals(ember, call.model)
        assertEquals(ember, modelController.state.assistant)
        assertEquals(ember, modelController.selected(ModelTarget.ASSISTANT))
        assertNull(modelController.state.selectError)
        assertFalse(modelController.state.selecting)

        val restored = controller(host, store, gateway)
        assertEquals(ember, restored.state.assistant)
        assertEquals("OpenRouter", restored.state.assistant?.providerName)
        assertEquals(listOf("low", "high"), restored.state.assistant?.effortOptions)
        assertEquals("high", restored.state.assistant?.thinkingEffort)
        assertEquals(ModelOrigin.PC, restored.state.assistant?.origin)
    }

    @Test
    fun selectAssistantFailureKeepsOldSelectionAndShowsError() {
        val host = FakeHost(pcMainDialogId = "mvs_main")
        val store = MemoryStore()
        val gateway = FakeGateway().apply {
            pcModels = listOf(m4, ember)
        }
        val modelController = controller(host, store, gateway)
        modelController.load()
        val oldStored = store.values["assistant_model"]

        gateway.selectError = CloudApiException(409, "DEVICE_OFFLINE", null, "offline")
        modelController.select(ModelTarget.ASSISTANT, ember)
        assertEquals(m4, modelController.state.assistant)
        assertEquals(UiError.PcOffline, modelController.state.selectError)
        assertFalse(modelController.state.selecting)
        assertEquals(oldStored, store.values["assistant_model"])

        gateway.selectError = CloudApiException(400, "MODEL_SELECTION_REJECTED", null, "rejected")
        modelController.select(ModelTarget.ASSISTANT, ember)
        assertEquals(m4, modelController.state.assistant)
        assertEquals(UiError.PcModelUnavailable, modelController.state.selectError)
        assertEquals(oldStored, store.values["assistant_model"])
    }

    @Test
    fun selectAssistantWithoutMainDialogShowsHonestErrorAndKeepsSelection() {
        val host = FakeHost(pcMainDialogId = null)
        val store = MemoryStore()
        val gateway = FakeGateway().apply {
            pcModels = listOf(m4, ember)
        }
        val modelController = controller(host, store, gateway)
        modelController.load()
        val oldStored = store.values["assistant_model"]
        modelController.select(ModelTarget.ASSISTANT, ember)
        assertTrue(gateway.selectCalls.isEmpty())
        assertEquals(m4, modelController.state.assistant)
        assertEquals(UiError.PcModelUnavailable, modelController.state.selectError)
        assertEquals(oldStored, store.values["assistant_model"])
    }

    @Test
    fun selectTaskModelShowsHonestErrorAndDoesNotChangeSelection() {
        val taskStored = """{"provider_id":"custom_provider:local","model_id":"plain-1","display_name":"Plain-1","origin":"pc"}"""
        val host = FakeHost(pcMainDialogId = "mvs_main")
        val store = MemoryStore(mapOf("task_model" to taskStored))
        val gateway = FakeGateway().apply {
            pcModels = listOf(m4, ember.copy(selected = false), plain)
        }
        val modelController = controller(host, store, gateway)
        modelController.load()
        assertEquals("plain-1", modelController.state.task?.modelId)
        modelController.select(ModelTarget.TASK, ember)
        assertTrue(gateway.selectCalls.isEmpty())
        assertEquals("plain-1", modelController.state.task?.modelId)
        assertEquals(UiError.PcTaskModelUnavailable, modelController.state.selectError)
        assertEquals(taskStored, store.values["task_model"])
    }

    @Test
    fun selectReasoningAppliesEffortOnPcAndPersistsIt() {
        val host = FakeHost(pcMainDialogId = "mvs_main")
        val store = MemoryStore()
        val gateway = FakeGateway().apply { pcModels = listOf(m4, ember) }
        val modelController = controller(host, store, gateway)
        modelController.load()
        val changed = withEffort(m4, "high")
        modelController.select(ModelTarget.ASSISTANT, changed)
        val call = gateway.selectCalls.single()
        assertEquals("high", call.model.thinkingEffort)
        assertEquals("thinking", call.model.variant)
        assertEquals("high", modelController.state.assistant?.thinkingEffort)
        assertNull(modelController.state.selectError)
        val restored = controller(host, store, gateway)
        assertEquals("high", restored.state.assistant?.thinkingEffort)
        assertEquals(listOf("low", "high"), restored.state.assistant?.effortOptions)
    }

    @Test
    fun selectReasoningTogglesOffOnPc() {
        val host = FakeHost(pcMainDialogId = "mvs_main")
        val store = MemoryStore()
        val toggle = m4.copy(
            modelId = "MiniMax-M3",
            displayName = "M3",
            effortOptions = emptyList(),
            defaultEffort = null,
            thinkingEffort = null,
        )
        val gateway = FakeGateway().apply { pcModels = listOf(toggle) }
        val modelController = controller(host, store, gateway)
        modelController.load()
        val off = withThinking(toggle, on = false)
        modelController.select(ModelTarget.ASSISTANT, off)
        val call = gateway.selectCalls.single()
        assertEquals("none-thinking", call.model.variant)
        assertEquals(false, currentThinkingOn(call.model))
        assertEquals("none-thinking", modelController.state.assistant?.variant)
        val restored = controller(host, store, gateway)
        assertEquals("none-thinking", restored.state.assistant?.variant)
    }

    @Test
    fun oldAccountStoredSelectionIsDropped() {
        val host = FakeHost()
        val store = MemoryStore(
            mapOf("assistant_model" to """{"provider_id":"minimax","model_id":"MiniMax-M4","display_name":"M4"}""")
        )
        val modelController = controller(host, store, FakeGateway())
        assertNull(modelController.state.assistant)
        assertNull(modelController.state.task)
    }
}
