package ru.thepirate.bunny.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Детерминированные проверки знакомства: порядок шагов, сохранение выбора и пример задачи. */
class OnboardingStoreTest {
    private class MemoryStorage : OnboardingStorage {
        var outcome: OnboardingOutcome? = null
        var pending = false
        override fun readOutcome(): OnboardingOutcome? = outcome
        override fun writeOutcome(outcome: OnboardingOutcome) {
            this.outcome = outcome
        }
        override fun readPendingExample(): Boolean = pending
        override fun writePendingExample(pending: Boolean) {
            this.pending = pending
        }
    }

    private class RecordingChat : ChatUiController {
        val drafts = mutableMapOf<String, String>()
        var sendCalls = 0
        var otherCalls = 0
        override val conversations: Map<String, ConversationState> = emptyMap()
        override fun updateDraft(key: String, text: String) {
            drafts[key] = text
        }
        override fun ensureConversationLoaded(key: String, sessionId: String) = Unit
        override fun loadHistory(key: String, sessionId: String) = Unit
        override fun loadOlder(key: String, sessionId: String) = Unit
        override fun sendMessage(key: String, knownSessionId: String?) {
            sendCalls++
        }
        override fun retry(key: String) {
            otherCalls++
        }
        override fun stop(key: String) {
            otherCalls++
        }
        override fun regenerate(key: String, assistantMessageId: String) {
            otherCalls++
        }
        override fun repeat(key: String, assistantMessageId: String) {
            otherCalls++
        }
        override fun newChat(key: String) {
            otherCalls++
        }
    }

    @Test
    fun stepsGoInOrderAndStopAtEnds() {
        assertEquals(3, OnboardingStep.entries.size)
        assertEquals(OnboardingStep.WHAT_BUNNY_DOES, OnboardingStep.entries[0])
        assertEquals(OnboardingStep.WHAT_BUNNY_DOES.next(), OnboardingStep.WHY_PC_IS_OPTIONAL)
        assertEquals(OnboardingStep.WHY_PC_IS_OPTIONAL.next(), OnboardingStep.FIRST_TASK)
        assertNull(OnboardingStep.FIRST_TASK.next())
        assertNull(OnboardingStep.WHAT_BUNNY_DOES.previous())
        assertEquals(OnboardingStep.WHAT_BUNNY_DOES, OnboardingStep.WHY_PC_IS_OPTIONAL.previous())
        assertEquals(OnboardingStep.WHY_PC_IS_OPTIONAL, OnboardingStep.FIRST_TASK.previous())
    }

    @Test
    fun freshStoreIsNotFinished() {
        val store = OnboardingStore(MemoryStorage())
        assertFalse(store.isFinished())
        assertNull(store.outcome())
        assertFalse(store.takePendingExample())
    }

    @Test
    fun skipIsPersistedAndReopensAsSkipped() {
        val storage = MemoryStorage()
        OnboardingStore(storage).skip()
        val reopened = OnboardingStore(storage)
        assertTrue(reopened.isFinished())
        assertEquals(OnboardingOutcome.SKIPPED, reopened.outcome())
        assertFalse("skip must not queue the example", reopened.takePendingExample())
    }

    @Test
    fun completionIsPersistedAndQueuesExampleOnce() {
        val storage = MemoryStorage()
        OnboardingStore(storage).completeWithExample()
        val reopened = OnboardingStore(storage)
        assertTrue(reopened.isFinished())
        assertEquals(OnboardingOutcome.COMPLETED, reopened.outcome())
        assertTrue(reopened.takePendingExample())
        assertFalse(reopened.takePendingExample())
        assertFalse(OnboardingStore(storage).takePendingExample())
    }

    @Test
    fun examplePromptGoesToDraftWithoutSending() {
        val chat = RecordingChat()
        val prompt = "Напиши короткое письмо коллеге о том, что встреча переносится на завтра на 11:00."
        placeExamplePrompt(chat, ChatController.NEW_CHAT_KEY, prompt)
        assertEquals(prompt, chat.drafts[ChatController.NEW_CHAT_KEY])
        assertEquals(0, chat.sendCalls)
        assertEquals(0, chat.otherCalls)
    }

    @Test
    fun examplePromptCanTargetMainPcChatWithoutSending() {
        val chat = RecordingChat()
        val prompt = "Напиши короткое письмо коллеге о том, что встреча переносится на завтра на 11:00."
        placeExamplePrompt(chat, "mvs_main", prompt)
        assertEquals(prompt, chat.drafts["mvs_main"])
        assertEquals(0, chat.sendCalls)
    }
}
