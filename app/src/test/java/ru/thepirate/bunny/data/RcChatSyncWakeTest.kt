package ru.thepirate.bunny.data

import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RcChatSyncWakeTest {
    private companion object {
        const val KEY = "mvs_main"
        const val SESSION = "mvs_main"
    }

    private class FakeGateway : RcSyncGateway {
        var pageHandler: suspend (String?) -> CloudPage<CloudMessage> = {
            CloudPage(emptyList(), null, false)
        }
        var sessionHandler: suspend () -> RcPcSession? = { null }
        val pageRequests = mutableListOf<String?>()
        var sessionRequests = 0

        override suspend fun fetchPage(sessionId: String, before: String?): CloudPage<CloudMessage> {
            pageRequests += before
            return pageHandler(before)
        }

        override suspend fun fetchSession(sessionId: String): RcPcSession? {
            sessionRequests++
            return sessionHandler()
        }
    }

    private fun cloud(id: String, role: String, text: String, ts: Long) =
        CloudMessage(id, role, ts, text, 1, "", emptyList())

    private fun message(id: String, role: String, text: String, ts: Long) = ChatMessage(
        id = id,
        role = role,
        content = text,
        timestampMs = ts,
        outcome = if (role == "assistant" && text.isNotBlank()) MessageOutcome.DONE else null,
    )

    private fun meta(running: Boolean, updatedAtMs: Long = 100L) = RcPcSession(
        sessionId = KEY,
        title = "Main",
        updatedAtMs = updatedAtMs,
        running = running,
        isMain = true,
        statusType = if (running) 1 else 0,
        statusMessage = if (running) "running" else null,
    )

    private suspend fun awaitUntil(what: String, condition: () -> Boolean) {
        withTimeout(3_000) {
            while (!condition()) delay(5)
        }
    }

    @Test
    fun requestSyncWakesSleepingPollWithoutWaitingForInterval() = runBlocking {
        val gateway = FakeGateway()
        val visibility = VisibilityGate()
        val conversations = mutableMapOf<String, ConversationState>()
        conversations[KEY] = ConversationState(
            sessionId = KEY,
            historyLoaded = true,
            messages = listOf(message("m1", "user", "Old", 1_000L)),
        )
        gateway.pageHandler = {
            CloudPage(listOf(cloud("m1", "user", "Old", 1_000L)), null, false)
        }
        gateway.sessionHandler = { meta(running = true) }
        val sync = RcChatSync(
            scope = this,
            gateway = gateway,
            stateOf = { conversations[it] },
            update = { key, transform ->
                val current = conversations[key] ?: ConversationState()
                conversations[key] = transform(current)
            },
            visibility = visibility,
            pollIntervalMs = 60_000L,
        )
        visibility.enter(KEY)
        sync.onVisible(KEY, SESSION)
        awaitUntil("initial sync completes") {
            gateway.sessionRequests >= 1 && gateway.pageRequests.isNotEmpty()
        }
        val sessionsBefore = gateway.sessionRequests
        gateway.pageHandler = {
            CloudPage(
                listOf(
                    cloud("m1", "user", "Old", 1_000L),
                    cloud("m2", "assistant", "Fresh on request", 2_000L),
                ),
                null,
                false,
            )
        }
        gateway.sessionHandler = { meta(running = false, updatedAtMs = 9_000L) }

        sync.requestSync(KEY, SESSION)

        awaitUntil("requestSync syncs now instead of waiting 60 s") {
            conversations[KEY]?.messages?.any { it.id == "m2" } == true
        }
        assertTrue("requestSync wakes the sleeping poll", gateway.sessionRequests > sessionsBefore)
        assertEquals(9_000L, conversations[KEY]!!.remoteUpdatedAtMs)
        sync.onHidden(KEY)
    }
}
