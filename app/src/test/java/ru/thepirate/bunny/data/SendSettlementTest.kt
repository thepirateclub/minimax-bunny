package ru.thepirate.bunny.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.thepirate.bunny.ui.answerActions
import ru.thepirate.bunny.ui.shownOutcome
import java.io.File

class SendSettlementTest {
    private fun actions(shown: MessageOutcome?, hasText: Boolean, isLatest: Boolean = true) = answerActions(
        role = "assistant",
        hasText = hasText,
        streaming = false,
        outcome = shown,
        isLatest = isLatest,
        sending = false,
        hasPrecedingUser = true,
        supportsRegenerate = false,
        hasLink = false,
    )

    @Test
    fun finishSendEmptyAnswerShowsHonestNoAnswerWithoutRetry() {
        val state = ConversationState(
            messages = listOf(
                ChatMessage("u", "user", "Вопрос"),
                ChatMessage("a", "assistant", "", timestampMs = 1000L, streaming = true),
            ),
            sending = true,
            refreshingAnswer = true,
        )
        val done = finishSendState(state, "a", "Вопрос", null, nowMs = 4000L)
        val answer = done.messages.last()
        assertEquals(MessageOutcome.NO_ANSWER, answer.outcome)
        assertFalse(answer.streaming)
        assertEquals(3000L, answer.durationMs)
        assertFalse(done.sending)
        assertNull(done.sendError)
        assertNull(done.failedUserText)
        assertNull(done.failedAssistantMessageId)
        assertFalse(done.refreshingAnswer)
        val shown = shownOutcome("assistant", false, answer.outcome, hasText = false, isLatest = true)
        assertEquals(MessageOutcome.NO_ANSWER, shown)
        val available = actions(shown, hasText = false)
        assertFalse(available.canWriteMore)
        assertFalse(available.canRetry)
    }

    @Test
    fun finishSendWithTextIsDone() {
        val state = ConversationState(
            messages = listOf(
                ChatMessage("u", "user", "Вопрос"),
                ChatMessage("a", "assistant", "Готовый ответ", timestampMs = 1000L, streaming = true),
            ),
            sending = true,
        )
        val done = finishSendState(state, "a", "Вопрос", null, nowMs = 2500L)
        val answer = done.messages.last()
        assertEquals(MessageOutcome.DONE, answer.outcome)
        assertEquals(1500L, answer.durationMs)
        assertNull(done.sendError)
        assertFalse(done.sending)
    }

    @Test
    fun finishSendTimeoutKeepsRetryData() {
        val state = ConversationState(
            messages = listOf(
                ChatMessage("u", "user", "Вопрос"),
                ChatMessage("a", "assistant", "", thinkingCount = 1, timestampMs = 1000L, streaming = true),
            ),
            sending = true,
        )
        val failed = finishSendState(state, "a", "Вопрос", UiError.Timeout, nowMs = 3000L)
        val answer = failed.messages.last()
        assertEquals(MessageOutcome.FAILED, answer.outcome)
        assertFalse(answer.streaming)
        assertEquals(2000L, answer.durationMs)
        assertEquals(UiError.Timeout, failed.sendError)
        assertEquals("Вопрос", failed.failedUserText)
        assertEquals("u", failed.failedUserMessageId)
        assertEquals("a", failed.failedAssistantMessageId)
        assertFalse(failed.sending)
    }

    @Test
    fun finishSendTimeoutWithoutPartialRemovesPlaceholderAndKeepsRetry() {
        val state = ConversationState(
            messages = listOf(
                ChatMessage("u", "user", "Вопрос"),
                ChatMessage("a", "assistant", "", timestampMs = 1000L, streaming = true),
            ),
            sending = true,
        )
        val failed = finishSendState(state, "a", "Вопрос", UiError.Timeout, nowMs = 3000L)
        assertEquals(listOf("u"), failed.messages.map { it.id })
        assertEquals(UiError.Timeout, failed.sendError)
        assertEquals("Вопрос", failed.failedUserText)
        assertEquals("u", failed.failedUserMessageId)
        assertNull(failed.failedAssistantMessageId)
        assertFalse(failed.sending)
    }

    @Test
    fun pauseSendStateLeavesAnswerUnresolvedForLaterRefresh() {
        val state = ConversationState(
            historyLoaded = true,
            messages = listOf(
                ChatMessage("u", "user", "Вопрос"),
                ChatMessage("a", "assistant", "", timestampMs = 1000L, streaming = true),
            ),
            sending = true,
        )
        val paused = pauseSendState(state, "a", nowMs = 2000L)
        val answer = paused.messages.last()
        assertFalse(answer.streaming)
        assertNull(answer.outcome)
        assertEquals(1000L, answer.durationMs)
        assertFalse(paused.sending)
        assertNull(paused.sendError)
        assertTrue("paused answer waits for history refresh", paused.needsAnswerRefresh())
        assertNull(shownOutcome("assistant", false, answer.outcome, hasText = false, isLatest = true, preparing = true))
    }

