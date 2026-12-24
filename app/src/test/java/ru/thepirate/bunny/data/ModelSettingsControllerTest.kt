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
    private class FakeHost : ModelSettingsHost {
        var loggedIn = true
        var pcMainDialogId: String? = null

        override val authState: AuthUiState
            get() = if (loggedIn) AuthUiState.LoggedIn else AuthUiState.LoggedOut

        override val pairedPcMainDialogId: String?
            get() = pcMainDialogId

        override suspend fun <T> authorized(block: suspend (String) -> T): T = block("token")

        override fun mapError(e: Exception): UiError = toUiError(e)
    }

    private class MemoryStore : ModelSettingsStore {
        val values = mutableMapOf<String, String>()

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

    private val accountM4 = CloudModel("minimax", "MiniMax-M4", "M4", false, null)
    private val accountM3 = CloudModel("minimax", "MiniMax-M3", "M3", false, null)
    private val accountDeepSeek = CloudModel("minimax", "DeepSeek-Flash", "DeepSeek-Flash-1214", false, null)
    private val pcEmber = CloudModel(
        "custom_provider:openrouter",
        "fireworks/ember-1",
        "Ember-1",
        selected = false,
        variant = null,
        origin = ModelOrigin.PC,
        fromPcCatalog = true,
    )

    private fun controller(
        host: FakeHost,
        store: MemoryStore,
        gateway: FakeGateway,
        cloud: suspend (String) -> List<CloudModel>,
    ): ModelSettingsController = ModelSettingsController(
        host = host,
        store = store,
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
        cloudSource = cloud,
        rcModels = gateway,
        deviceId = { "phone-1" },
    )

    private fun ids(models: List<CloudModel>): List<String> =
        models.map { it.providerId + "/" + it.modelId }

    @Test
    fun loadMergesAccountAndPcCustomModelsAndUsesMainDialogSession() {
        val host = FakeHost().apply { pcMainDialogId = "mvs_main" }
        val store = MemoryStore()
        val gateway = FakeGateway().apply {
            bindings = listOf(
                RcDeviceBinding(11L, "PC", "windows", false),
                RcDeviceBinding(22L, "PC", "windows", true),
            )
            pcModels = listOf(
                CloudModel("minimax", "MiniMax-M4", "M4", true, "thinking", ModelOrigin.PC),
                pcEmber,
            )
        }
        val modelController = controller(host, store, gateway) { listOf(accountM4, accountDeepSeek) }
        modelController.load()
        val state = modelController.state
        assertTrue(state.loaded)
        assertFalse(state.loading)
        assertNull(state.error)
        assertNull(state.pcError)
        assertEquals(
            listOf(
                "minimax/MiniMax-M4",
                "minimax/DeepSeek-Flash",
                "minimax/MiniMax-M4",
                "custom_provider:openrouter/fireworks/ember-1",
            ),
            ids(state.models),
        )
        val call = gateway.listCalls.single()
        assertEquals("token", call.token)
        assertEquals("phone-1", call.deviceId)
        assertEquals(22L, call.bindingId)
        assertEquals("mvs_main", call.sessionId)
        assertEquals("minimax/MiniMax-M4", state.assistant?.let { it.providerId + "/" + it.modelId })
        assertEquals("thinking", state.assistant?.variant)
        assertNotNull(store.values["assistant_model"])
    }

    @Test
    fun selectionKeepsProviderNameForSelectedBlockAfterRestart() {
        val host = FakeHost()
        val store = MemoryStore()
        val namedEmber = pcEmber.copy(providerName = "OpenRouter")
        val gateway = FakeGateway().apply { pcModels = listOf(namedEmber) }
        val first = controller(host, store, gateway) { listOf(accountM4) }
        first.load()
        first.select(ModelTarget.TASK, namedEmber)
        assertTrue(store.values["task_model"].orEmpty().contains("provider_name"))
        val reopened = controller(host, store, gateway) { listOf(accountM4) }
        assertEquals("OpenRouter", reopened.selected(ModelTarget.TASK)?.providerName)
    }

    @Test
    fun loadRefreshesCatalogWhenCalledAgain() {
        val host = FakeHost()
        val store = MemoryStore()
        val gateway = FakeGateway()
        var cloud = listOf(accountM4)
        val modelController = controller(host, store, gateway) { cloud }
        modelController.load()
        assertEquals(listOf("minimax/MiniMax-M4"), ids(modelController.state.models))
        cloud = listOf(accountM4, accountM3)
        gateway.pcModels = listOf(pcEmber)
        modelController.load()
        assertEquals(
            listOf(
                "minimax/MiniMax-M4",
                "minimax/MiniMax-M3",
                "custom_provider:openrouter/fireworks/ember-1",
            ),
            ids(modelController.state.models),
        )
    }

    @Test
    fun selectPcModelAppliesToMainDialogOnPc() {
        val host = FakeHost().apply { pcMainDialogId = "mvs_main" }
        val store = MemoryStore()
        val gateway = FakeGateway().apply {
            pcModels = listOf(
                CloudModel("minimax", "MiniMax-M4", "M4", true, "thinking", ModelOrigin.PC),
                pcEmber,
            )
        }
        val modelController = controller(host, store, gateway) { listOf(accountM4) }
        modelController.load()
        modelController.select(ModelTarget.ASSISTANT, pcEmber)
        val call = gateway.selectCalls.single()
        assertEquals("token", call.token)
        assertEquals("phone-1", call.deviceId)
        assertEquals(22L, call.bindingId)
        assertEquals("mvs_main", call.sessionId)
        assertEquals(pcEmber, call.model)
        assertEquals(pcEmber, modelController.state.assistant)
        assertEquals(pcEmber, modelController.selected(ModelTarget.ASSISTANT))
        assertNull(modelController.state.selectError)
        assertFalse(modelController.state.selecting)
        val stored = MemoryStore().also { it.values.putAll(store.values) }
        val restored = controller(host, stored, gateway) { listOf(accountM4) }
        assertEquals(ModelOrigin.PC, restored.state.assistant?.origin)
        assertEquals("fireworks/ember-1", restored.state.assistant?.modelId)
    }

    @Test
    fun selectPcModelFailureKeepsOldSelection() {
        val host = FakeHost().apply { pcMainDialogId = "mvs_main" }
        val store = MemoryStore()
        val gateway = FakeGateway().apply {
            pcModels = listOf(
                CloudModel("minimax", "MiniMax-M4", "M4", true, "thinking", ModelOrigin.PC),
                pcEmber,
            )
        }
        val modelController = controller(host, store, gateway) { listOf(accountM4) }
        modelController.load()
        val oldStored = store.values["assistant_model"]
        gateway.selectError = CloudApiException(409, "DEVICE_OFFLINE", null, "offline")
        modelController.select(ModelTarget.ASSISTANT, pcEmber)
        assertEquals(1, gateway.selectCalls.size)
        assertEquals(
            "minimax/MiniMax-M4",
            modelController.state.assistant?.let { it.providerId + "/" + it.modelId },
        )
        assertEquals(UiError.PcOffline, modelController.state.selectError)
        assertFalse(modelController.state.selecting)
        assertEquals(oldStored, store.values["assistant_model"])

        gateway.selectError = CloudApiException(400, "MODEL_SELECTION_REJECTED", null, "rejected")
        modelController.select(ModelTarget.ASSISTANT, pcEmber)
        assertEquals(UiError.PcModelUnavailable, modelController.state.selectError)
        assertEquals(
            "minimax/MiniMax-M4",
            modelController.state.assistant?.let { it.providerId + "/" + it.modelId },
        )
    }

    @Test
    fun selectPcModelWithoutMainDialogRejectedAndAccountModelStaysLocal() {
        val host = FakeHost()
        val store = MemoryStore()
        val gateway = FakeGateway().apply { pcModels = listOf(pcEmber) }
        val modelController = controller(host, store, gateway) { listOf(accountM4, accountM3) }
        modelController.load()
        modelController.select(ModelTarget.ASSISTANT, pcEmber)
        assertTrue(gateway.selectCalls.isEmpty())
        assertEquals(accountM4, modelController.state.assistant)
        assertEquals(UiError.PcModelUnavailable, modelController.state.selectError)

        modelController.select(ModelTarget.ASSISTANT, accountM3)
        assertTrue(gateway.selectCalls.isEmpty())
        assertEquals(accountM3, modelController.state.assistant)
        assertNull(modelController.state.selectError)
        assertTrue(store.values["assistant_model"].orEmpty().contains("MiniMax-M3"))
    }

    @Test
    fun taskModelSelectionStaysLocal() {
        val host = FakeHost().apply { pcMainDialogId = "mvs_main" }
        val store = MemoryStore()
        val gateway = FakeGateway().apply { pcModels = listOf(pcEmber) }
        val modelController = controller(host, store, gateway) { listOf(accountM4) }
        modelController.load()
        modelController.select(ModelTarget.TASK, pcEmber)
        assertTrue(gateway.selectCalls.isEmpty())
        assertEquals(pcEmber, modelController.state.task)
        assertTrue(store.values["task_model"].orEmpty().contains("fireworks/ember-1"))
    }

    @Test
    fun pcOfflineKeepsAccountModelsAndStoredPcSelection() {
        val host = FakeHost().apply { pcMainDialogId = "mvs_main" }
        val store = MemoryStore()
        val gateway = FakeGateway().apply {
            pcModels = listOf(pcEmber.copy(selected = true))
        }
        val modelController = controller(host, store, gateway) { listOf(accountM4) }
        modelController.load()
        assertEquals(pcEmber.copy(selected = true), modelController.state.assistant)
        gateway.listError = CloudApiException(409, "DEVICE_OFFLINE", null, "offline")
        modelController.load()
        val state = modelController.state
        assertEquals(listOf("minimax/MiniMax-M4"), ids(state.models))
        assertEquals(UiError.PcOffline, state.pcError)
        assertNull(state.error)
        assertEquals(pcEmber.modelId, state.assistant?.modelId)
        assertEquals(ModelOrigin.PC, state.assistant?.origin)
    }

    @Test
    fun notBoundPcReturnsAccountModelsAndReplacesStoredPcModel() {
        val host = FakeHost()
        val store = MemoryStore().apply {
            values["assistant_model"] =
                """{"provider_id":"custom_provider:openrouter","model_id":"fireworks/ember-1","display_name":"Ember-1","origin":"pc"}"""
        }
        val gateway = FakeGateway().apply { bindings = emptyList() }
        val modelController = controller(host, store, gateway) { listOf(accountM4) }
        modelController.load()
        val state = modelController.state
        assertNull(state.pcError)
        assertEquals(listOf("minimax/MiniMax-M4"), ids(state.models))
        assertEquals(accountM4, state.assistant)
        assertTrue(gateway.listCalls.isEmpty())
    }

    @Test
    fun cloudFailureShowsErrorAndKeepsLoadedState() {
        val host = FakeHost()
        val store = MemoryStore()
        val gateway = FakeGateway()
        val modelController = controller(host, store, gateway) {
            throw CloudApiException(500, null, null, "server")
        }
        modelController.load()
        val state = modelController.state
        assertFalse(state.loading)
        assertEquals(UiError.Http(500), state.error)
        assertNull(state.pcError)
    }

    @Test
    fun cloudChatBlocksPcModelAndCanSendWithAccountModel() {
        val host = FakeHost().apply { pcMainDialogId = "mvs_main" }
        val store = MemoryStore()
        val gateway = FakeGateway().apply { pcModels = listOf(pcEmber.copy(selected = true)) }
        val modelController = controller(host, store, gateway) { listOf(accountM4) }
        modelController.load()
        assertEquals(pcEmber.copy(selected = true), modelController.state.assistant)
        host.pcMainDialogId = null
        val states = mutableMapOf<String, ConversationState>()
        var sent: Pair<String, BlockedModelSend>? = null
        val block = CloudSendBlock(
            models = modelController,
            stateOf = { states[it] },
            update = { key, transform ->
                states[key] = transform(states[key] ?: ConversationState())
            },
            send = { key, pending -> sent = key to pending },
        )
        assertTrue(block.block("new", "Привет", null, null, null))
        assertNull(sent)
        assertEquals(pcEmber.copy(selected = true), states["new"]?.blockedModel)
        assertEquals(accountM4, states["new"]?.blockedFallback)
        assertEquals("Привет", states["new"]?.blockedSend?.text)

        block.sendWithAccountModel("new", null)
        assertEquals("new" to BlockedModelSend("Привет", null, null, null), sent)
        assertEquals(accountM4, modelController.state.assistant)
        assertNull(states["new"]?.blockedModel)
        assertFalse(block.block("new", "Ещё", null, null, null))
    }

    @Test
    fun cloudSendAccountSelectionRefusedWhilePcMainActive() {
        val host = FakeHost().apply { pcMainDialogId = "mvs_main" }
        val store = MemoryStore()
        val gateway = FakeGateway().apply { pcModels = listOf(pcEmber.copy(selected = true)) }
        val modelController = controller(host, store, gateway) { listOf(accountM4) }
        modelController.load()
        val ember = modelController.state.assistant
        assertEquals(pcEmber.copy(selected = true), ember)
        val pending = BlockedModelSend("Привет", "mvs_main", null, null)
        val states = mutableMapOf(
            "main" to ConversationState(
                blockedModel = ember,
                blockedFallback = accountM4,
                blockedSend = pending,
            ),
        )
        var sent: Pair<String, BlockedModelSend>? = null
        val block = CloudSendBlock(
            models = modelController,
            stateOf = { states[it] },
            update = { key, transform ->
                states[key] = transform(states[key] ?: ConversationState())
            },
            send = { key, item -> sent = key to item },
        )
        block.sendWithAccountModel("main", null)
        assertNull(sent)
        assertEquals(ember, modelController.state.assistant)
        assertEquals(UiError.ChatModelUnavailable, modelController.state.selectError)
        assertEquals(UiError.ChatModelUnavailable, states["main"]?.sendError)
        assertEquals(pending, states["main"]?.blockedSend)
        assertTrue(gateway.selectCalls.isEmpty())
    }
}
