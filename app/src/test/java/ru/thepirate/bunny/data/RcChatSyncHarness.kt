package ru.thepirate.bunny.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout

internal const val RC_SYNC_TEST_KEY = "mvs_main"
internal const val RC_SYNC_TEST_SESSION = "mvs_main"

/** Шлюз синхронизации для тестов: отдаёт заданные страницы и метаданные сессии. */
internal class FakeGateway : RcSyncGateway {
    var pageHandler: suspend (String?) -> CloudPage<CloudMessage> = {
        CloudPage(emptyList(), null, false)
    }
    var sessionHandler: suspend () -> RcPcSession? = { null }
    val pageRequests = mutableListOf<String?>()
    val sessionIds = mutableListOf<String>()
    var sessionRequests = 0

    override suspend fun fetchPage(sessionId: String, before: String?): CloudPage<CloudMessage> {
        pageRequests += before
        return pageHandler(before)
    }

    override suspend fun fetchSession(sessionId: String): RcPcSession? {
        sessionIds += sessionId
        sessionRequests++
        return sessionHandler()
    }
}

/** Собранный RcChatSync с подменённым шлюзом, видимостью и перепиской. */
internal class Harness(private val pollIntervalMs: Long = 60_000L) {
    val gateway = FakeGateway()
    val visibility = VisibilityGate()
    val conversations = mutableMapOf<String, ConversationState>()
    val metaUpdates = mutableListOf<RcPcSession>()
    lateinit var sync: RcChatSync
    private var scope: CoroutineScope? = null

    fun create(
        parent: CoroutineScope,
        onNeedLoad: (String, String) -> Unit = { _, _ -> },
    ): RcChatSync {
        // Собственный Job: цикл не держит runBlocking, а shutdown() гасит даже незакрытый цикл.
        val own = CoroutineScope(parent.coroutineContext + Job())
        scope = own
        sync = RcChatSync(
            scope = own,
            gateway = gateway,
            stateOf = { conversations[it] },
            update = { key, transform ->
                val current = conversations[key] ?: ConversationState()
                conversations[key] = transform(current)
            },
            visibility = visibility,
            onSessionMeta = { _, meta -> metaUpdates += meta },
            onNeedLoad = onNeedLoad,
            pollIntervalMs = pollIntervalMs,
        )
        return sync
    }

    fun open() {
        visibility.enter(RC_SYNC_TEST_KEY)
        sync.onVisible(RC_SYNC_TEST_KEY, RC_SYNC_TEST_SESSION)
    }

    /** Гасит цикл опроса, в том числе оставшийся без отмены: тест не ждёт pollIntervalMs. */
    fun shutdown() {
        scope?.cancel()
        scope = null
    }
}

internal fun cloud(id: String, role: String, text: String, ts: Long) =
    CloudMessage(id, role, ts, text, 1, "", emptyList())

internal fun message(id: String, role: String, text: String, ts: Long? = null) = ChatMessage(
    id = id,
    role = role,
    content = text,
    timestampMs = ts,
    outcome = if (role == "assistant" && text.isNotBlank()) MessageOutcome.DONE else null,
)

internal fun meta(running: Boolean, updatedAtMs: Long = 100L, type: Int = if (running) 1 else 0) =
    RcPcSession(
        sessionId = RC_SYNC_TEST_KEY,
        title = "Main",
        updatedAtMs = updatedAtMs,
        running = running,
        isMain = true,
        statusType = type,
        statusMessage = if (running) "running" else null,
    )

internal suspend fun awaitUntil(what: String, condition: () -> Boolean) {
    try {
        withTimeout(3_000) {
            while (!condition()) delay(5)
        }
    } catch (_: TimeoutCancellationException) {
        error("waiting too long: $what")
    }
}

internal fun loaded(vararg messages: ChatMessage) = ConversationState(
    sessionId = RC_SYNC_TEST_KEY,
    historyLoaded = true,
    messages = messages.toList(),
)
