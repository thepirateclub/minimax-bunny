package ru.thepirate.bunny.data

import android.content.Context
import android.os.Looper
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import org.robolectric.Shadows.shadowOf
import java.time.Duration

internal fun clearSyncTestState(context: Context) {
    listOf("bunny_auth", "bunny_rc_check", "bunny_rc_main").forEach { name ->
        context.getSharedPreferences(name, Context.MODE_PRIVATE).edit().clear().commit()
    }
}

internal fun idleMainLooper() {
    shadowOf(Looper.getMainLooper()).idle()
}

internal fun advanceMainLooper(seconds: Long) {
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(seconds))
}

internal fun loggedInBunnyController(
    context: Context,
    rcApi: RcApi,
    cloudApi: CloudApi = FakeCloudApi(),
): BunnyController {
    clearSyncTestState(context)
    SessionStore(context).save(
        TokenSet(
            accessToken = "test-access",
            refreshToken = "test-refresh",
            expiresAtMs = System.currentTimeMillis() + 86_400_000L,
            scope = "agent.default",
        ),
    )
    val controller = BunnyController(context.applicationContext, cloudApi, rcApi)
    idleMainLooper()
    return controller
}

internal class FakeCloudApi(
    var agents: List<CloudAgent> = listOf(CloudAgent("bunny", "mavis")),
    var sessionsPage: CloudPage<CloudSession> = CloudPage(emptyList(), null, false),
    var models: List<CloudModel> = emptyList(),
) : CloudApi() {
    override suspend fun listAgents(accessToken: String): List<CloudAgent> = agents

    override suspend fun listSessions(
        accessToken: String,
        agentName: String,
        cursor: String?,
        limit: Int,
    ): CloudPage<CloudSession> = sessionsPage

    override suspend fun listModels(accessToken: String): List<CloudModel> = models
}

internal class FakeRcApi : RcApi() {
    data class BindingCall(val accessToken: String, val deviceId: String, val consumerType: String)
    data class MessageCall(val sessionId: String, val before: String?)

    val bindingCalls = mutableListOf<BindingCall>()
    val projectCalls = mutableListOf<Long>()
    val projectSessionCalls = mutableListOf<Pair<String, String?>>()
    val sidebarCalls = mutableListOf<String?>()
    val sessionCalls = mutableListOf<String>()
    val messageCalls = mutableListOf<MessageCall>()
    var sendStreamCalls = 0
    var resumeStreamCalls = 0
    var deliverRemoteCalls = 0

    var bindingsHandler: suspend (BindingCall) -> List<RcDeviceBinding> = { emptyList() }
    var projectsHandler: suspend (Long) -> RcProjectSessions = {
        RcProjectSessions(emptyList(), emptyList())
    }
    var projectSessionsHandler: suspend (String, String?) -> RcProjectSessionPage = { _, _ ->
        RcProjectSessionPage(emptyList(), emptyList(), null, false)
    }
    var sidebarHandler: suspend (String?) -> CloudPage<RcPcSession> = {
        CloudPage(emptyList(), null, false)
    }
    var sessionHandler: suspend (String) -> RcPcSession? = { null }
    var messagesHandler: suspend (String, String?) -> CloudPage<CloudMessage> = { _, _ ->
        CloudPage(emptyList(), null, false)
    }

    override suspend fun listConsumerBindings(
        accessToken: String,
        deviceId: String,
        consumerType: String,
    ): List<RcDeviceBinding> {
        val call = BindingCall(accessToken, deviceId, consumerType)
        bindingCalls += call
        return bindingsHandler(call)
    }

    override suspend fun listProjects(
        accessToken: String,
        deviceId: String,
        bindingId: Long,
    ): RcProjectSessions {
        projectCalls += bindingId
        return projectsHandler(bindingId)
    }

    override suspend fun listProjectSessions(
        accessToken: String,
        deviceId: String,
        bindingId: Long,
        projectKey: String,
        cursor: String?,
    ): RcProjectSessionPage {
        projectSessionCalls += projectKey to cursor
        return projectSessionsHandler(projectKey, cursor)
    }

    override suspend fun listSessions(
        accessToken: String,
        deviceId: String,
        bindingId: Long,
        cursor: String?,
    ): CloudPage<RcPcSession> {
        sidebarCalls += cursor
        return sidebarHandler(cursor)
    }

    override suspend fun getSession(
        accessToken: String,
        deviceId: String,
        bindingId: Long,
        sessionId: String,
    ): RcPcSession? {
        sessionCalls += sessionId
        return sessionHandler(sessionId)
    }

    override suspend fun listMessages(
        accessToken: String,
        deviceId: String,
        bindingId: Long,
        sessionId: String,
        before: String?,
        limit: Int,
    ): CloudPage<CloudMessage> {
        messageCalls += MessageCall(sessionId, before)
        return messagesHandler(sessionId, before)
    }

    override fun sendMessageStream(
        accessToken: String,
        deviceId: String,
        bindingId: Long,
        sessionId: String,
        content: String,
    ): Flow<StreamEvent> {
        sendStreamCalls++
        return flow { throw CloudApiException(500, "unexpected_send", null, "unexpected send") }
    }

    override fun resumeSessionStream(
        accessToken: String,
        deviceId: String,
        bindingId: Long,
        sessionId: String,
    ): Flow<StreamEvent> {
        resumeStreamCalls++
        return flow { throw CloudApiException(500, "unexpected_resume", null, "unexpected resume") }
    }

    override suspend fun sendRemoteMessage(
        accessToken: String,
        deviceId: String,
        bindingId: Long,
        sessionId: String,
        content: String,
        senderSessionId: String,
        senderDeviceName: String,
    ): RcRemoteMessageResult {
        deliverRemoteCalls++
        throw CloudApiException(500, "unexpected_deliver", null, "unexpected deliver")
    }
}

internal fun cloudMessage(id: String, role: String, text: String, timestampMs: Long) =
    CloudMessage(id, role, timestampMs, text, 1, "", emptyList())

internal fun chatMessage(id: String, role: String, text: String, timestampMs: Long? = null) =
    ChatMessage(
        id = id,
        role = role,
        content = text,
        timestampMs = timestampMs,
        outcome = if (role == "assistant" && text.isNotBlank()) MessageOutcome.DONE else null,
    )
