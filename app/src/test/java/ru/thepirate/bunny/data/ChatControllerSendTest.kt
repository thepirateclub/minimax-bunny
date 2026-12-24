package ru.thepirate.bunny.data

import android.content.Context
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Проводка ChatController: отправка в облачный чат заканчивается итогом finishSendState. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ChatControllerSendTest {
    private lateinit var context: Context
    private lateinit var api: FakeCloudApi
    private lateinit var owner: BunnyController

    private val key = "new"

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        api = FakeCloudApi()
        owner = loggedInBunnyController(context, FakeRcApi(), api)
    }

    @Test
    fun streamedAnswerIsSettledAsDone() {
        api.sendStreamHandler = { _, _ ->
            flowOf(StreamEvent.TextDelta("Готовый ответ", "m1"), StreamEvent.Done)
        }
        val chat = owner.chat
        chat.updateDraft(key, "Вопрос")

        chat.sendMessage(key)
        idleMainLooper()

        assertEquals(listOf("cloud-session" to "Вопрос"), api.sendCalls)
        val state = chat.conversations.getValue(key)
        assertEquals("cloud-session", state.sessionId)
        assertFalse("send is settled", state.sending)
        assertNull(state.sendError)
        assertNull(state.failedUserText)
        assertEquals("", state.draft)
        assertEquals(listOf("user", "assistant"), state.messages.map { it.role })
        assertEquals(listOf("Вопрос", "Готовый ответ"), state.messages.map { it.content })
        val answer = state.messages.last()
        assertEquals(MessageOutcome.DONE, answer.outcome)
        assertFalse(answer.streaming)
    }

    @Test
    fun failedStreamKeepsQuestionForRetry() {
        api.sendStreamHandler = { _, _ ->
            flow { throw CloudApiException(500, "boom", null, "boom") }
        }
        val chat = owner.chat
        chat.updateDraft(key, "Вопрос")

        chat.sendMessage(key)
        idleMainLooper()

        val state = chat.conversations.getValue(key)
        assertFalse("send is settled after failure", state.sending)
        assertEquals(UiError.Http(500), state.sendError)
        assertEquals("question is kept for retry", "Вопрос", state.failedUserText)
        val question = state.messages.single()
        assertEquals("user", question.role)
        assertEquals("Вопрос", question.content)
        assertEquals(question.id, state.failedUserMessageId)
        assertNull("empty placeholder is removed", state.failedAssistantMessageId)
    }
}
