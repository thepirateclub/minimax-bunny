package ru.thepirate.bunny.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatControllerSendBlockTest {
    private class SettingsHost(var pcMainDialogId: String? = null) : ModelSettingsHost {
        override val authState: AuthUiState get() = AuthUiState.LoggedIn
        override val pairedPcMainDialogId: String? get() = pcMainDialogId
        override suspend fun <T> authorized(block: suspend (String) -> T): T = block("token")
        override fun mapError(e: Exception): UiError = toUiError(e)
    }

    private class Store : ModelSettingsStore {
        private val values = mutableMapOf<String, String>()
        override fun getString(key: String): String? = values[key]
        override fun putString(key: String, value: String) {
            values[key] = value
        }
        override fun clear() = values.clear()
    }

    private class SettingsGateway : RcModelsGateway {
        var pcModels: List<CloudModel> = emptyList()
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
        ): List<CloudModel> = pcModels

        override suspend fun selectModel(
            accessToken: String,
            deviceId: String,
            bindingId: Long,
            sessionId: String,
            model: CloudModel,
        ) = Unit
    }

    private class FakeChatHost(override val models: ModelSettingsController) : ChatHost {
        override suspend fun <T> authorized(block: suspend (String) -> T): T = block("token")
        override suspend fun resolveAgent(token: String): String = "bunny"
        override fun mapError(e: Exception): UiError = toUiError(e)
    }

    private class FakeChatNetwork : ChatNetwork {
        data class SendCall(val sessionId: String, val content: String, val model: CloudModel?)
        val createModels = mutableListOf<CloudModel?>()
        val sends = mutableListOf<SendCall>()

        override suspend fun listMessages(
            accessToken: String,
            sessionId: String,
            before: String?,
            limit: Int,
        ): CloudPage<CloudMessage> = CloudPage(emptyList(), null, false)

        override suspend fun createSession(accessToken: String, agentName: String, model: CloudModel?): String {
            createModels.add(model)
            return "session-1"
        }

        override fun sendMessageStream(
            accessToken: String,
            sessionId: String,
            content: String,
            model: CloudModel?,
        ): Flow<StreamEvent> = flow {
            sends.add(SendCall(sessionId, content, model))
            emit(StreamEvent.TextDelta("Ответ", null))
            emit(StreamEvent.Done)
        }
    }

    @Test
    fun realSendPathBlocksPcModelUntilExplicitAccountModelChoice() = runBlocking {
        val accountM4 = CloudModel("minimax", "MiniMax-M4", "M4", false, null)
        val pcEmber = CloudModel(
            "custom_provider:openrouter",
            "fireworks/ember-1",
            "Ember-1",
            selected = false,
            variant = null,
            origin = ModelOrigin.PC,
            fromPcCatalog = true,
        )
        val settingsHost = SettingsHost(pcMainDialogId = "mvs_main")
        val settingsGateway = SettingsGateway().apply { pcModels = listOf(pcEmber.copy(selected = true)) }
        val models = ModelSettingsController(
            host = settingsHost,
            store = Store(),
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
            cloudSource = { listOf(accountM4) },
            rcModels = settingsGateway,
            deviceId = { "phone-1" },
        )
        models.load()
        assertEquals("fireworks/ember-1", models.state.assistant?.modelId)
        settingsHost.pcMainDialogId = null
        val network = FakeChatNetwork()
        val chat = ChatController(
            owner = FakeChatHost(models),
            api = network,
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
        )
        chat.updateDraft("new", "Привет")
        chat.sendMessage("new", null)
        val blocked = chat.conversations["new"]
        assertTrue(network.createModels.isEmpty())
        assertTrue(network.sends.isEmpty())
        assertFalse(blocked?.sending ?: true)
        assertEquals("fireworks/ember-1", blocked?.blockedModel?.modelId)
        assertEquals("Привет", blocked?.blockedSend?.text)

        chat.sendWithAccountModel("new", null)
        assertEquals(1, network.createModels.size)
        assertEquals("MiniMax-M4", network.createModels.single()?.modelId)
        val sent = network.sends.single()
        assertEquals("Привет", sent.content)
        assertEquals("MiniMax-M4", sent.model?.modelId)
        assertEquals(ModelOrigin.ACCOUNT, sent.model?.origin)
        assertEquals(accountM4, models.state.assistant)
        assertNull(chat.conversations["new"]?.blockedModel)
    }
}
