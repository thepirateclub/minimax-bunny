package ru.thepirate.bunny.data

import android.content.Context
import android.os.Looper
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import org.robolectric.Shadows.shadowOf
import java.lang.reflect.Modifier
import java.time.Duration

internal fun clearSyncTestState(context: Context) {
    listOf("bunny_auth", "bunny_rc_check", "bunny_rc_main", "bunny_models").forEach { name ->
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

/**
 * Ставит собранный с фейками контроллер на место процессного экземпляра BunnyController,
 * чтобы MainActivity и BunnyApp получили его через BunnyController.get(context).
 * Поле ищется по типу, а не по имени: переименование приватного поля тест не ломает.
 * Возвращает функцию, которая кладёт обратно прежний экземпляр.
 */
internal fun installProcessBunnyController(controller: BunnyController): () -> Unit {
    val type = BunnyController::class.java
    val field = type.declaredFields.singleOrNull { it.type == type && Modifier.isStatic(it.modifiers) }
        ?: error("BunnyController has no single static field of its own type to replace")
    field.isAccessible = true
    val previous = field.get(null)
    field.set(null, controller)
    return { field.set(null, previous) }
}

internal class FakeCloudApi(
    var agents: List<CloudAgent> = listOf(CloudAgent("bunny", "mavis")),
    var sessionsPage: CloudPage<CloudSession> = CloudPage(emptyList(), null, false),
    var createdSessionId: String = "cloud-session",
    var messagesPage: CloudPage<CloudMessage> = CloudPage(emptyList(), null, false),
) : CloudApi() {
    val createdSessions = mutableListOf<String>()
    val messageCalls = mutableListOf<String?>()
    val sendCalls = mutableListOf<Pair<String, String>>()

    /** Поток отправки в облачный чат: по умолчанию падает, тесты задают свои события. */
    var sendStreamHandler: (String, String) -> Flow<StreamEvent> = { _, _ ->
        flow { throw CloudApiException(500, "unexpected_send", null, "unexpected send") }
    }

    override suspend fun listAgents(accessToken: String): List<CloudAgent> = agents

    override suspend fun listSessions(
        accessToken: String,
        agentName: String,
        cursor: String?,
        limit: Int,
    ): CloudPage<CloudSession> = sessionsPage

    override suspend fun createSession(accessToken: String, agentName: String, model: CloudModel?): String {
        createdSessions += agentName
        return createdSessionId
    }

    override suspend fun listMessages(
        accessToken: String,
        sessionId: String,
        before: String?,
        limit: Int,
    ): CloudPage<CloudMessage> {
        messageCalls += before
        return messagesPage
    }

    override fun sendMessageStream(
        accessToken: String,
        sessionId: String,
        content: String,
        model: CloudModel?,
    ): Flow<StreamEvent> {
        sendCalls += sessionId to content
        return sendStreamHandler(sessionId, content)
    }
}

internal class FakeRcApi : RcApi() {
    data class BindingCall(val accessToken: String, val deviceId: String, val consumerType: String)
    data class MessageCall(val sessionId: String, val before: String?)
    data class SendCall(
        val sessionId: String,
        val content: String,
        val attachments: List<RcSendAttachment> = emptyList(),
    )

    val bindingCalls = mutableListOf<BindingCall>()
    val projectCalls = mutableListOf<Long>()
    val projectSessionCalls = mutableListOf<Pair<String, String?>>()
    val sidebarCalls = mutableListOf<String?>()
    val sessionCalls = mutableListOf<String>()
    val messageCalls = mutableListOf<MessageCall>()
    val fileContentCalls = mutableListOf<String>()
    val sendCalls = mutableListOf<SendCall>()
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
    var fileContentHandler: suspend (String) -> ByteArray? = { null }

    /** Поток отправки в диалог ПК: по умолчанию падает, тесты задают свои события. */
    var sendStreamHandler: (SendCall) -> Flow<StreamEvent> = {
        flow { throw CloudApiException(500, "unexpected_send", null, "unexpected send") }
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

    override suspend fun readFileContent(
        accessToken: String,
        deviceId: String,
        bindingId: Long,
        path: String,
        maxBytes: Long,
    ): ByteArray? {
        fileContentCalls += path
        return fileContentHandler(path)
    }

    override fun sendMessageStream(
        accessToken: String,
        deviceId: String,
        bindingId: Long,
        sessionId: String,
        content: String,
        attachments: List<RcSendAttachment>,
    ): Flow<StreamEvent> {
        sendStreamCalls++
        val call = SendCall(sessionId, content, attachments)
        sendCalls += call
        return sendStreamHandler(call)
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