    @Test
    fun busyTimeoutWithPastAnswerTimesOutAndOffersRepeat() {
        val past = listOf(
            ChatMessage("old-u", "user", "Старый вопрос"),
            ChatMessage("old-step", "assistant", "", thinkingCount = 1),
            ChatMessage("old-a", "assistant", "Старый ответ", outcome = MessageOutcome.DONE),
        )
        val baseline = sendBaseline(past, "Новый вопрос")
        val state = ConversationState(
            historyLoaded = true,
            sending = true,
            messages = past + listOf(
                ChatMessage("new-u", "user", "Новый вопрос", timestampMs = 1000L),
                ChatMessage(
                    "new-step",
                    "assistant",
                    "",
                    toolCalls = listOf(ChatToolCall("c", "run_code", "done", "{}")),
                    timestampMs = 2000L,
                    outcome = MessageOutcome.NO_ANSWER,
                ),
            ),
        )
        val error = busySendError(state.messages, "Новый вопрос", baseline, applierAnswered = false)
        assertEquals("past answer must not count as the new answer", UiError.Timeout, error)
        val failed = finishBusySendState(
            state = state,
            text = "Новый вопрос",
            error = error,
            delivered = true,
            sawOurUser = true,
            baseline = baseline,
            nowMs = 3000L,
        )
        val oldStep = failed.messages.first { it.id == "old-step" }
        val oldAnswer = failed.messages.first { it.id == "old-a" }
        val newStep = failed.messages.first { it.id == "new-step" }
        assertNull("old tool step is not blamed", oldStep.outcome)
        assertEquals(MessageOutcome.DONE, oldAnswer.outcome)
        assertEquals(MessageOutcome.FAILED, newStep.outcome)
        assertEquals(UiError.Timeout, failed.sendError)
        assertEquals("new-step", failed.failedAssistantMessageId)
        assertEquals("Новый вопрос", failed.failedUserText)
        assertEquals("new-u", failed.failedUserMessageId)
        assertFalse(failed.sending)
        assertFalse(failed.refreshingAnswer)
        val shown = shownOutcome("assistant", false, newStep.outcome, hasText = false, isLatest = true)
        assertEquals(MessageOutcome.FAILED, shown)
        assertTrue("busy timeout has repeat", actions(shown, hasText = false).canRetry)
        assertFalse(actions(shown, hasText = false).canWriteMore)
    }

    @Test
    fun busyFailedDeliverySavesQuestionForRetry() {
        val past = listOf(
            ChatMessage("old-u", "user", "Старый вопрос"),
            ChatMessage("old-a", "assistant", "Старый ответ", outcome = MessageOutcome.DONE),
        )
        val baseline = sendBaseline(past, "Новый вопрос")
        val state = ConversationState(historyLoaded = true, sending = true, messages = past)
        val error = busySendError(state.messages, "Новый вопрос", baseline, applierAnswered = false)
        assertEquals(UiError.Timeout, error)
        val failed = finishBusySendState(
            state = state,
            text = "Новый вопрос",
            error = error,
            delivered = false,
            sawOurUser = false,
            baseline = baseline,
            nowMs = 3000L,
        )
        assertEquals(UiError.Timeout, failed.sendError)
        assertEquals("Новый вопрос", failed.failedUserText)
        assertNull(failed.failedAssistantMessageId)
        val question = failed.messages.last()
        assertEquals("user", question.role)
        assertEquals("Новый вопрос", question.content)
        assertEquals(question.id, failed.failedUserMessageId)
        assertEquals(MessageOutcome.DONE, failed.messages.first { it.id == "old-a" }.outcome)
    }

