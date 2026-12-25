package ru.thepirate.bunny.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RcChatSyncOrderTest {
    @Test
    fun sessionMetaUpdateUsesCanonicalCatalogOrderForNonMainDialogs() {
        val main = RcPcSession("mvs_main", "Main", 1L, false, isMain = true)
        val older = RcPcSession("mvs_older", "Older", 300L, false, isMain = false, projectKey = "p1")
        val newer = RcPcSession("mvs_newer", "Newer", 200L, false, isMain = false, projectKey = "p1")
        val running = RcPcSession(
            "mvs_running",
            "Running",
            100L,
            true,
            isMain = false,
            statusType = 1,
            projectKey = "p1",
        )
        val project = RcProject("p1", "Project", null, 3, 300L, sessions = listOf(older, newer, running))
        val ready = RcSessionsUiState.Ready(
            sessions = listOf(main, older, newer, running),
            nextCursor = null,
            hasMore = false,
            projects = listOf(project),
        )
        val merged = mergeSessionIntoReady(
            ready,
            running.copy(updatedAtMs = 50L, running = true, statusType = 1),
        )
        assertEquals(
            listOf("mvs_main", "mvs_running", "mvs_older", "mvs_newer"),
            merged.sessions.map { it.sessionId },
        )
        assertEquals(
            listOf("mvs_running", "mvs_older", "mvs_newer"),
            merged.projects.single().sessions.map { it.sessionId },
        )
        assertTrue(merged.sessions.first().isMain)
        assertEquals(
            merged.sessions.map { it.sessionId },
            sortCatalogSessions(merged.sessions).map { it.sessionId },
        )
    }
}
