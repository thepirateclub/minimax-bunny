package ru.thepirate.bunny.data

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.thepirate.bunny.ui.shownOutcome

class AnswerFollowTest {
    private fun fetched(withAnswer: Boolean): List<CloudMessage> = buildList {
        add(CloudMessage("old-u", "user", 1000L, "Старый вопрос", 1, "", emptyList()))
        add(CloudMessage("old-a", "assistant", 2000L, "Старый ответ", 1, "", emptyList()))
        add(CloudMessage("srv-u-2", "user", 3000L, "Новый вопрос", 1, "", emptyList()))
        add(
            CloudMessage(
                "srv-step",
                "assistant",
                4000L,
                "",
                2,
                "думал",
                listOf(CloudToolCall("run_code", "c1", 2, "{}", null)),
            )
        )
        add(
            if (withAnswer) {
                CloudMessage("srv-a-2", "assistant", 5000L, "Новый ответ", 1, "", emptyList())
            } else {
                CloudMessage(
                    "srv-step-2",
                    "assistant",
                    5000L,
                    "",
                    2,
                    "",
                    listOf(CloudToolCall("run_code", "c2", 2, "{}", null)),
                )
            }
        )
    }

    private fun baseline(): SendBaseline = sendBaseline(
        listOf(ChatMessage("old-u", "user", "Старый вопрос")),
        "Новый вопрос",
    )

    @Test
    fun followFindsNewAnswerInFetchedHistory() = runBlocking {
        var calls = 0
        val mapped = followAnswerInHistory(
            fetch = {
                calls++
                fetched(withAnswer = true)
            },
            sentText = "Новый вопрос",
            baseline = baseline(),
            isVisible = { true },
            attempts = 5,
            delayMs = 0L,
        )
        assertNotNull(mapped)
        assertEquals(1, calls)
        assertEquals("srv-a-2", mapped!!.last().id)
        assertEquals(MessageOutcome.DONE, mapped.last().outcome)
    }

    @Test
    fun followTimesOutWithoutNewAnswer() = runBlocking {
        var calls = 0
        val mapped = followAnswerInHistory(
            fetch = {
                calls++
                fetched(withAnswer = false)
            },
            sentText = "Новый вопрос",
            baseline = baseline(),
            isVisible = { true },
            attempts = 3,
            delayMs = 0L,
        )
        assertNull(mapped)
        assertEquals(3, calls)
    }

    @Test
    fun followStopsFetchingWhenScreenHidden() = runBlocking {
        var calls = 0
        var visible = true
        val mapped = followAnswerInHistory(
            fetch = {
                calls++
                visible = false
                fetched(withAnswer = false)
            },
            sentText = "Новый вопрос",
            baseline = baseline(),
            isVisible = { visible },
            attempts = 5,
            delayMs = 0L,
        )
        assertNull(mapped)
        assertEquals("no requests after leaving the screen", 1, calls)
    }

    @Test
    fun followDoesNotFetchHiddenDialog() = runBlocking {
        var calls = 0
        val mapped = followAnswerInHistory(
            fetch = {
                calls++
                fetched(withAnswer = true)
            },
            sentText = "Новый вопрос",
            baseline = baseline(),
            isVisible = { false },
            attempts = 5,
            delayMs = 0L,
        )
        assertNull(mapped)
        assertEquals(0, calls)
    }

    @Test
    fun refreshFindsLateAnswerAndReportsIntermediateSteps() = runBlocking {
        var calls = 0
        val progress = mutableListOf<List<ChatMessage>>()
        val result = refreshAnswerInHistory(
            fetch = {
                calls++
                if (calls == 1) fetched(withAnswer = false) else fetched(withAnswer = true)
            },
            isVisible = { true },
            onProgress = { progress += it },
            attempts = 5,
            delayMs = 0L,
        )
        assertNotNull(result)
        assertEquals(2, calls)
        assertEquals(2, progress.size)
        assertFalse(hasAnswerText(progress.first().last().content))
        assertEquals("srv-a-2", progress.last().last().id)
        assertEquals(MessageOutcome.DONE, result!!.last().outcome)
    }

    @Test
    fun refreshSurvivesTransientFetchError() = runBlocking {
        var calls = 0
        val progress = mutableListOf<List<ChatMessage>>()
        val result = refreshAnswerInHistory(
            fetch = {
                calls++
                if (calls == 1) throw IllegalStateException("сеть моргнула")
                fetched(withAnswer = true)
            },
            isVisible = { true },
            onProgress = { progress += it },
            attempts = 3,
            delayMs = 0L,
        )
        assertNotNull(result)
        assertEquals(2, calls)
        assertEquals(1, progress.size)
    }

    @Test
    fun refreshTimeoutReturnsNull() = runBlocking {
        var calls = 0
        val progress = mutableListOf<List<ChatMessage>>()
        val result = refreshAnswerInHistory(
            fetch = {
                calls++
                fetched(withAnswer = false)
            },
            isVisible = { true },
            onProgress = { progress += it },
            attempts = 3,
            delayMs = 0L,
        )
        assertNull(result)
        assertEquals(3, calls)
        assertEquals(3, progress.size)
    }

    @Test
    fun refreshStopsWhenScreenHidden() = runBlocking {
        var calls = 0
        var visible = true
        val result = refreshAnswerInHistory(
            fetch = {
                calls++
                visible = false
                fetched(withAnswer = false)
            },
            isVisible = { visible },
            onProgress = {},
            attempts = 5,
            delayMs = 0L,
        )
        assertNull(result)
        assertEquals(1, calls)
    }

