package ru.thepirate.bunny.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.thepirate.bunny.data.ChatMessage
import ru.thepirate.bunny.data.ChatToolCall
import ru.thepirate.bunny.data.ConversationState
import ru.thepirate.bunny.data.MessageOutcome
import ru.thepirate.bunny.data.RcStreamApplier
import ru.thepirate.bunny.data.StreamEvent
import ru.thepirate.bunny.data.UiError
import ru.thepirate.bunny.data.busySendError
import ru.thepirate.bunny.data.latestSentAnswer
import ru.thepirate.bunny.data.sendBaseline

/** Поиск нового ответа после отправленного вопроса: якоря, повторы и живой поток занятого диалога. */
class AnswerFollowDetectionTest {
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
        val baseline = sendBaseline(messages.take(2), "Новый вопрос")
        assertEquals("answer", latestSentAnswer(messages, "Новый вопрос", baseline)?.id)
        assertNull("activity only is not an answer yet", latestSentAnswer(messages.dropLast(1), "Новый вопрос", baseline))
        val withAnswerInBaseline = sendBaseline(messages.take(2) + messages.last(), "Новый вопрос")
        assertNull("answer from baseline is ignored", latestSentAnswer(messages, "Новый вопрос", withAnswerInBaseline))
    }

    @Test
    fun oldAnswerIsNotSubstitutedWhenQuestionIsNotInHistory() {
        val baseline = sendBaseline(
            listOf(
                ChatMessage("local-u-1", "user", "Вопрос"),
                ChatMessage("local-a-1", "assistant", "Старый ответ", outcome = MessageOutcome.DONE),
            ),
            "Вопрос",
        )
        val fetched = listOf(
            ChatMessage("srv-u-1", "user", "Вопрос"),
            ChatMessage("srv-a-1", "assistant", "Старый ответ", outcome = MessageOutcome.DONE),
        )
        assertNull(
            "same question count must grow for a new occurrence",
            latestSentAnswer(fetched, "Вопрос", baseline),
        )
        assertEquals(UiError.Timeout, busySendError(fetched, "Вопрос", baseline, applierAnswered = false))
    }

    @Test
    fun newAnswerAfterNewQuestionIsAccepted() {
        val baseline = sendBaseline(
            listOf(
                ChatMessage("local-u-1", "user", "Вопрос"),
                ChatMessage("local-a-1", "assistant", "Старый ответ", outcome = MessageOutcome.DONE),
            ),
            "Вопрос",
        )
        val fetched = listOf(
            ChatMessage("srv-u-1", "user", "Вопрос"),
            ChatMessage("srv-a-1", "assistant", "Старый ответ", outcome = MessageOutcome.DONE),
            ChatMessage("srv-u-2", "user", "Вопрос"),
            ChatMessage("srv-a-2", "assistant", "Новый ответ", outcome = MessageOutcome.DONE),
        )
        assertEquals("srv-a-2", latestSentAnswer(fetched, "Вопрос", baseline)?.id)
        assertNull(busySendError(fetched, "Вопрос", baseline, applierAnswered = false))
    }

    @Test
    fun repeatedQuestionUsesItsAnchorAndAcceptsNewAnswer() {
        val localAnchor = sendBaseline(
            listOf(ChatMessage("local-u-1", "user", "Вопрос")),
            "Вопрос",
            anchorId = "local-u-1",
        )
        val fetched = listOf(
            ChatMessage("srv-u-1", "user", "Вопрос"),
            ChatMessage("srv-a-1", "assistant", "Новый ответ", outcome = MessageOutcome.DONE),
        )
        assertEquals("srv-a-1", latestSentAnswer(fetched, "Вопрос", localAnchor)?.id)
        val serverAnchor = sendBaseline(
            listOf(ChatMessage("srv-u-1", "user", "Вопрос")),
            "Вопрос",
            anchorId = "srv-u-1",
        )
        assertNull(latestSentAnswer(fetched.dropLast(1), "Вопрос", serverAnchor))
        assertEquals("srv-a-1", latestSentAnswer(fetched, "Вопрос", serverAnchor)?.id)
    }

    @Test
    fun repeatWithLocalAnchorRejectsSavedPartialAnswerBeforeStart() {
        val startedAt = 10_000L
        val baseline = sendBaseline(
            messages = listOf(ChatMessage("local-u-1", "user", "Вопрос", timestampMs = 9000L)),
            sentText = "Вопрос",
            anchorId = "local-u-1",
            startedAtMs = startedAt,
        )
        val oldPartial = listOf(
            ChatMessage("srv-u-1", "user", "Вопрос", timestampMs = 9500L),
            ChatMessage("srv-old-a", "assistant", "Старый частичный", timestampMs = 9800L, outcome = MessageOutcome.DONE),
        )
        assertNull("saved partial answer before repeat start is not new", latestSentAnswer(oldPartial, "Вопрос", baseline))
        assertEquals(UiError.Timeout, busySendError(oldPartial, "Вопрос", baseline, applierAnswered = false))
        val withNew = oldPartial + ChatMessage(
            "srv-new-a",
            "assistant",
            "Новый ответ",
            timestampMs = 12_000L,
            outcome = MessageOutcome.DONE,
        )
        assertEquals("srv-new-a", latestSentAnswer(withNew, "Вопрос", baseline)?.id)
    }

    @Test
    fun repeatAnswerSavedInSameSecondIsFresh() {
        val baseline = sendBaseline(
            messages = listOf(ChatMessage("local-u-1", "user", "Вопрос", timestampMs = 9000L)),
            sentText = "Вопрос",
            anchorId = "local-u-1",
            startedAtMs = 10_500L,
        )
        val history = listOf(
            ChatMessage("srv-u-1", "user", "Вопрос", timestampMs = 10_000L),
            ChatMessage(
                "srv-new-a",
                "assistant",
                "Новый ответ",
                timestampMs = 10_000L,
                outcome = MessageOutcome.DONE,
            ),
        )
        assertEquals(
            "server timestamps have second precision, same second is fresh",
            "srv-new-a",
            latestSentAnswer(history, "Вопрос", baseline)?.id,
        )
    }

    @Test
    fun droppedServerAnswerIsNotAcceptedAsNew() {
        val baseline = sendBaseline(
            messages = listOf(ChatMessage("srv-u-1", "user", "Вопрос")),
            sentText = "Вопрос",
            anchorId = "srv-u-1",
            startedAtMs = 5000L,
            extraIds = setOf("srv-a-1"),
        )
        val history = listOf(
            ChatMessage("srv-u-1", "user", "Вопрос"),
            ChatMessage("srv-a-1", "assistant", "Старый ответ", timestampMs = 6000L, outcome = MessageOutcome.DONE),
        )
        assertNull("dropped answer id stays excluded even with fresh timestamp", latestSentAnswer(history, "Вопрос", baseline))
    }

    @Test
    fun busyResumeAnswerCountsWithoutUserMessageEcho() {
        val applier = RcStreamApplier("Вопрос", knownIds = setOf("old-u", "old-a"))
        applier.markSent()
        var state = ConversationState(
            messages = listOf(
                ChatMessage("old-u", "user", "Старый вопрос"),
                ChatMessage("old-a", "assistant", "Старый ответ", outcome = MessageOutcome.DONE),
                ChatMessage("our-u", "user", "Вопрос"),
            ),
        )
        state = applier.applyResume(
            state,
            StreamEvent.CompleteMessage("assistant", "srv-new", "Живой ответ", "", emptyList(), "stop", 1),
        )
        assertTrue("live answer counts without user echo", applier.answered)
        assertEquals("Живой ответ", state.messages.last().content)
        assertEquals(MessageOutcome.DONE, state.messages.last().outcome)
    }

    @Test
    fun busyResumeTextDeltaWithoutUserEchoCountsForNewMessage() {
        val applier = RcStreamApplier("Вопрос", knownIds = setOf("old-u", "old-a"))
        applier.markSent()
        var state = ConversationState(messages = listOf(ChatMessage("old-u", "user", "Старый вопрос")))
        state = applier.applyResume(state, StreamEvent.TextDelta("Живой ", "srv-new"))
        assertTrue("new message delta counts without user echo", applier.answered)
        assertEquals("Живой ", state.messages.last().content)
    }

    @Test
    fun busyResumeOldAnswerChangeDoesNotCountWithoutUserEcho() {
        val applier = RcStreamApplier("Вопрос", knownIds = setOf("old-u", "old-a"))
        applier.markSent()
        var state = ConversationState(
            messages = listOf(
                ChatMessage("old-u", "user", "Старый вопрос"),
                ChatMessage("old-a", "assistant", "Старый", outcome = MessageOutcome.DONE),
                ChatMessage("our-u", "user", "Вопрос"),
            ),
        )
        state = applier.applyResume(
            state,
            StreamEvent.CompleteMessage("assistant", "old-a", "Старый ответ длиннее", "", emptyList(), "stop", 1),
        )
        assertFalse("changed old message is not our new answer", applier.answered)
        assertEquals("Старый ответ длиннее", state.messages.first { it.id == "old-a" }.content)
    }

    @Test
    fun busyResumeTextDeltaOfKnownOldMessageDoesNotCount() {
        val applier = RcStreamApplier("Вопрос", knownIds = setOf("old-u", "old-a"))
        applier.markSent()
        var state = ConversationState(
            messages = listOf(
                ChatMessage("old-u", "user", "Старый вопрос"),
                ChatMessage("old-a", "assistant", "Старый ответ", outcome = MessageOutcome.DONE),
                ChatMessage("our-u", "user", "Вопрос"),
            ),
        )
        state = applier.applyResume(state, StreamEvent.TextDelta(" дописанный старый текст", "old-a"))
        assertFalse("delta of a known old message is not our answer", applier.answered)
        assertEquals("Старый ответ", state.messages.first { it.id == "old-a" }.content)
    }

    @Test
    fun busyResumeForeignTurnAnswerIsNotCountedAsOurs() {
        val applier = RcStreamApplier("Вопрос", knownIds = setOf("old-u", "old-a"))
        applier.markSent()
        var state = ConversationState(
            messages = listOf(
                ChatMessage("old-u", "user", "Старый вопрос"),
                ChatMessage("old-a", "assistant", "Старый ответ", outcome = MessageOutcome.DONE),
                ChatMessage("our-u", "user", "Вопрос"),
            ),
        )
        state = applier.applyResume(state, StreamEvent.UserMessage("Старый вопрос"))
        state = applier.applyResume(
            state,
            StreamEvent.CompleteMessage("assistant", "srv-old-new", "Дописанный старый ответ", "", emptyList(), "stop", 1),
        )
        assertFalse("answer to the current PC turn for another question is not ours", applier.answered)
        assertEquals("foreign turn messages do not pollute our question", 3, state.messages.size)
        assertEquals("our-u", state.messages.last().id)
        state = applier.applyResume(state, StreamEvent.UserMessage("Вопрос"))
        state = applier.applyResume(
            state,
            StreamEvent.CompleteMessage("assistant", "srv-new", "Наш ответ", "", emptyList(), "stop", 1),
        )
        assertTrue("answer after our question echo counts", applier.answered)
        assertEquals("srv-new", state.messages.last().id)
        assertEquals(MessageOutcome.DONE, state.messages.last().outcome)
    }

    @Test
    fun busyResumeUserEchoAfterAssistantStepDoesNotDuplicateQuestion() {
        val applier = RcStreamApplier("Вопрос")
        var state = ConversationState(
            messages = listOf(
                ChatMessage("old-u", "user", "Старый вопрос"),
                ChatMessage("u", "user", "Вопрос"),
                ChatMessage("step", "assistant", "", thinkingCount = 1),
            ),
        )
        state = applier.applyResume(state, StreamEvent.UserMessage("Вопрос"))
        assertEquals(3, state.messages.size)
        assertEquals(listOf("old-u", "u", "step"), state.messages.map { it.id })
        assertTrue("our echo is still recognized", applier.sawOurUser)
    }

    @Test
    fun resumedBusyForeignQuestionResetsWaitingForOurEcho() {
        val applier = RcStreamApplier("Вопрос", knownIds = setOf("old-u", "old-a"))
        applier.markSent()
        applier.markOurQuestionSeen()
        var state = ConversationState(
            messages = listOf(
                ChatMessage("old-u", "user", "Старый вопрос"),
                ChatMessage("old-a", "assistant", "Старый ответ", outcome = MessageOutcome.DONE),
                ChatMessage("our-u", "user", "Вопрос"),
            ),
        )
        state = applier.applyResume(state, StreamEvent.UserMessage("Старый вопрос"))
        state = applier.applyResume(
            state,
            StreamEvent.CompleteMessage("assistant", "srv-old-new", "Старый ответ целиком", "", emptyList(), "stop", 1),
        )
        assertFalse("foreign turn after resume does not close our wait", applier.answered)
        assertEquals(3, state.messages.size)
    }
}
