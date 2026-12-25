package ru.thepirate.bunny.ui

import android.content.Context
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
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
import ru.thepirate.bunny.data.ConversationState
import ru.thepirate.bunny.data.MessageOutcome
import ru.thepirate.bunny.data.ReplyStats
import ru.thepirate.bunny.ui.theme.BunnyTheme

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DeliverAssetsUiTest : RoboComposeTest() {
    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    @Before
    fun resetReplyStats() {
        ReplyStats.resetForTests(context)
    }

    private fun show(messages: List<ChatMessage>) {
        val chat = FakeChatUiController()
        chat.conversations["c"] = ConversationState(messages = messages)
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

    private fun assistant(content: String, streaming: Boolean = false, toolCalls: List<ChatToolCall> = emptyList()) =
        ChatMessage(
            id = "a1",
            role = "assistant",
            content = content,
            streaming = streaming,
            outcome = if (streaming) null else MessageOutcome.DONE,
            toolCalls = toolCalls,
        )

    private fun rawTagNodes(): Int = listOf("<deliver-assets", "</deliver-assets", "<media").sumOf { tag ->
        compose.onAllNodesWithText(tag, substring = true).fetchSemanticsNodes().size
    }

    @Test
    fun blockAtEndShowsCardWithNameCaptionTypeAndPath() {
        val path = "H:\\work\\report.pdf"
        show(
            listOf(
                assistant(
                    "Готово. Файл собран.\n<deliver-assets>\n" +
                        "<media role=\"deliverable\" type=\"file\" src=\"$path\" name=\"report.pdf\" caption=\"Итоговый отчёт\" />\n" +
                        "</deliver-assets>",
                ),
            ),
        )
        compose.onNodeWithText("Готово. Файл собран.").assertExists()
        compose.onNodeWithText("report.pdf").assertExists()
        compose.onNodeWithText("Итоговый отчёт").assertExists()
        compose.onNodeWithText(context.getString(R.string.deliver_type_file)).assertExists()
        compose.onNodeWithText(context.getString(R.string.deliver_unavailable)).assertExists()
        compose.onNodeWithText(context.getString(R.string.deliver_path, path)).assertExists()
        assertEquals("сырая разметка не должна показываться текстом", 0, rawTagNodes())
    }

    @Test
    fun blockInMiddleKeepsTextBeforeAndAfter() {
        show(
            listOf(
                assistant(
                    "Перед блоком\n<deliver-assets>\n" +
                        "<media role=\"deliverable\" type=\"file\" src=\"/tmp/doc.txt\" name=\"doc.txt\" caption=\"Документ\" />\n" +
                        "</deliver-assets>\nПосле блока",
                ),
            ),
        )
        compose.onNodeWithText("Перед блоком").assertExists()
        compose.onNodeWithText("После блока").assertExists()
        compose.onNodeWithText("doc.txt").assertExists()
        compose.onNodeWithText("Документ").assertExists()
        assertEquals("сырая разметка не должна показываться текстом", 0, rawTagNodes())
    }

    @Test
    fun multipleItemsShowSeparateCards() {
        show(
            listOf(
                assistant(
                    "Выдача\n<deliver-assets>\n" +
                        "<media role=\"deliverable\" type=\"file\" src=\"C:\\out\\one.pdf\" name=\"one.pdf\" caption=\"Первый файл\" />\n" +
                        "<media role=\"deliverable\" type=\"image\" src=\"C:\\out\\two.png\" name=\"two.png\" caption=\"Картинка-схема\" />\n" +
                        "<media role=\"deliverable\" type=\"link\" src=\"https://example.com/doc\" name=\"Ссылка на документ\" caption=\"Третий элемент\" />\n" +
                        "</deliver-assets>",
                ),
            ),
        )
        listOf("one.pdf", "two.png", "Ссылка на документ").forEach {
            compose.onNodeWithText(it).assertExists()
        }
        listOf("Первый файл", "Картинка-схема", "Третий элемент").forEach {
            compose.onNodeWithText(it).assertExists()
        }
        listOf(R.string.deliver_type_file, R.string.deliver_type_image, R.string.deliver_type_link).forEach { res ->
            compose.onNodeWithText(context.getString(res)).assertExists()
        }
        assertEquals(
            "по карточке на каждый элемент блока",
            3,
            compose.onAllNodesWithText(context.getString(R.string.deliver_unavailable)).fetchSemanticsNodes().size,
        )
        assertEquals("сырая разметка не должна показываться текстом", 0, rawTagNodes())
    }

    @Test
    fun collapsedAndExpandedStepsKeepCardsAndHideRawTags() {
        val step = ChatToolCall("t1", "read", "done", "{\"file_path\":\"notes.txt\"}")
        show(
            listOf(
                assistant(
                    "Ответ с файлом\n<deliver-assets>\n" +
                        "<media role=\"deliverable\" type=\"file\" src=\"/tmp/notes.txt\" name=\"notes.txt\" caption=\"Заметки\" />\n" +
                        "</deliver-assets>",
                    toolCalls = listOf(step),
                ),
            ),
        )
        compose.onNodeWithText(context.getString(R.string.steps_block_expand)).assertExists()
        compose.onNodeWithText("notes.txt").assertExists()
        compose.onNodeWithText("Заметки").assertExists()
        assertEquals("сырая разметка в свёрнутом виде", 0, rawTagNodes())

        compose.onNodeWithText(context.getString(R.string.steps_block_expand)).performScrollTo().performClick()
        settle()
        compose.onNodeWithText(context.getString(R.string.steps_block_collapse)).assertExists()
        compose.onNodeWithText("notes.txt").assertExists()
        compose.onNodeWithText("Заметки").assertExists()
        assertEquals("сырая разметка в раскрытом виде", 0, rawTagNodes())
    }

    @Test
    fun blockOnlyAnswerShowsCardInsteadOfNoAnswer() {
        show(
            listOf(
                assistant(
                    "<deliver-assets>\n" +
                        "<media role=\"deliverable\" type=\"file\" src=\"/tmp/only.txt\" name=\"only.txt\" caption=\"Только файл\" />\n" +
                        "</deliver-assets>",
                ),
            ),
        )
        compose.onNodeWithText("only.txt").assertExists()
        compose.onNodeWithText("Только файл").assertExists()
        compose.onNodeWithText(context.getString(R.string.result_no_answer)).assertDoesNotExist()
        assertEquals("сырая разметка не должна показываться текстом", 0, rawTagNodes())
    }

    @Test
    fun userMessageWithBlockAlsoShowsCard() {
        show(
            listOf(
                ChatMessage(
                    id = "u1",
                    role = "user",
                    content = "<deliver-assets>\n" +
                        "<media role=\"deliverable\" type=\"file\" src=\"/tmp/request.txt\" name=\"request.txt\" caption=\"Запрос\" />\n" +
                        "</deliver-assets>",
                ),
            ),
        )
        compose.onNodeWithText("request.txt").assertExists()
        compose.onNodeWithText("Запрос").assertExists()
        assertEquals("сырая разметка не должна показываться текстом", 0, rawTagNodes())
    }
}
