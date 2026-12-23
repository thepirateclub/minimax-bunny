package ru.thepirate.bunny.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.thepirate.bunny.data.ChatMessage
import ru.thepirate.bunny.data.ChatToolCall
import ru.thepirate.bunny.data.CloudMessage
import ru.thepirate.bunny.data.CloudToolCall
import ru.thepirate.bunny.data.ConversationState
import ru.thepirate.bunny.data.MessageOutcome
import ru.thepirate.bunny.data.RcStreamApplier
import ru.thepirate.bunny.data.StreamEvent
import ru.thepirate.bunny.data.answerOutcome
import ru.thepirate.bunny.data.hasAnswerText
import ru.thepirate.bunny.data.latestSentAnswer
import ru.thepirate.bunny.data.mapHistoryMessage

class AnswerOutcomeTest {
    private fun actions(hasText: Boolean, outcome: MessageOutcome?, isLatest: Boolean = true) = answerActions(
        role = "assistant",
        hasText = hasText,
        streaming = false,
        outcome = outcome,
        isLatest = isLatest,
        sending = false,
        hasPrecedingUser = true,
        supportsRegenerate = true,
        hasLink = false,
    )

    @Test
    fun streamedAnswerTextReachesCard() {
        val applier = RcStreamApplier("Вопрос")
        var state = ConversationState(
            sessionId = "s",
            messages = listOf(
                ChatMessage("u", "user", "Вопрос"),
                ChatMessage("a", "assistant", "", timestampMs = 1000L, streaming = true),
            ),
        )
        state = applier.applyDirect(state, "a", StreamEvent.TextDelta("Готовый ", null))
        state = applier.applyDirect(state, "a", StreamEvent.TextDelta("ответ", "m1"))
        state = applier.applyDirect(
            state,
            "a",
            StreamEvent.CompleteMessage("assistant", "m1", "Готовый ответ", "", emptyList(), "stop", 1),
        )
        val answer = state.messages.last()
        assertEquals("Готовый ответ", answer.content)
        val settled = answer.copy(streaming = false, outcome = answerOutcome(answer.content))
        assertEquals(MessageOutcome.DONE, settled.outcome)
        val hasText = displayMessageText(settled.content).isNotBlank()
        assertTrue("answer text is visible on screen", hasText)
        val shown = shownOutcome("assistant", false, settled.outcome, hasText, isLatest = true)
        assertEquals(MessageOutcome.DONE, shown)
        val available = actions(hasText, shown)
        assertTrue("answer text can be copied", available.canCopy)
        assertTrue("write more stays after a real answer", available.canWriteMore)
    }

    @Test
    fun resumeMessageWithTextCountsAsAnswerButToolOnlyStepDoesNot() {
        val applier = RcStreamApplier("Вопрос")
        var state = ConversationState(messages = listOf(ChatMessage("u", "user", "Вопрос")))
        state = applier.applyResume(state, StreamEvent.UserMessage("Вопрос"))
        state = applier.applyResume(
            state,
            StreamEvent.CompleteMessage("assistant", "step", "", "", emptyList(), "toolUse", 2),
        )
        assertFalse("tool-only step is not an answer", applier.answered)
        assertEquals(MessageOutcome.NO_ANSWER, state.messages.last().outcome)
        state = applier.applyResume(
            state,
            StreamEvent.CompleteMessage("assistant", "answer", "Настоящий ответ", "", emptyList(), "stop", 1),
        )
        assertTrue("text completes the answer", applier.answered)
        assertEquals("Настоящий ответ", state.messages.last().content)
        assertEquals(MessageOutcome.DONE, state.messages.last().outcome)
    }

