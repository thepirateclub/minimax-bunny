package ru.thepirate.bunny.data

import org.junit.Assert.assertEquals
import org.junit.Test

class ChatLinkLookupTest {
    private val target = "mvs_0123456789abcdef0123456789abcdef"
    private val child = "mvs_fedcba9876543210fedcba9876543210"

    private fun session(
        sessionId: String,
        children: List<RcChildSession> = emptyList(),
    ) = RcPcSession(
        sessionId = sessionId,
        title = "Task",
        updatedAtMs = 1L,
        running = false,
        childSessions = children,
    )

    private fun ready(
        sessions: List<RcPcSession> = emptyList(),
        projects: List<RcProject> = emptyList(),
    ) = RcSessionsUiState.Ready(
        sessions = sessions,
        nextCursor = null,
        hasMore = false,
        projects = projects,
    )

    @Test
    fun findsSessionInComputerChatList() {
        val lookup = lookupChatLink(target, ready(sessions = listOf(session(target))))
        assertEquals(ChatLinkLookup.Found(target), lookup)
    }

    @Test
    fun findsSessionInProjectGroup() {
        val project = RcProject("p", "Project", null, 1, 1L, sessions = listOf(session(target)))
        val lookup = lookupChatLink(target, ready(sessions = listOf(session(child)), projects = listOf(project)))
        assertEquals(ChatLinkLookup.Found(target), lookup)
    }

    @Test
    fun findsChildTaskOfSessionAndOfProject() {
        val parent = session(target, children = listOf(RcChildSession(child, "Child", 1L, false, "local-task:x", null, null, false)))
        assertEquals(ChatLinkLookup.Found(child), lookupChatLink(child, ready(sessions = listOf(parent))))
        val project = RcProject("p", "Project", null, 1, 1L, sessions = listOf(parent))
        assertEquals(
            ChatLinkLookup.Found(child),
            lookupChatLink(child, ready(projects = listOf(project))),
        )
    }

    @Test
    fun reportsMissingWhenCatalogLoadedButChatAbsent() {
        val lookup = lookupChatLink(target, ready(sessions = listOf(session(child))))
        assertEquals(ChatLinkLookup.Missing(target), lookup)
    }

    @Test
    fun reportsUnavailableWhileCatalogIsNotLoadedOrFailed() {
        assertEquals(ChatLinkLookup.Unavailable(null), lookupChatLink(target, RcSessionsUiState.Idle))
        assertEquals(ChatLinkLookup.Unavailable(null), lookupChatLink(target, RcSessionsUiState.Loading))
        assertEquals(
            ChatLinkLookup.Unavailable(UiError.Network),
            lookupChatLink(target, RcSessionsUiState.Failed(UiError.Network)),
        )
    }

    @Test
    fun openOrConfirmedChatWinsEvenBeforeCatalogIsReady() {
        assertEquals(
            ChatLinkLookup.Found(target),
            lookupChatLink(target, RcSessionsUiState.Loading, extraKnownIds = setOf(target)),
        )
        assertEquals(
            ChatLinkLookup.Found(target),
            lookupChatLink(target, RcSessionsUiState.Failed(UiError.Network), extraKnownIds = setOf(target)),
        )
    }
}
