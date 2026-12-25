package ru.thepirate.bunny.data

import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class RcChatSyncGapTest {
    private val key = "mvs_main"

    private fun cloud(id: String, role: String, text: String, timestampMs: Long) =
        CloudMessage(id, role, timestampMs, text, 1, "", emptyList())

    private fun message(id: String, role: String, text: String, timestampMs: Long) = ChatMessage(
        id = id,
        role = role,
        content = text,
        timestampMs = timestampMs,
    )

    private fun gapTest(block: suspend () -> Unit) = runBlocking {
        try {
            withTimeout(1_000) { block() }
        } catch (_: TimeoutCancellationException) {
            fail("history sync test timed out after 1 s: fetch did not stop")
        }
    }

    @Test
    fun gapBeyondTenPagesIsFullyBackfilled() = gapTest {
        val requests = mutableListOf<String?>()
        val synced = fetchMissingHistory(
            current = listOf(message("m1", "user", "Oldest", 1_001L)),
            fetchPage = { before ->
                requests += before
                check(requests.size <= 20) { "fetchMissingHistory kept requesting pages beyond the history" }
                val start = if (before == null) 551 else before.removePrefix("cursor-").toInt()
                val items = (start..minOf(start + 49, 600)).map {
                    cloud("m$it", "user", "Message $it", 1_000L + it)
                }
                val next = when {
                    start > 50 -> start - 50
                    start > 1 -> 1
                    else -> null
                }
                CloudPage(items, next?.let { "cursor-$it" }, next != null)
            },
        )
        assertEquals(12, requests.size)
        assertEquals("cursor-1", requests.last())
        assertTrue(synced.overlapFound)
        assertFalse(synced.hasMore)

        val state = mergeSyncedHistory(
            ConversationState(
                sessionId = key,
                historyLoaded = true,
                messages = listOf(message("m1", "user", "Oldest", 1_001L)),
            ),
            key,
            synced,
        )
        assertEquals(600, state.messages.size)
        assertEquals("m1", state.messages.first().id)
        assertEquals("m2", state.messages[1].id)
        assertEquals("m151", state.messages[150].id)
        assertEquals("m600", state.messages.last().id)
        assertFalse(state.hasMore)
    }

    @Test
    fun unresolvedGapShowsFetchedRangeWithItsOwnCursor() = gapTest {
        val requests = mutableListOf<String?>()
        val repeatedItems = listOf(
            cloud("n1", "user", "New 1", 100L),
            cloud("n2", "assistant", "New 2", 200L),
        )
        val synced = fetchMissingHistory(
            current = listOf(message("m0", "user", "Cached old", 1L)),
            fetchPage = { before ->
                requests += before
                check(requests.size <= 20) { "fetchMissingHistory kept requesting pages for an unresolved gap" }
                CloudPage(repeatedItems, "loop-cursor", true)
            },
        )
        assertEquals(listOf(null, "loop-cursor"), requests)
        assertFalse(synced.overlapFound)
        assertTrue(synced.hasMore)
        assertEquals("loop-cursor", synced.nextCursor)

        val state = mergeSyncedHistory(
            ConversationState(
                sessionId = key,
                historyLoaded = true,
                nextCursor = "very-old",
                hasMore = true,
                messages = listOf(message("m0", "user", "Cached old", 1L)),
            ),
            key,
            synced,
        )
        assertEquals(listOf("n1", "n2"), state.messages.map { it.id })
        assertEquals("loop-cursor", state.nextCursor)
        assertTrue(state.hasMore)
    }

    @Test
    fun pageWithoutNewMessagesStopsEvenWithNewCursor() = gapTest {
        val requests = mutableListOf<String?>()
        var calls = 0
        val synced = fetchMissingHistory(
            current = listOf(message("m0", "user", "Cached old", 1L)),
            fetchPage = { before ->
                calls++
                check(calls <= 20) { "fetchMissingHistory kept requesting pages without new messages" }
                requests += before
                CloudPage(
                    listOf(
                        cloud("n1", "user", "Same 1", 100L),
                        cloud("n2", "assistant", "Same 2", 200L),
                    ),
                    "cursor-$calls",
                    true,
                )
            },
        )
        assertEquals(listOf(null, "cursor-1"), requests)
        assertEquals(listOf("n1", "n2"), synced.items.map { it.msgId })
        assertFalse(synced.overlapFound)
        assertTrue(synced.hasMore)
        assertEquals("cursor-2", synced.nextCursor)
    }

    @Test
    fun pageWithAtLeastOneNewMessageContinuesUntilDuplicatePage() = gapTest {
        val requests = mutableListOf<String?>()
        val synced = fetchMissingHistory(
            current = listOf(message("m0", "user", "Cached old", 1L)),
            fetchPage = { before ->
                requests += before
                when (before) {
                    null -> CloudPage(
                        listOf(
                            cloud("n2", "user", "New 2", 200L),
                            cloud("n3", "user", "New 3", 300L),
                        ),
                        "cursor-1",
                        true,
                    )
                    "cursor-1" -> CloudPage(
                        listOf(
                            cloud("n1", "user", "New 1", 100L),
                            cloud("n3", "user", "New 3", 300L),
                        ),
                        "cursor-2",
                        true,
                    )
                    "cursor-2" -> CloudPage(
                        listOf(
                            cloud("n1", "user", "New 1", 100L),
                            cloud("n3", "user", "New 3", 300L),
                        ),
                        "cursor-3",
                        true,
                    )
                    else -> error("unexpected page request: " + before)
                }
            },
        )
        assertEquals(listOf(null, "cursor-1", "cursor-2"), requests)
        assertEquals(setOf("n1", "n2", "n3"), synced.items.map { it.msgId }.toSet())
        assertEquals("cursor-3", synced.nextCursor)
    }

    @Test
    fun repeatedCursorWithFreshMessagesStops() = gapTest {
        var calls = 0
        val synced = fetchMissingHistory(
            current = listOf(message("m0", "user", "Cached old", 1L)),
            fetchPage = { _ ->
                calls++
                check(calls <= 20) { "fetchMissingHistory kept repeating the same cursor" }
                val start = calls * 10
                CloudPage(
                    (start until start + 2).map {
                        cloud("p$it", "user", "Message $it", 1_000L + it)
                    },
                    "same-cursor",
                    true,
                )
            },
        )
        assertEquals(2, calls)
        assertTrue(synced.hasMore)
        assertEquals("same-cursor", synced.nextCursor)
    }

    @Test
    fun repeatedEmptyPagesDoNotEraseLoadedHistory() = gapTest {
        val requests = mutableListOf<String?>()
        val synced = fetchMissingHistory(
            current = listOf(message("m0", "user", "Cached old", 1L)),
            fetchPage = { before ->
                requests += before
                check(requests.size <= 20) { "fetchMissingHistory kept requesting empty pages" }
                CloudPage(
                    emptyList(),
                    if (before == null) "empty-1" else "empty-2",
                    true,
                )
            },
        )
        assertEquals(listOf(null, "empty-1"), requests)
        assertTrue(synced.items.isEmpty())
        assertFalse(synced.overlapFound)
        assertTrue(synced.hasMore)
        assertEquals("empty-2", synced.nextCursor)

        val state = mergeSyncedHistory(
            ConversationState(
                sessionId = key,
                historyLoaded = true,
                nextCursor = "older-cursor",
                hasMore = true,
                messages = listOf(message("m0", "user", "Cached old", 1L)),
            ),
            key,
            synced,
        )
        assertEquals(listOf("m0"), state.messages.map { it.id })
        assertEquals("older-cursor", state.nextCursor)
        assertTrue(state.hasMore)
        assertTrue(state.historyLoaded)
    }

    @Test
    fun emptyFinalPageDoesNotEraseLoadedHistory() = gapTest {
        var calls = 0
        val synced = fetchMissingHistory(
            current = listOf(message("m0", "user", "Cached old", 1L)),
            fetchPage = {
                calls++
                check(calls <= 20) { "fetchMissingHistory kept requesting pages after a final page" }
                CloudPage(emptyList(), null, false)
            },
        )
        assertTrue(synced.items.isEmpty())
        assertFalse(synced.overlapFound)
        assertFalse(synced.hasMore)
        val state = mergeSyncedHistory(
            ConversationState(
                sessionId = key,
                historyLoaded = true,
                messages = listOf(message("m0", "user", "Cached old", 1L)),
            ),
            key,
            synced,
        )
        assertEquals(listOf("m0"), state.messages.map { it.id })
        assertTrue(state.historyLoaded)
    }

    @Test
    fun blankCursorStopsPagination() = gapTest {
        val requests = mutableListOf<String?>()
        val synced = fetchMissingHistory(
            current = listOf(message("m0", "user", "Cached old", 1L)),
            fetchPage = { before ->
                requests += before
                check(requests.size <= 2) { "fetchMissingHistory requested a blank cursor" }
                if (before != null) error("unexpected page request after blank cursor: '" + before + "'")
                CloudPage(listOf(cloud("n1", "user", "New 1", 100L)), "   ", true)
            },
        )
        assertEquals(listOf(null), requests)
        assertEquals(listOf("n1"), synced.items.map { it.msgId })
        assertFalse(synced.overlapFound)
        assertFalse("blank cursor stops pagination", synced.hasMore)
        assertNull("blank cursor is not returned as next cursor", synced.nextCursor)
    }

    @Test
    fun fetchedRefreshWithoutOverlapKeepsOlderServerMessages() {
        val existing = listOf(
            message("m0", "user", "Old page", 100L),
            message("m1", "assistant", "Older answer", 200L),
            ChatMessage("local-u-1", "user", "Still pending", timestampMs = 50L),
        )
        val incoming = listOf(
            message("n1", "user", "Newer question", 300L),
            message("n2", "assistant", "Fresh answer", 400L),
        )
        val merged = mergeFetchedMessages(existing, incoming)
        assertEquals(listOf("m0", "m1", "n1", "n2", "local-u-1"), merged.map { it.id })
    }

    @Test
    fun finiteReplacementWithoutOverlapDropsStaleServerMessagesAndKeepsPendingLocals() = gapTest {
        val current = ConversationState(
            sessionId = key,
            historyLoaded = true,
            draft = "draft stays",
            messages = listOf(
                message("m0", "user", "Cached old", 1L),
                ChatMessage("local-u-1", "user", "Unsent", timestampMs = 50L),
                ChatMessage("local-a-1", "assistant", "", timestampMs = 50L, streaming = true),
            ),
        )
        var calls = 0
        val synced = fetchMissingHistory(
            current = current.messages,
            fetchPage = { _ ->
                calls++
                check(calls <= 20) { "fetchMissingHistory kept requesting pages after a finite replacement" }
                CloudPage(
                    listOf(
                        cloud("n1", "user", "New 1", 100L),
                        cloud("n2", "assistant", "New 2", 200L),
                    ),
                    null,
                    false,
                )
            },
        )
        assertFalse(synced.overlapFound)
        assertFalse(synced.hasMore)
        val state = mergeSyncedHistory(current, key, synced)
        assertEquals(listOf("n1", "n2", "local-u-1"), state.messages.map { it.id })
        assertEquals("draft stays", state.draft)
        assertFalse(state.hasMore)
    }
}
