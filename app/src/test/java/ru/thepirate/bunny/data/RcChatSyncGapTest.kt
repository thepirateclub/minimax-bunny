package ru.thepirate.bunny.data

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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

    @Test
    fun gapBeyondTenPagesIsFullyBackfilled() = runBlocking {
        val requests = mutableListOf<String?>()
        val synced = fetchMissingHistory(
            current = listOf(message("m1", "user", "Oldest", 1_001L)),
            fetchPage = { before ->
                requests += before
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
    fun unresolvedGapShowsFetchedRangeWithItsOwnCursor() = runBlocking {
        val requests = mutableListOf<String?>()
        val synced = fetchMissingHistory(
            current = listOf(message("m0", "user", "Cached old", 1L)),
            fetchPage = { before ->
                requests += before
                CloudPage(
                    listOf(
                        cloud("n1", "user", "New 1", 100L),
                        cloud("n2", "assistant", "New 2", 200L),
                    ),
                    "loop-cursor",
                    true,
                )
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
}