    @Test
    fun needsRefreshOnlyForUnansweredHistoryTail() {
        val unanswered = ConversationState(
            historyLoaded = true,
            messages = listOf(
                ChatMessage("u", "user", "Вопрос"),
                ChatMessage("step", "assistant", "", thinkingCount = 1),
            ),
        )
        assertTrue(unanswered.needsAnswerRefresh())
        assertFalse(unanswered.copy(sending = true).needsAnswerRefresh())
        assertFalse(unanswered.copy(loadingHistory = true).needsAnswerRefresh())
        assertTrue(
            "new cloud chat without loaded history still waits for the answer",
            unanswered.copy(historyLoaded = false).needsAnswerRefresh(),
        )
        assertFalse(
            unanswered.copy(messages = listOf(ChatMessage("a", "assistant", "Ответ", outcome = MessageOutcome.DONE)))
                .needsAnswerRefresh()
        )
        assertFalse(
            unanswered.copy(messages = listOf(ChatMessage("a", "assistant", "Ответ", streaming = true)))
                .needsAnswerRefresh()
        )
        assertFalse(
            unanswered.copy(messages = listOf(ChatMessage("a", "assistant", "", outcome = MessageOutcome.NO_ANSWER)))
                .needsAnswerRefresh()
        )
        assertFalse(unanswered.copy(messages = listOf(ChatMessage("u", "user", "Вопрос"))).needsAnswerRefresh())
    }

    @Test
    fun newCloudChatAfterPauseStillWaitsAndRefreshes() {
        val state = ConversationState(
            sessionId = "cloud-session",
            historyLoaded = false,
            sending = true,
            messages = listOf(
                ChatMessage("local-u-1", "user", "Вопрос"),
                ChatMessage("local-a-2", "assistant", "", timestampMs = 1000L, streaming = true),
            ),
        )
        val paused = pauseSendState(state, "local-a-2", nowMs = 2000L)
        assertEquals("cloud-session", paused.sessionId)
        assertFalse(paused.historyLoaded)
        assertFalse(paused.sending)
        assertNull(paused.messages.last().outcome)
        assertTrue("new chat waits for the answer after leaving", paused.needsAnswerRefresh())
        val preparing = paused.refreshingAnswer || paused.needsAnswerRefresh()
        assertTrue(preparing)
        assertNull(
            "no false no-answer card on return",
            shownOutcome("assistant", false, paused.messages.last().outcome, hasText = false, isLatest = true, preparing = preparing),
        )
    }

    @Test
    fun busyResumeStopsWhenScreenHidden() = runBlocking {
        var calls = 0
        var visible = true
        val result = resumeBusyDialog(
            attempts = 5,
            delayMs = 0L,
            isVisible = { visible },
            isAnswered = { false },
            fetch = {
                calls++
                visible = false
            },
        )
        assertFalse(result)
        assertEquals("no requests after leaving the screen", 1, calls)
    }

    @Test
    fun busyResumeDoesNotFetchHiddenDialog() = runBlocking {
        var calls = 0
        val result = resumeBusyDialog(
            attempts = 5,
            delayMs = 0L,
            isVisible = { false },
            isAnswered = { false },
            fetch = { calls++ },
        )
        assertFalse(result)
        assertEquals(0, calls)
    }

    @Test
    fun busyResumeStopsOnAnswer() = runBlocking {
        var calls = 0
        var answered = false
        val result = resumeBusyDialog(
            attempts = 5,
            delayMs = 0L,
            isVisible = { true },
            isAnswered = { answered },
            fetch = {
                calls++
                answered = true
            },
        )
        assertTrue(result)
        assertEquals(1, calls)
    }

    @Test
    fun withFetchedHistoryClearsSendingAndErrors() {
        val state = ConversationState(
            sessionId = "old",
            sending = true,
            sendError = UiError.Timeout,
            failedUserText = "текст",
            failedUserMessageId = "u",
            failedAssistantMessageId = "a",
            refreshingAnswer = true,
            pendingBusy = PendingBusyWait("текст", SendBaseline(emptySet(), 0), delivered = true),
            loadingHistory = true,
            historyError = UiError.Network,
        )
        val fresh = listOf(ChatMessage("a", "assistant", "Ответ", outcome = MessageOutcome.DONE))
        val done = state.withFetchedHistory("key", fresh)
        assertEquals("key", done.sessionId)
        assertEquals(fresh, done.messages)
        assertTrue(done.historyLoaded)
        assertFalse(done.loadingHistory)
        assertNull(done.historyError)
        assertFalse(done.sending)
        assertNull(done.sendError)
        assertNull(done.failedUserText)
        assertNull(done.failedUserMessageId)
        assertNull(done.failedAssistantMessageId)
        assertFalse(done.refreshingAnswer)
        assertNull("history refresh clears paused busy wait", done.pendingBusy)
    }

    @Test
    fun withNoAnswerMarksOnlyEmptyAssistantMessage() {
        val state = ConversationState(
            historyLoaded = true,
            refreshingAnswer = true,
            messages = listOf(
                ChatMessage("u", "user", "Вопрос"),
                ChatMessage("step", "assistant", "", outcome = null),
            ),
        )
        val done = state.withNoAnswer("step")
        assertEquals(MessageOutcome.NO_ANSWER, done.messages.last().outcome)
        assertFalse(done.refreshingAnswer)
        assertFalse(done.needsAnswerRefresh())
        val withText = ConversationState(
            messages = listOf(ChatMessage("answer", "assistant", "Ответ", outcome = MessageOutcome.DONE)),
        )
        val untouched = withText.withNoAnswer("answer")
        assertEquals(MessageOutcome.DONE, untouched.messages.last().outcome)
    }
}
