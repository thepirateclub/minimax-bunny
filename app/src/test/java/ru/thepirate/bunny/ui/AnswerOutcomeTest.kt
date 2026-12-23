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
import ru.thepirate.bunny.data.UiError
import ru.thepirate.bunny.data.answerOutcome
import ru.thepirate.bunny.data.busySendError
import ru.thepirate.bunny.data.hasAnswerText
import ru.thepirate.bunny.data.latestSentAnswer
import ru.thepirate.bunny.data.mapHistoryMessage
import ru.thepirate.bunny.data.sendBaseline

class AnswerOutcomeTest {
    private fun actions(hasText: Boolean, outcome: MessageOutcome?, isLatest: Boolean = true) = answerActions(
        role = "assistant",
        hasText = hasText,
        streaming = false,
        outcome = outcome,
        isLatest = isLatest,
        sending = false,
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
        assertNull("successful answer with text draws no done card", shown)
        assertEquals(MessageOutcome.DONE, settled.outcome)
        val available = actions(hasText, MessageOutcome.DONE)
        assertTrue("answer text can be copied", available.canCopy)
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
    fun resumeUpdatesNonStreamingNoAnswerStepToDoneWhenTextArrives() {
        val applier = RcStreamApplier("Вопрос")
        var state = ConversationState(messages = listOf(ChatMessage("u", "user", "Вопрос")))
        state = applier.applyResume(state, StreamEvent.UserMessage("Вопрос"))
        state = applier.applyResume(
            state,
            StreamEvent.CompleteMessage("assistant", "step", "", "", emptyList(), "toolUse", 2),
        )
        assertEquals(MessageOutcome.NO_ANSWER, state.messages.last().outcome)
        assertFalse(applier.answered)
        state = applier.applyResume(
            state,
            StreamEvent.CompleteMessage("assistant", "step", "Готовый ответ", "", emptyList(), "stop", 1),
        )
        assertEquals(MessageOutcome.DONE, state.messages.last().outcome)
        assertEquals("Готовый ответ", state.messages.last().content)
        assertTrue("late text counts as the answer", applier.answered)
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
        assertNull("reloaded successful answer draws no done card", shownAnswer)
        assertTrue(actions(hasText, MessageOutcome.DONE).canCopy)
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
        assertFalse("no retry on missing answer", available.canRetry)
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
        assertFalse(available.canRetry)
        assertNull(
            "old empty done is hidden",
            shownOutcome("assistant", false, MessageOutcome.DONE, hasText = false, isLatest = false),
        )
        assertNull(
            "done with visible text draws no card",
            shownOutcome("assistant", false, MessageOutcome.DONE, hasText = true, isLatest = true),
        )
    }

    @Test
    fun outcomeCardsRemainForFailureStopAndNoAnswer() {
        assertEquals(
            MessageOutcome.FAILED,
            shownOutcome("assistant", false, MessageOutcome.FAILED, hasText = false, isLatest = true),
        )
        assertEquals(
            MessageOutcome.STOPPED,
            shownOutcome("assistant", false, MessageOutcome.STOPPED, hasText = true, isLatest = true),
        )
        assertEquals(
            MessageOutcome.NO_ANSWER,
            shownOutcome("assistant", false, null, hasText = false, isLatest = true),
        )
        assertTrue(actions(false, MessageOutcome.FAILED).canRetry)
        assertFalse(actions(false, MessageOutcome.FAILED).canCopy)
        assertTrue(actions(true, MessageOutcome.DONE).canCopy)
        assertFalse(actions(true, MessageOutcome.DONE).canRetry)
    }

    @Test
    fun presentationChainKeepsNoticeTimeAndOnlyCopyAfterSuccess() {
        val success = answerPresentation(
            role = "assistant", streaming = false, outcome = MessageOutcome.DONE,
            hasText = true, isLatest = true, durationMs = 8000L,
        )
        assertNull("no done plaque after success", success.shownOutcome)
        assertNull("no card time without a failure card", success.cardTimeMs)
        assertTrue(
            "notice fires when the answer arrives during the open game",
            arrivalNoticeVisible(gameOpen = true, outcome = MessageOutcome.DONE, hasText = true, streaming = false, isLatest = true, preparing = false),
        )
        assertFalse(
            "ordinary success without the game shows no notice",
            arrivalNoticeVisible(gameOpen = false, outcome = MessageOutcome.DONE, hasText = true, streaming = false, isLatest = true, preparing = false),
        )
        val historical = answerPresentation(
            role = "assistant", streaming = false, outcome = MessageOutcome.DONE,
            hasText = true, isLatest = false, durationMs = 8000L,
        )
        assertNull("historical success draws no plaque", historical.shownOutcome)
        assertFalse(
            "historical success shows no notice even with the game flag",
            arrivalNoticeVisible(gameOpen = true, outcome = MessageOutcome.DONE, hasText = true, streaming = false, isLatest = false, preparing = false),
        )
        assertFalse(
            "empty success shows no notice",
            arrivalNoticeVisible(gameOpen = true, outcome = MessageOutcome.DONE, hasText = false, streaming = false, isLatest = true, preparing = false),
        )
        assertFalse(
            "streaming shows no notice",
            arrivalNoticeVisible(gameOpen = true, outcome = MessageOutcome.DONE, hasText = true, streaming = true, isLatest = true, preparing = false),
        )
        assertFalse(
            "preparing shows no notice",
            arrivalNoticeVisible(gameOpen = true, outcome = MessageOutcome.DONE, hasText = true, streaming = false, isLatest = true, preparing = true),
        )
        assertTrue("only copy remains under success", actions(true, MessageOutcome.DONE).canCopy)
        assertFalse(actions(true, MessageOutcome.DONE).canRetry)

        val emptySuccess = answerPresentation(
            role = "assistant", streaming = false, outcome = MessageOutcome.DONE,
            hasText = false, isLatest = true, durationMs = 3000L,
        )
        assertEquals(MessageOutcome.NO_ANSWER, emptySuccess.shownOutcome)
        assertFalse(
            "no arrival notice above no-answer card",
            arrivalNoticeVisible(gameOpen = true, outcome = MessageOutcome.DONE, hasText = false, streaming = false, isLatest = true, preparing = false),
        )
        assertNull("no card time for no-answer card", emptySuccess.cardTimeMs)
        assertFalse("no copy without text", actions(false, MessageOutcome.DONE).canCopy)

        val failed = answerPresentation(
            role = "assistant", streaming = false, outcome = MessageOutcome.FAILED,
            hasText = false, isLatest = true, durationMs = 12000L,
        )
        assertEquals(MessageOutcome.FAILED, failed.shownOutcome)
        assertEquals(12000L, failed.cardTimeMs)
        assertFalse(
            arrivalNoticeVisible(gameOpen = true, outcome = MessageOutcome.FAILED, hasText = false, streaming = false, isLatest = true, preparing = false),
        )
        assertTrue(actions(false, MessageOutcome.FAILED).canRetry)

        val stopped = answerPresentation(
            role = "assistant", streaming = false, outcome = MessageOutcome.STOPPED,
            hasText = true, isLatest = true, durationMs = 5000L,
        )
        assertEquals(MessageOutcome.STOPPED, stopped.shownOutcome)
        assertEquals(5000L, stopped.cardTimeMs)
        assertTrue(actions(true, MessageOutcome.STOPPED).canRetry)
        assertTrue(actions(true, MessageOutcome.STOPPED).canCopy)

        val streaming = answerPresentation(
            role = "assistant", streaming = true, outcome = MessageOutcome.DONE,
            hasText = true, isLatest = true, durationMs = 1000L,
        )
        assertNull(streaming.shownOutcome)
        assertNull(streaming.cardTimeMs)
    }

    @Test
    fun preparingAnswerHidesEmptyCardAndAllActions() {
        assertNull(
            "preparing row replaces the no-answer card",
            shownOutcome("assistant", false, null, hasText = false, isLatest = true, preparing = true),
        )
        val available = answerActions(
            role = "assistant",
            hasText = false,
            streaming = false,
            outcome = null,
            isLatest = true,
            sending = false,
            preparing = true,
        )
        assertFalse(available.canCopy)
        assertFalse(available.canRetry)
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
