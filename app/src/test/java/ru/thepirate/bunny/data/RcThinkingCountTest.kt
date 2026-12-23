package ru.thepirate.bunny.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RcThinkingCountTest {
    private fun streamingAssistant() = ConversationState(
        messages = listOf(
            ChatMessage(
                id = "local-a-1",
                role = "assistant",
                content = "",
                streaming = true,
                timestampMs = 1_000L,
            ),
        ),
    )

    @Test
    fun thinkingCountDoesNotGrowOnRepeatedDeltas() {
        val applier = RcStreamApplier(sentText = "q", knownIds = emptySet())
        var state = streamingAssistant()
        state = applier.applyDirect(state, "local-a-1", StreamEvent.ThinkingDelta("First chunk"))
        assertEquals(1, state.messages.single().thinkingCount)
        state = applier.applyDirect(state, "local-a-1", StreamEvent.ThinkingDelta(" second"))
        assertEquals(1, state.messages.single().thinkingCount)
        assertTrue(state.messages.single().thinkingContent.contains("second"))
        // Blank delta while thinking is open must not grow the counter either.
        state = applier.applyDirect(state, "local-a-1", StreamEvent.ThinkingDelta(""))
        assertEquals(1, state.messages.single().thinkingCount)
        // New block after text separates thinking again: counter grows by one, not per delta.
        state = applier.applyDirect(state, "local-a-1", StreamEvent.TextDelta("Answer ", null))
        state = applier.applyDirect(state, "local-a-1", StreamEvent.ThinkingDelta("Next block"))
        assertEquals(2, state.messages.single().thinkingCount)
    }

    @Test
    fun resumeThinkingCountDoesNotGrowOnRepeatedDeltas() {
        val applier = RcStreamApplier(sentText = "q", knownIds = setOf("old-a"))
        applier.markSent()
        var state = ConversationState()
        state = applier.applyResume(state, StreamEvent.ThinkingDelta("First chunk"))
        assertEquals(1, state.messages.single().thinkingCount)
        state = applier.applyResume(state, StreamEvent.ThinkingDelta(" second"))
        assertEquals(1, state.messages.single().thinkingCount)
        assertTrue(state.messages.single().thinkingContent.contains("second"))
        state = applier.applyResume(state, StreamEvent.ThinkingDelta(""))
        assertEquals(1, state.messages.single().thinkingCount)
    }
}