    @Test
    fun busyTimeoutWithoutAssistantStepKeepsQuestionAndRetry() {
        val past = listOf(
            ChatMessage("old-u", "user", "Старый вопрос"),
            ChatMessage("old-a", "assistant", "Старый ответ", outcome = MessageOutcome.DONE),
        )
        val baseline = sendBaseline(past, "Новый вопрос")
        val state = ConversationState(
            historyLoaded = true,
            sending = true,
            messages = past + ChatMessage("new-u", "user", "Новый вопрос", timestampMs = 1000L),
        )
        val error = busySendError(state.messages, "Новый вопрос", baseline, applierAnswered = false)
        assertEquals(UiError.Timeout, error)
        val failed = finishBusySendState(
            state = state,
            text = "Новый вопрос",
            error = error,
            delivered = true,
            sawOurUser = true,
            baseline = baseline,
            nowMs = 3000L,
        )
        assertEquals(UiError.Timeout, failed.sendError)
        assertEquals("Новый вопрос", failed.failedUserText)
        assertEquals("new-u", failed.failedUserMessageId)
        assertNull(failed.failedAssistantMessageId)
        assertEquals(3, failed.messages.size)
        assertEquals("new-u", failed.messages.last().id)
        assertEquals("Новый вопрос", failed.messages.last().content)
        assertEquals(MessageOutcome.DONE, failed.messages.first { it.id == "old-a" }.outcome)
        assertTrue("sent error bar offers repeat", failed.failedUserText != null && !failed.sending)
        assertFalse(failed.sending)
        assertFalse(failed.refreshingAnswer)
    }

    @Test
    fun busyTimeoutWithoutUserEchoAddsVisibleQuestionAndRetry() {
        val past = listOf(
            ChatMessage("old-u", "user", "Старый вопрос"),
            ChatMessage("old-a", "assistant", "Старый ответ", outcome = MessageOutcome.DONE),
        )
        val baseline = sendBaseline(past, "Новый вопрос")
        val state = ConversationState(historyLoaded = true, sending = true, messages = past)
        val error = busySendError(state.messages, "Новый вопрос", baseline, applierAnswered = false)
        assertEquals(UiError.Timeout, error)
        val failed = finishBusySendState(
            state = state,
            text = "Новый вопрос",
            error = error,
            delivered = true,
            sawOurUser = false,
            baseline = baseline,
            nowMs = 3000L,
        )
        assertEquals(UiError.Timeout, failed.sendError)
        assertEquals("Новый вопрос", failed.failedUserText)
        assertNull(failed.failedAssistantMessageId)
        assertEquals(3, failed.messages.size)
        val question = failed.messages.last()
        assertEquals("user", question.role)
        assertEquals("Новый вопрос", question.content)
        assertEquals(question.id, failed.failedUserMessageId)
        assertEquals("old-a", failed.messages[1].id)
        assertEquals(MessageOutcome.DONE, failed.messages[1].outcome)
        assertTrue("repeat is available without assistant step", failed.failedUserText != null && !failed.sending)
        assertFalse(failed.sending)
    }

    @Test
    fun busyRetryWithAnchorKeepsSingleQuestion() {
        val anchor = ChatMessage("u-anchor", "user", "Новый вопрос", timestampMs = 1000L)
        val past = listOf(ChatMessage("old-u", "user", "Старый вопрос"), anchor)
        val baseline = sendBaseline(past, "Новый вопрос", anchorId = "u-anchor", startedAtMs = 5000L)
        val state = ConversationState(historyLoaded = true, sending = true, messages = past)
        val failed = finishBusySendState(
            state = state,
            text = "Новый вопрос",
            error = UiError.Timeout,
            delivered = true,
            sawOurUser = true,
            baseline = baseline,
            nowMs = 9000L,
        )
        assertEquals(
            "retry of the anchored question must not add a duplicate",
            2,
            failed.messages.size,
        )
        assertEquals(listOf("old-u", "u-anchor"), failed.messages.map { it.id })
        assertEquals("u-anchor", failed.failedUserMessageId)
        assertEquals("Новый вопрос", failed.failedUserText)
        assertEquals(UiError.Timeout, failed.sendError)
        assertNull(failed.failedAssistantMessageId)
    }

    @Test
    fun pauseBusySendStateKeepsVisibleQuestionAndPausedWait() {
        val past = listOf(
            ChatMessage("old-u", "user", "Старый вопрос"),
            ChatMessage("old-a", "assistant", "Старый ответ", outcome = MessageOutcome.DONE),
        )
        val baseline = sendBaseline(past, "Новый вопрос")
        val question = ChatMessage("new-u", "user", "Новый вопрос", timestampMs = 1000L)
        val pending = PendingBusyWait("Новый вопрос", baseline, delivered = true, sawOurUser = false)
        val state = ConversationState(
            historyLoaded = true,
            sending = true,
            pendingBusy = pending,
            messages = past + question,
        )
        val paused = pauseBusySendState(state, pending, nowMs = 3500L)
        assertFalse(paused.sending)
        assertNull(paused.sendError)
        assertNull(paused.failedUserText)
        assertEquals(pending, paused.pendingBusy)
        assertTrue("paused busy wait is recognized on return", paused.hasPausedBusyWait())
        assertFalse("generic refresh does not catch user tail", paused.needsAnswerRefresh())
        assertEquals("new-u", paused.messages.last().id)
        assertEquals("user", paused.messages.last().role)
        assertEquals("Новый вопрос", paused.messages.last().content)
        val resumed = paused.beginBusyResume()
        assertTrue(resumed.sending)
        assertFalse(resumed.hasPausedBusyWait())
        assertEquals(pending, resumed.pendingBusy)
    }

