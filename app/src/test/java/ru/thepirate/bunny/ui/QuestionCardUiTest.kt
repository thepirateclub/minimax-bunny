package ru.thepirate.bunny.ui

import android.content.Context
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import ru.thepirate.bunny.R
import ru.thepirate.bunny.data.ChatMessage
import ru.thepirate.bunny.data.ChatToolCall
import ru.thepirate.bunny.data.ChatUiController
import ru.thepirate.bunny.data.ConversationState
import ru.thepirate.bunny.data.MessageOutcome
import ru.thepirate.bunny.data.ReplyStats
import ru.thepirate.bunny.ui.theme.BunnyTheme

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class QuestionCardUiTest : RoboComposeTest() {
    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    @Before
    fun resetReplyStats() {
        ReplyStats.resetForTests(context)
    }

    private class RecordingChatController : ChatUiController {
        override val conversations = mutableStateMapOf<String, ConversationState>()
        val sentKeys = mutableListOf<Pair<String, String?>>()
        val sentTexts = mutableListOf<String>()
        var blocked = false

        override fun updateDraft(key: String, text: String) {
            val current = conversations[key] ?: ConversationState()
            conversations[key] = current.copy(draft = text)
        }

        override fun ensureConversationLoaded(key: String, sessionId: String) = Unit

        override fun loadHistory(key: String, sessionId: String) = Unit

        override fun loadOlder(key: String, sessionId: String) = Unit

        override fun sendMessage(key: String, knownSessionId: String?) {
            if (blocked) return
            val current = conversations[key] ?: ConversationState()
            if (current.sending) return
            if (knownSessionId != null && (!current.historyLoaded || current.sessionId != knownSessionId)) return
            val text = current.draft.trim()
            if (text.isEmpty()) return
            sentKeys.add(key to knownSessionId)
            sentTexts.add(text)
            val user = ChatMessage(id = "local-u-" + sentTexts.size, role = "user", content = text)
            conversations[key] = current.copy(messages = current.messages + user, draft = "")
        }

        override fun retry(key: String) = Unit

        override fun stop(key: String) = Unit

        override fun repeat(key: String, assistantMessageId: String) = Unit

        override fun newChat(key: String) {
            conversations.remove(key)
        }
    }

    private val args = """
        {"mode":"questionnaire","async":false,"title":"Qwen subscription: подтверждение входа","steps":[
          {"id":"approve","header":"Подтверждение входа",
           "question":"Открой ссылку и подтверди доступ. Что произошло?",
           "description":"Код живёт 10 минут.",
           "options":[
             {"label":"Подтвердил, всё ок","recommended":true,"description":"Токен сохранён"},
             {"label":"Ссылка не открывается","description":"Выдам новый device-код"},
             {"label":"Отмена"}]}
        ]}
    """.trimIndent()

    private fun assistant(
        content: String,
        toolCalls: List<ChatToolCall>,
        outcome: MessageOutcome = MessageOutcome.DONE,
    ) = ChatMessage(
        id = "a1",
        role = "assistant",
        content = content,
        streaming = false,
        outcome = outcome,
        toolCalls = toolCalls,
    )

    private fun show(
        chat: RecordingChatController,
        chatKey: String = "c",
        sessionId: String? = null,
        messages: List<ChatMessage>,
    ) {
        val current = chat.conversations[chatKey] ?: ConversationState()
        chat.conversations[chatKey] = current.copy(
            messages = messages,
            historyLoaded = true,
            sessionId = sessionId,
        )
        compose.setContent {
            BunnyTheme(darkTheme = false) {
                ConversationScreen(
                    chat = chat,
                    loggedIn = true,
                    chatKey = chatKey,
                    sessionId = sessionId,
                    onNewChat = null,
                    onSessionExpired = {},
                )
            }
        }
        settle()
    }

    private fun questionCall(result: String? = null) = ChatToolCall(
        id = "tc-ask",
        name = "ask_user",
        status = "done",
        args = args,
        result = result,
    )

    @Test
    fun questionCardShowsTitleQuestionOptionsAndSendsAnswerOnce() {
        val chat = RecordingChatController()
        show(
            chat = chat,
            messages = listOf(
                ChatMessage(id = "u1", role = "user", content = "Помоги войти"),
                assistant("Всё готово, кроме одного шага.", listOf(questionCall())),
            ),
        )
        compose.onNodeWithText("Qwen subscription: подтверждение входа").assertExists()
        compose.onNodeWithText("Открой ссылку и подтверди доступ. Что произошло?").assertExists()
        compose.onNodeWithText("Код живёт 10 минут.").assertExists()
        compose.onNodeWithText("Подтвердил, всё ок").assertExists()
        compose.onNodeWithText("Ссылка не открывается").assertExists()
        compose.onNodeWithText(context.getString(R.string.question_recommended)).assertExists()

        compose.onNodeWithText("Подтвердил, всё ок").performClick()
        settle()

        assertEquals(listOf("c" to null), chat.sentKeys)
        assertEquals(
            listOf("Q: Открой ссылку и подтверди доступ. Что произошло?\nA: Подтвердил, всё ок"),
            chat.sentTexts,
        )
        compose.onNodeWithText(context.getString(R.string.question_answer_sent)).assertExists()
        assertTrue(
            "отправленный ответ виден в переписке",
            compose.onAllNodesWithText("Подтвердил, всё ок").fetchSemanticsNodes().isNotEmpty(),
        )
        assertEquals(
            "сырой служебный текст не должен показываться",
            0,
            compose.onAllNodesWithText("Q: ", substring = true).fetchSemanticsNodes().size,
        )

        compose.onNodeWithText("Отмена").performClick()
        settle()
        assertEquals("повторный выбор не отправляет ответ второй раз", 1, chat.sentTexts.size)
    }

    @Test
    fun answerGoesToSameTaskChatKeyAndSession() {
        val chat = RecordingChatController()
        val session = "mvs_0123456789abcdef0123456789abcdef"
        show(
            chat = chat,
            chatKey = session,
            sessionId = session,
            messages = listOf(
                ChatMessage(id = "u1", role = "user", content = "Задача"),
                assistant("Нужен выбор.", listOf(questionCall())),
            ),
        )
        compose.onNodeWithText("Отмена").performClick()
        settle()
        assertEquals(listOf(session to session), chat.sentKeys)
        assertEquals(listOf("Q: Открой ссылку и подтверди доступ. Что произошло?\nA: Отмена"), chat.sentTexts)
    }

    @Test
    fun alreadyAnsweredQuestionFromResultShowsAnswerAndDoesNotSendAgain() {
        val chat = RecordingChatController()
        val result = """
            <questionnaire-response>
              <requestId>ask_1</requestId>
              <schemaVersion>2</schemaVersion>
              <submittedAt>12</submittedAt>
              <mode>questionnaire</mode>
              <answers><answer><stepId>approve</stepId><selectedOptions><item>opt1</item></selectedOptions></answer></answers>
            </questionnaire-response>

            Q: Открой ссылку и подтверди доступ. Что произошло?  
            A: Подтвердил, всё ок
        """.trimIndent()
        show(
            chat = chat,
            messages = listOf(
                ChatMessage(id = "u1", role = "user", content = "Задача"),
                assistant("Нужен выбор.", listOf(questionCall(result))),
            ),
        )
        compose.onNodeWithText(context.getString(R.string.question_answer_sent)).assertExists()
        compose.onNodeWithText("Отмена").performClick()
        settle()
        assertEquals("ответ уже дан, повторно не шлём", 0, chat.sentTexts.size)
    }

    @Test
    fun questionOnlyMessageDoesNotShowNoAnswerCard() {
        val chat = RecordingChatController()
        show(
            chat = chat,
            messages = listOf(
                ChatMessage(id = "u1", role = "user", content = "Помоги"),
                assistant("", listOf(questionCall())),
            ),
        )
        compose.onNodeWithText("Qwen subscription: подтверждение входа").assertExists()
        compose.onNodeWithText(context.getString(R.string.result_no_answer)).assertDoesNotExist()
    }

    @Test
    fun blockedSendRestoresDraftAndLeavesQuestionUnanswered() {
        val chat = RecordingChatController()
        chat.blocked = true
        chat.conversations["c"] = ConversationState(draft = "мой черновик")
        show(
            chat = chat,
            messages = listOf(
                ChatMessage(id = "u1", role = "user", content = "Помоги"),
                assistant("Нужен выбор.", listOf(questionCall())),
            ),
        )
        compose.onNodeWithText("Отмена").performClick()
        settle()
        assertTrue("отправка не состоялась", chat.sentTexts.isEmpty())
        assertEquals("мой черновик", chat.conversations["c"]?.draft)
        compose.onNodeWithText(context.getString(R.string.question_answer_sent)).assertDoesNotExist()
    }
}
