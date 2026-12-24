package ru.thepirate.bunny.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow

/** Зависимости облачного чата, подменяемые в тестах. */
internal interface ChatHost {
    val models: ModelSettingsController
    suspend fun <T> authorized(block: suspend (String) -> T): T
    suspend fun resolveAgent(token: String): String
    fun mapError(e: Exception): UiError
}

internal interface ChatNetwork {
    suspend fun listMessages(
        accessToken: String,
        sessionId: String,
        before: String?,
        limit: Int,
    ): CloudPage<CloudMessage>

    suspend fun createSession(accessToken: String, agentName: String, model: CloudModel?): String

    fun sendMessageStream(
        accessToken: String,
        sessionId: String,
        content: String,
        model: CloudModel?,
    ): Flow<StreamEvent>
}

private class CloudApiChatNetwork(private val api: CloudApi) : ChatNetwork {
    override suspend fun listMessages(
        accessToken: String,
        sessionId: String,
        before: String?,
        limit: Int,
    ): CloudPage<CloudMessage> = api.listMessages(accessToken, sessionId, before, limit)

    override suspend fun createSession(accessToken: String, agentName: String, model: CloudModel?): String =
        api.createSession(accessToken, agentName, model)

    override fun sendMessageStream(
        accessToken: String,
        sessionId: String,
        content: String,
        model: CloudModel?,
    ): Flow<StreamEvent> = api.sendMessageStream(accessToken, sessionId, content, model)
}

private fun BunnyController.toChatHost(): ChatHost = object : ChatHost {
    override val models: ModelSettingsController get() = this@toChatHost.models
    override suspend fun <T> authorized(block: suspend (String) -> T): T = this@toChatHost.authorized(block)
    override suspend fun resolveAgent(token: String): String = this@toChatHost.resolveAgent(token)
    override fun mapError(e: Exception): UiError = this@toChatHost.mapError(e)
}

internal fun chatController(owner: BunnyController, api: CloudApi): ChatController = ChatController(
    owner = owner.toChatHost(),
    api = CloudApiChatNetwork(api),
    scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
)
