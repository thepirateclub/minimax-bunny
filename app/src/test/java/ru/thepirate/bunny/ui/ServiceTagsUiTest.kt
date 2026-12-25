package ru.thepirate.bunny.ui

import android.content.Context
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import ru.thepirate.bunny.R
import ru.thepirate.bunny.data.ChatMessage
import ru.thepirate.bunny.data.ConversationState
import ru.thepirate.bunny.data.MessageOutcome
import ru.thepirate.bunny.data.ReplyStats
import ru.thepirate.bunny.ui.theme.BunnyTheme

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ServiceTagsUiTest : RoboComposeTest() {
    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    @Before
    fun resetReplyStats() {
        ReplyStats.resetForTests(context)
    }

    private fun show(vararg messages: ChatMessage) {
        val chat = FakeChatUiController()
        chat.conversations["c"] = ConversationState(messages = messages.toList(), historyLoaded = true)
        compose.setContent {
            BunnyTheme(darkTheme = false) {
                ConversationScreen(
                    chat = chat,
                    loggedIn = true,
                    chatKey = "c",
                    sessionId = null,
                    onNewChat = null,
                    onSessionExpired = {},
                )
            }
        }
        settle()
    }

    private fun assistant(content: String) = ChatMessage(
        id = "a1",
        role = "assistant",
        content = content,
        streaming = false,
        outcome = MessageOutcome.DONE,
    )

    private fun user(content: String) = ChatMessage(id = "u1", role = "user", content = content)

    private fun rawNodes(vararg tags: String): Int = tags.sumOf { tag ->
        compose.onAllNodesWithText(tag, substring = true).fetchSemanticsNodes().size
    }

    @Test
    fun questionnaireResponseIsShownAsAnswerPlateWithoutRawMarkup() {
        val content = """
            <questionnaire-response>
              <requestId>ask_6ec09797d9050320ae0cf1b5</requestId>
              <schemaVersion>2</schemaVersion>
              <submittedAt>1795518330355</submittedAt>
              <mode>questionnaire</mode>
              <answers><answer><stepId>approve2</stepId><selectedOptions><item>approve2_opt1</item></selectedOptions></answer></answers>
            </questionnaire-response>

            Q: Что на странице?  
            A: Подтвердил, токен получен
        """.trimIndent()
        show(user(content))
        compose.onNodeWithText(context.getString(R.string.answer_plate_label)).assertExists()
        compose.onNodeWithText("Что на странице?").assertExists()
        compose.onNodeWithText("Подтвердил, токен получен").assertExists()
        assertEquals(0, rawNodes("<questionnaire-response", "</questionnaire-response", "ask_6ec09797"))
    }

    @Test
    fun unreadableQuestionnaireResponseIsCollapsedPlateWithoutContent() {
        show(user("<questionnaire-response><requestId>ask_broken</requestId></questionnaire-response>"))
        compose.onNodeWithText(context.getString(R.string.answer_plate_unreadable)).assertExists()
        assertEquals(0, rawNodes("questionnaire-response", "ask_broken"))
        assertEquals(0, compose.onAllNodesWithText("ask_broken", substring = true).fetchSemanticsNodes().size)
    }

    @Test
    fun userProvidedContextIsShownAsQuoteWithText() {
        show(
            user(
                "<user-provided-context>\nПользователь выделил абзац про сборку\n</user-provided-context>\n" +
                    "Объясни, что здесь не так",
            ),
        )
        compose.onNodeWithText(context.getString(R.string.quote_label)).assertExists()
        compose.onNodeWithText("Пользователь выделил абзац про сборку").assertExists()
        compose.onNodeWithText("Объясни, что здесь не так").assertExists()
        assertEquals(0, rawNodes("<user-provided-context", "user-provided-context"))
    }

    @Test
    fun serviceNoticesAreCollapsedWithClearLabelsAndRealPreview() {
        val content = "Перед выбором\n" +
            "<task-attention task_session_id=\"mvs_1\">Задача ждёт вашего ответа</task-attention>\n\n" +
            "<background-task-finished>Фоновая сборка завершена</background-task-finished>\n\n" +
            "<system-reminder>Системная заметка о правилах</system-reminder>\n\n" +
            "<какой-то-тег>\n  Содержимое неизвестного блока\n</какой-то-тег>\n\n" +
            "Обычный текст <b>жирный</b> и <3"
        show(assistant(content))
        compose.onNodeWithText("Перед выбором").assertExists()
        compose.onNodeWithText(context.getString(R.string.service_notice_task_attention)).assertExists()
        compose.onNodeWithText("Задача ждёт вашего ответа").assertExists()
        compose.onNodeWithText(context.getString(R.string.service_notice_background_task)).assertExists()
        compose.onNodeWithText("Фоновая сборка завершена").assertExists()
        compose.onNodeWithText(context.getString(R.string.service_notice_system_reminder)).assertExists()
        compose.onNodeWithText("Системная заметка о правилах").assertExists()
        compose.onNodeWithText(context.getString(R.string.service_notice_unknown)).assertExists()
        compose.onNodeWithText("Содержимое неизвестного блока").assertExists()
        compose.onNodeWithText("Обычный текст <b>жирный</b> и <3").assertExists()
        assertEquals(
            0,
            rawNodes("<task-attention", "background-task-finished", "system-reminder", "какой-то-тег", "</task-attention>", "</system-reminder>"),
        )
    }

    @Test
    fun expandingSystemReminderRevealsNestedTagAsNoticeNotRawMarkup() {
        show(
            assistant(
                "Вступление\n<system-reminder>\n<agent-context>Секрет агента</agent-context>\n</system-reminder>",
            ),
        )
        compose.onNodeWithText(context.getString(R.string.service_notice_system_reminder)).assertExists()
        assertEquals(0, compose.onAllNodesWithText("Секрет агента", substring = true).fetchSemanticsNodes().size)
        compose.onNodeWithText(context.getString(R.string.service_notice_system_reminder)).performClick()
        settle()
        compose.onNodeWithText("Секрет агента").assertExists()
        assertEquals(0, rawNodes("<agent-context", "</agent-context>", "<system-reminder"))
    }

    @Test
    fun inlineCodeWithServiceTagsStaysLiteralInUi() {
        show(assistant("Пример: \u0060<system-reminder>код</system-reminder>\u0060 конец"))
        compose.onNodeWithText("Пример: <system-reminder>код</system-reminder> конец").assertExists()
        assertEquals(0, compose.onAllNodesWithText(context.getString(R.string.service_notice_system_reminder)).fetchSemanticsNodes().size)
    }

    @Test
    fun expandingBackgroundTaskFinishedHidesNestedBareTags() {
        show(
            assistant(
                "<background-task-finished>\nФоновые задачи завершены.\n" +
                    "<task task_id=\"bg_1\" status=\"succeeded\"/>\n</background-task-finished>",
            ),
        )
        compose.onNodeWithText(context.getString(R.string.service_notice_background_task)).performClick()
        settle()
        compose.onNodeWithText("Фоновые задачи завершены.", substring = true).assertExists()
        assertEquals(0, rawNodes("<task", "task_id", "bg_1", "background-task-finished"))
    }

    @Test
    fun deliverableCardStillWorksNextToServiceNotice() {
        show(
            assistant(
                "Файл готов\n<task-attention>Задача ждёт ответа</task-attention>\n" +
                    "<deliver-assets><media role=\"deliverable\" type=\"file\" src=\"/tmp/report.pdf\" name=\"report.pdf\" caption=\"Итог\" /></deliver-assets>",
            ),
        )
        compose.onNodeWithText("report.pdf").assertExists()
        compose.onNodeWithText("Итог").assertExists()
        compose.onNodeWithText(context.getString(R.string.service_notice_task_attention)).assertExists()
        assertEquals(0, rawNodes("<deliver-assets", "<task-attention", "task_session_id"))
    }
}