    @Test
    fun busyTimeoutWhileStreamingMarksStreamingStepFailed() {
        val baseline = sendBaseline(emptyList(), "Вопрос")
        val state = ConversationState(
            historyLoaded = true,
            sending = true,
            messages = listOf(
                ChatMessage("new-u", "user", "Вопрос", timestampMs = 1000L),
                ChatMessage("new-a", "assistant", "", thinkingCount = 1, timestampMs = 2000L, streaming = true),
            ),
        )
        val failed = finishBusySendState(
            state = state,
            text = "Вопрос",
            error = UiError.Timeout,
            delivered = true,
            sawOurUser = true,
            baseline = baseline,
            nowMs = 3500L,
        )
        val answer = failed.messages.last()
        assertEquals(MessageOutcome.FAILED, answer.outcome)
        assertFalse(answer.streaming)
        assertEquals(1500L, answer.durationMs)
        assertEquals("new-a", failed.failedAssistantMessageId)
        assertEquals(UiError.Timeout, failed.sendError)
    }

    @Test
    fun busySuccessWithNewAnswerClearsErrors() {
        val past = listOf(
            ChatMessage("old-u", "user", "Старый вопрос"),
            ChatMessage("old-a", "assistant", "Старый ответ", outcome = MessageOutcome.DONE),
        )
        val baseline = sendBaseline(past, "Новый вопрос")
        val state = ConversationState(
            historyLoaded = true,
            sending = true,
            messages = past + listOf(
                ChatMessage("new-u", "user", "Новый вопрос"),
                ChatMessage("new-a", "assistant", "Новый ответ", timestampMs = 1000L, streaming = true),
            ),
        )
        val error = busySendError(state.messages, "Новый вопрос", baseline, applierAnswered = true)
        assertNull(error)
        val done = finishBusySendState(
            state = state,
            text = "Новый вопрос",
            error = error,
            delivered = true,
            sawOurUser = true,
            baseline = baseline,
            nowMs = 4000L,
        )
        val newAnswer = done.messages.first { it.id == "new-a" }
        assertEquals(MessageOutcome.DONE, newAnswer.outcome)
        assertFalse(newAnswer.streaming)
        assertEquals(3000L, newAnswer.durationMs)
        assertNull(done.sendError)
        assertNull(done.failedAssistantMessageId)
        assertNull(done.failedUserText)
        assertFalse(done.sending)
    }

    @Test
    fun controllersAndScreenUseGuardedAnswerFlow() {
        val root = listOf(File("."), File("app"))
            .firstOrNull { File(it, "src/main/java/ru/thepirate/bunny/data/RcChatController.kt").isFile }
            ?: error("source root not found")
        val rc = File(root, "src/main/java/ru/thepirate/bunny/data/RcChatController.kt").readText()
        assertTrue(rc.contains("visibility.enter(key)"))
        assertTrue(rc.contains("visibility.leave(key)"))
        assertTrue(rc.contains("sendFlow.resumeOnVisible(key)"))
        assertTrue(rc.contains("sendFlow.onHidden(key)"))
        assertTrue(rc.contains("sendFlow.startSend(key, assistantId, text, baseMessages, baseline)"))
        val flow = File(root, "src/main/java/ru/thepirate/bunny/data/RcSendFlow.kt").readText()
        assertTrue(flow.contains("busySendError("))
        assertTrue(flow.contains("resumeOnVisible("))
        assertTrue(flow.contains("onHidden("))
        val cloud = File(root, "src/main/java/ru/thepirate/bunny/data/ChatController.kt").readText()
        assertTrue(cloud.contains("finishSendState(state, assistantId, text, error)"))
        assertTrue(cloud.contains("startedAtMs = now"))
        val screen = File(root, "src/main/java/ru/thepirate/bunny/ui/ConversationScreen.kt").readText()
        assertTrue(screen.contains("chat.setConversationVisible(chatKey)"))
        assertTrue(screen.contains("chat.clearConversationVisible(chatKey)"))
        assertTrue(screen.contains("chat.refreshMissingAnswer("))
    }
}