    @Test
    fun historyReloadShowsAnswerTextAndKeepsToolStepWithoutOutcome() {
        val mapped = listOf(
            CloudMessage("u1", "user", 1000L, "Вопрос", 1, "", emptyList()),
            CloudMessage(
                "m2",
                "assistant",
                2000L,
                "",
                2,
                "думал",
                listOf(CloudToolCall("run_code", "c1", 2, "{}", null)),
            ),
            CloudMessage("m3", "assistant", 3000L, "Готовый ответ", 1, "", emptyList()),
        ).mapNotNull { mapHistoryMessage(it) }
        val step = mapped.first { it.id == "m2" }
        val answer = mapped.last()
        assertNull("tool-only step has no completion outcome", step.outcome)
        assertEquals("Готовый ответ", answer.content)
        assertEquals(MessageOutcome.DONE, answer.outcome)
        val shownStep = shownOutcome("assistant", false, step.outcome, hasAnswerText(step.content), isLatest = false)
        assertNull("old tool step does not draw a result card", shownStep)
        val hasText = displayMessageText(answer.content).isNotBlank()
        assertTrue("reloaded answer text is visible", hasText)
        val shownAnswer = shownOutcome("assistant", false, answer.outcome, hasText, isLatest = true)
        assertEquals(MessageOutcome.DONE, shownAnswer)
        assertTrue(actions(hasText, shownAnswer).canCopy)
    }

    @Test
    fun historyWithoutAnswerShowsHonestNoAnswerCard() {
        val step = mapHistoryMessage(
            CloudMessage(
                "m2",
                "assistant",
                2000L,
                "",
                null,
                "",
                listOf(CloudToolCall("run_code", "c1", 5, null, null)),
            )
        )!!
        assertNull(step.outcome)
        val shown = shownOutcome("assistant", false, step.outcome, hasAnswerText(step.content), isLatest = true)
        assertEquals(MessageOutcome.NO_ANSWER, shown)
        val available = actions(hasAnswerText(step.content), shown)
        assertFalse("no copy without text", available.canCopy)
        assertFalse("no write more without answer text", available.canWriteMore)
        assertFalse("no regenerate on missing answer", available.canAgain)
        assertFalse("no retry on missing answer", available.canRetry)
        assertFalse("no result link without text", available.canOpenResult)
    }

    @Test
    fun emptyAnswerIsNeverRenderedAsDone() {
        assertEquals(MessageOutcome.NO_ANSWER, answerOutcome(""))
        assertEquals(MessageOutcome.NO_ANSWER, answerOutcome("  <final>  </final> "))
        assertEquals(MessageOutcome.DONE, answerOutcome("Ответ"))
        val shown = shownOutcome("assistant", false, MessageOutcome.DONE, hasText = false, isLatest = true)
        assertEquals("done without text becomes honest no answer", MessageOutcome.NO_ANSWER, shown)
        val available = actions(false, shown)
        assertFalse(available.canCopy)
        assertFalse(available.canWriteMore)
        assertFalse(available.canAgain)
        assertFalse(available.canRetry)
        assertNull(
            "old empty done is hidden",
            shownOutcome("assistant", false, MessageOutcome.DONE, hasText = false, isLatest = false),
        )
        assertEquals(
            "done with visible text stays done",
            MessageOutcome.DONE,
            shownOutcome("assistant", false, MessageOutcome.DONE, hasText = true, isLatest = true),
        )
    }

    @Test
    fun followFindsOnlyNewAnswerAfterSentQuestion() {
        val messages = listOf(
            ChatMessage("old-u", "user", "Старый вопрос"),
            ChatMessage("old-a", "assistant", "Старый ответ", outcome = MessageOutcome.DONE),
            ChatMessage("u2", "user", "Новый вопрос"),
            ChatMessage(
                "step",
                "assistant",
                "",
                toolCalls = listOf(ChatToolCall("c", "run_code", "done", "{}")),
            ),
            ChatMessage("answer", "assistant", "Новый ответ", outcome = MessageOutcome.DONE),
        )
        val baseline = setOf("old-u", "old-a", "u2", "step")
        assertEquals("answer", latestSentAnswer(messages, "Новый вопрос", baseline)?.id)
        assertNull("activity only is not an answer yet", latestSentAnswer(messages.dropLast(1), "Новый вопрос", baseline))
        assertNull("answer from baseline is ignored", latestSentAnswer(messages, "Новый вопрос", baseline + "answer"))
    }
}
