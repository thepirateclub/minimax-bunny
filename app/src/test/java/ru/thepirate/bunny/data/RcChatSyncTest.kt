package ru.thepirate.bunny.data

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RcChatSyncTest {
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

    private class Harness(private val pollIntervalMs: Long = 60_000L) {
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
            visibility.enter(KEY)
            sync.onVisible(KEY, SESSION)
        }

        /** Гасит цикл опроса, в том числе оставшийся без отмены: тест не ждёт pollIntervalMs. */
        fun shutdown() {
            scope?.cancel()
            scope = null
        }
    }

    private val started = mutableListOf<Harness>()

    private fun harness(pollIntervalMs: Long = 60_000L): Harness =
        Harness(pollIntervalMs).also { started += it }

    @After
    fun stopLoops() {
        started.forEach { it.shutdown() }
        started.clear()
    }

    private fun cloud(id: String, role: String, text: String, ts: Long) =
        CloudMessage(id, role, ts, text, 1, "", emptyList())

    private fun message(id: String, role: String, text: String, ts: Long? = null) = ChatMessage(
        id = id,
        role = role,
        content = text,
        timestampMs = ts,
        outcome = if (role == "assistant" && text.isNotBlank()) MessageOutcome.DONE else null,
    )

    private fun meta(running: Boolean, updatedAtMs: Long = 100L, type: Int = if (running) 1 else 0) =
        RcPcSession(
            sessionId = KEY,
            title = "Main",
            updatedAtMs = updatedAtMs,
            running = running,
            isMain = true,
            statusType = type,
            statusMessage = if (running) "running" else null,
        )

    private suspend fun awaitUntil(what: String, condition: () -> Boolean) {
        try {
            withTimeout(3_000) {
                while (!condition()) delay(5)
            }
        } catch (_: TimeoutCancellationException) {
            error("waiting too long: $what")
        }
    }

    private fun loaded(vararg messages: ChatMessage) = ConversationState(
        sessionId = KEY,
        historyLoaded = true,
        messages = messages.toList(),
    )

    @Test
    fun visibleSyncLoadsNewMessagesAndDialogStatus() = runBlocking {
        val h = harness()
        h.conversations[KEY] = loaded(
            message("u1", "user", "Old question", 1_000L),
            message("a1", "assistant", "Old answer", 2_000L),
        )
        h.gateway.pageHandler = {
            CloudPage(
                listOf(
                    cloud("u1", "user", "Old question", 1_000L),
                    cloud("a1", "assistant", "Old answer", 2_000L),
                    cloud("u2", "user", "New question", 3_000L),
                    cloud("a2", "assistant", "New answer", 4_000L),
                ),
                null,
                false,
            )
        }
        h.gateway.sessionHandler = { meta(running = true, updatedAtMs = 5_000L) }
        h.create(this)
        h.open()
        awaitUntil("new messages arrive on open") {
            h.conversations[KEY]?.messages?.any { it.id == "a2" } == true
        }
        val state = h.conversations[KEY]!!
        assertEquals(listOf("u1", "a1", "u2", "a2"), state.messages.map { it.id })
        assertTrue(state.historyLoaded)
        assertTrue("dialog status is refreshed on open", state.remoteRunning)
        assertEquals(1, state.remoteStatusType)
        assertEquals("running", state.remoteStatusMessage)
        assertEquals(5_000L, state.remoteUpdatedAtMs)
        assertEquals(1, h.metaUpdates.size)
        assertTrue(h.metaUpdates.single().running)
        h.sync.onHidden(KEY)
    }

    @Test
    fun returnFromBackgroundSyncsImmediatelyAndPollsNothingWhilePaused() = runBlocking {
        val h = harness(pollIntervalMs = 20L)
        h.conversations[KEY] = loaded(message("m1", "user", "Old", 1_000L))
        h.gateway.pageHandler = {
            CloudPage(listOf(cloud("m1", "user", "Old", 1_000L)), null, false)
        }
        h.gateway.sessionHandler = { meta(running = true) }
        h.create(this)
        h.open()
        awaitUntil("initial sync completes") {
            h.gateway.sessionRequests >= 1 && h.gateway.pageRequests.isNotEmpty()
        }
        h.sync.pause()
        delay(25)
        val whilePaused = h.gateway.sessionRequests
        val pagesWhilePaused = h.gateway.pageRequests.size
        h.gateway.pageHandler = {
            CloudPage(
                listOf(
                    cloud("m1", "user", "Old", 1_000L),
                    cloud("m2", "user", "Missed", 2_000L),
                    cloud("m3", "assistant", "Missed answer", 3_000L),
                ),
                null,
                false,
            )
        }
        h.gateway.sessionHandler = { meta(running = false, updatedAtMs = 7_000L) }
        delay(100)
        assertEquals("paused app does not poll across intervals", whilePaused, h.gateway.sessionRequests)
        assertEquals("paused app does not fetch history", pagesWhilePaused, h.gateway.pageRequests.size)
        h.sync.resume()
        awaitUntil("resume loads missed messages") {
            h.conversations[KEY]?.messages?.any { it.id == "m3" } == true
        }
        val state = h.conversations[KEY]!!
        assertEquals(listOf("m1", "m2", "m3"), state.messages.map { it.id })
        assertFalse(state.remoteRunning)
        assertEquals(7_000L, state.remoteUpdatedAtMs)
        assertTrue(h.gateway.sessionRequests > whilePaused)
        h.sync.onHidden(KEY)
    }

    @Test
    fun pollingRefreshesMessagesAndStatusWithoutManualAction() = runBlocking {
        val h = harness(pollIntervalMs = 20L)
        h.conversations[KEY] = loaded(message("m1", "user", "Old", 1_000L))
        h.gateway.pageHandler = {
            CloudPage(listOf(cloud("m1", "user", "Old", 1_000L)), null, false)
        }
        h.gateway.sessionHandler = { meta(running = true) }
        h.create(this)
        h.open()
        awaitUntil("running status shown") { h.conversations[KEY]?.remoteRunning == true }
        val callsBefore = h.gateway.sessionRequests
        h.gateway.pageHandler = {
            CloudPage(
                listOf(
                    cloud("m1", "user", "Old", 1_000L),
                    cloud("m2", "assistant", "Answer from the computer", 2_000L),
                ),
                null,
                false,
            )
        }
        h.gateway.sessionHandler = { meta(running = false, updatedAtMs = 8_000L) }
        awaitUntil("poll picks up answer and finished status") {
            val state = h.conversations[KEY]
            state?.messages?.any { it.id == "m2" } == true && state.remoteRunning == false
        }
        assertTrue("poll repeats requests", h.gateway.sessionRequests > callsBefore)
        assertTrue(h.conversations[KEY]!!.messages.any { it.content == "Answer from the computer" })
        assertEquals(MessageOutcome.DONE, h.conversations[KEY]!!.messages.last().outcome)
        h.sync.onHidden(KEY)
    }

    @Test
    fun hiddenConversationStopsPolling() = runBlocking {
        val h = harness(pollIntervalMs = 15L)
        h.conversations[KEY] = loaded(message("m1", "user", "Old", 1_000L))
        h.gateway.pageHandler = {
            CloudPage(listOf(cloud("m1", "user", "Old", 1_000L)), null, false)
        }
        h.gateway.sessionHandler = { meta(running = false) }
        h.create(this)
        h.open()
        awaitUntil("first sync") { h.gateway.sessionRequests >= 1 && h.gateway.pageRequests.isNotEmpty() }
        h.sync.onHidden(KEY)
        delay(30)
        val afterHide = h.gateway.sessionRequests
        delay(80)
        assertEquals("hidden chat is not polled", afterHide, h.gateway.sessionRequests)
    }

    @Test
    fun gapAfterLongAbsenceIsBackfilledAcrossPages() = runBlocking {
        val h = harness()
        h.conversations[KEY] = loaded(message("m1", "user", "Oldest", 1_001L))
        val newest = (51..100).map { cloud("m$it", "user", "Message $it", 1_000L + it) }
        val older = (1..50).map { cloud("m$it", "user", "Message $it", 1_000L + it) }
        h.gateway.pageHandler = { before ->
            if (before == null) {
                CloudPage(newest, "cursor-50", true)
            } else {
                CloudPage(older, null, false)
            }
        }
        h.gateway.sessionHandler = { meta(running = false) }
        h.create(this)
        h.open()
        awaitUntil("newest page arrives") { h.conversations[KEY]?.messages?.any { it.id == "m100" } == true }
        val state = h.conversations[KEY]!!
        assertEquals(100, state.messages.size)
        assertEquals("m1", state.messages.first().id)
        assertEquals("m2", state.messages[1].id)
        assertEquals("m100", state.messages.last().id)
        assertEquals(listOf(null, "cursor-50"), h.gateway.pageRequests)
        assertFalse(state.hasMore)
        h.sync.onHidden(KEY)
    }

    @Test
    fun syncPreservesOlderLoadedPagesAndPagination() = runBlocking {
        val h = harness()
        h.conversations[KEY] = ConversationState(
            sessionId = KEY,
            historyLoaded = true,
            nextCursor = "older-cursor",
            hasMore = true,
            messages = listOf(
                message("m0", "user", "Older page", 500L),
                message("m1", "user", "Old", 1_000L),
                message("m2", "assistant", "Old answer", 2_000L),
            ),
        )
        h.gateway.pageHandler = {
            CloudPage(
                listOf(
                    cloud("m1", "user", "Old", 1_000L),
                    cloud("m2", "assistant", "Old answer", 2_000L),
                    cloud("m3", "assistant", "Fresh answer", 3_000L),
                ),
                "server-older",
                true,
            )
        }
        h.gateway.sessionHandler = { meta(running = false) }
        h.create(this)
        h.open()
        awaitUntil("fresh tail arrives") { h.conversations[KEY]?.messages?.any { it.id == "m3" } == true }
        val state = h.conversations[KEY]!!
        assertEquals(listOf("m0", "m1", "m2", "m3"), state.messages.map { it.id })
        assertEquals("older-cursor", state.nextCursor)
        assertTrue(state.hasMore)
        h.sync.onHidden(KEY)
    }

    @Test
    fun syncSkipsConversationWhilePhoneIsSending() = runBlocking {
        val h = harness(pollIntervalMs = 20L)
        h.conversations[KEY] = ConversationState(
            sessionId = KEY,
            historyLoaded = true,
            sending = true,
            draft = "keep me",
            messages = listOf(
                message("m1", "user", "Old", 1_000L),
                ChatMessage("local-a-1", "assistant", "", timestampMs = 2_000L, streaming = true),
            ),
        )
        h.gateway.pageHandler = {
            CloudPage(listOf(cloud("m9", "assistant", "Server answer", 9_000L)), null, false)
        }
        h.gateway.sessionHandler = { meta(running = true) }
        h.create(this)
        h.open()
        delay(50)
        assertEquals(0, h.gateway.sessionRequests)
        assertTrue(h.gateway.pageRequests.isEmpty())
        val state = h.conversations[KEY]!!
        assertEquals("keep me", state.draft)
        assertTrue(state.sending)
        assertEquals(listOf("m1", "local-a-1"), state.messages.map { it.id })
        h.sync.onHidden(KEY)
    }

    @Test
    fun missingHistoryRetriesOnOpenAndResumeWithoutSpammingPolls() = runBlocking {
        val h = harness(pollIntervalMs = 20L)
        h.conversations[KEY] = ConversationState(
            sessionId = KEY,
            historyLoaded = false,
            historyError = UiError.Network,
        )
        h.gateway.sessionHandler = { meta(running = false) }
        val loads = mutableListOf<Pair<String, String>>()
        h.create(this) { key, sessionId -> loads += key to sessionId }
        h.open()
        awaitUntil("history load requested on open") { loads.size == 1 }
        delay(60)
        assertEquals("poll does not spam failed load", 1, loads.size)
        h.sync.pause()
        h.sync.resume()
        awaitUntil("history load requested on resume") { loads.size == 2 }
        assertEquals(KEY, loads.last().first)
        assertEquals(SESSION, loads.last().second)
        h.sync.onHidden(KEY)
    }

    @Test
    fun sessionMetaUpdatesReadyCatalogKeepsMainFirstAndCounters() {
        val main = RcPcSession("mvs_main", "Main", 10L, false, isMain = true, statusType = 0)
        val other = RcPcSession("mvs_other", "Other", 20L, false, isMain = false, statusType = 0, projectKey = "p1")
        val project = RcProject("p1", "Project", null, 1, 20L, sessions = listOf(other))
        val ready = RcSessionsUiState.Ready(listOf(main, other), null, false, projects = listOf(project))
        val updated = mergeSessionIntoReady(
            ready,
            RcPcSession(
                sessionId = "mvs_other",
                title = "Other",
                updatedAtMs = 500L,
                running = true,
                isMain = false,
                statusType = 1,
                statusMessage = "running",
                projectKey = "p1",
            ),
        )
        assertEquals(listOf("mvs_main", "mvs_other"), updated.sessions.map { it.sessionId })
        assertTrue(updated.sessions.first().isMain)
        val changed = updated.sessions.last()
        assertTrue(changed.running)
        assertEquals(1, changed.statusType)
        assertEquals(500L, changed.updatedAtMs)
        assertEquals("running", updated.projects.single().sessions.single().statusMessage)
        assertTrue(updated.projects.single().sessions.single().running)

        val renamedMain = mergeSessionIntoReady(
            ready,
            RcPcSession(
                sessionId = "mvs_main",
                title = "Main",
                updatedAtMs = 1L,
                running = false,
                isMain = false,
                statusType = 0,
            ),
        )
        assertEquals("mvs_main", renamedMain.sessions.first().sessionId)
        assertTrue(renamedMain.sessions.first().isMain)
        val unknown = mergeSessionIntoReady(ready, main.copy(sessionId = "unknown"))
        assertEquals(listOf("mvs_main", "mvs_other"), unknown.sessions.map { it.sessionId })
    }

    @Test
    fun mergeFetchedMessagesKeepsOlderPagesAndReconcilesLocalPending() {
        val existing = listOf(
            message("older", "user", "Very old", 100L),
            message("u1", "user", "Old", 1_000L),
            message("a1", "assistant", "Old answer", 2_000L),
            message("local-u-1", "user", "Just sent", 10_000L),
            ChatMessage("local-a-1", "assistant", "", timestampMs = 10_000L, outcome = MessageOutcome.NO_ANSWER),
        )
        val incoming = listOf(
            message("u1", "user", "Old", 1_000L),
            message("a1", "assistant", "Old answer", 2_000L),
            message("u2", "user", "Just sent", 10_100L),
            message("a2", "assistant", "Fresh answer", 10_200L),
        )
        val merged = mergeFetchedMessages(existing, incoming)
        assertEquals(listOf("older", "u1", "a1", "u2", "a2"), merged.map { it.id })
        val unmatched = mergeFetchedMessages(
            existing,
            incoming.filterNot { it.id == "u2" || it.id == "a2" },
        )
        assertEquals("local-u-1", unmatched.last().id)
        assertEquals(listOf("older", "u1", "a1", "local-u-1"), unmatched.map { it.id })
    }

    @Test
    fun pauseBeforeVisibleKeepsPollingOffUntilResume() = runBlocking {
        val h = harness(pollIntervalMs = 20L)
        h.conversations[KEY] = loaded(message("m0", "user", "Old", 1_000L))
        h.gateway.pageHandler = { CloudPage(listOf(cloud("m0", "user", "Old", 1_000L)), null, false) }
        h.gateway.sessionHandler = { meta(running = true) }
        h.create(this)
        h.sync.pause()
        h.open()
        delay(100)
        assertEquals("paused app does not start sync on visible", 0, h.gateway.sessionRequests)
        assertTrue("paused app does not fetch pages on visible", h.gateway.pageRequests.isEmpty())
        h.gateway.pageHandler = {
            CloudPage(listOf(cloud("m0", "user", "Old", 1_000L), cloud("m1", "assistant", "Arrived", 2_000L)), null, false)
        }
        h.gateway.sessionHandler = { meta(running = false, updatedAtMs = 9_000L) }
        h.sync.resume()
        awaitUntil("resume syncs conversation opened while paused") {
            h.conversations[KEY]?.messages?.any { it.id == "m1" } == true
        }
        assertEquals(listOf("m0", "m1"), h.conversations[KEY]!!.messages.map { it.id })
        assertFalse(h.conversations[KEY]!!.remoteRunning)
        h.sync.onHidden(KEY)
    }

    @Test
    fun requestSyncForAnotherKeyDoesNotTouchOpenDialog() = runBlocking {
        val h = harness()
        h.conversations[KEY] = loaded(message("m1", "user", "Old", 1_000L))
        h.gateway.pageHandler = { CloudPage(listOf(cloud("m1", "user", "Old", 1_000L)), null, false) }
        h.gateway.sessionHandler = { meta(running = false) }
        h.create(this)
        h.open()
        awaitUntil("initial sync completes") {
            h.gateway.sessionRequests >= 1 && h.gateway.pageRequests.isNotEmpty()
        }
        val sessionsBefore = h.gateway.sessionIds.size
        val pagesBefore = h.gateway.pageRequests.size

        h.sync.requestSync("other-key", "other-session")
        repeat(20) { yield() }

        assertEquals("requestSync for another key must not sync", sessionsBefore, h.gateway.sessionIds.size)
        assertEquals("open dialog keeps its own history requests", pagesBefore, h.gateway.pageRequests.size)
        assertEquals(listOf(SESSION), h.gateway.sessionIds.distinct())
        h.sync.onHidden(KEY)
    }

    @Test
    fun pauseDuringPageBackfillStopsFurtherPagesAndKeepsState() = runBlocking {
        val h = harness(pollIntervalMs = 60_000L)
        h.conversations[KEY] = loaded(message("m0", "user", "Oldest", 500L))
        val secondRequested = CompletableDeferred<Unit>()
        val release = CompletableDeferred<CloudPage<CloudMessage>>()
        h.gateway.pageHandler = { before ->
            when (before) {
                null -> CloudPage(
                    listOf(
                        cloud("m2", "user", "New 1", 2_000L),
                        cloud("m3", "assistant", "New 2", 3_000L),
                    ),
                    "cursor-1",
                    true,
                )
                "cursor-1" -> {
                    secondRequested.complete(Unit)
                    release.await()
                }
                else -> CloudPage(
                    listOf(
                        cloud("m1", "user", "Middle", 1_000L),
                        cloud("m0", "user", "Oldest", 500L),
                    ),
                    "cursor-2",
                    true,
                )
            }
        }
        h.gateway.sessionHandler = { meta(running = false) }
        h.create(this)
        h.open()
        awaitUntil("backfill requests second page") { secondRequested.isCompleted }
        h.sync.pause()
        release.complete(CloudPage(listOf(cloud("m1", "user", "Middle", 1_000L)), "cursor-2", true))
        delay(150)
        assertEquals(
            "pause cancels unfinished backfill instead of fetching next pages",
            listOf(null, "cursor-1"),
            h.gateway.pageRequests,
        )
        val state = h.conversations[KEY]!!
        assertEquals(listOf("m0"), state.messages.map { it.id })
        assertTrue(state.historyLoaded)
        h.sync.onHidden(KEY)
    }
}
