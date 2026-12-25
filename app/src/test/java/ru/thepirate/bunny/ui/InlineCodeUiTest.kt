package ru.thepirate.bunny.ui

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import ru.thepirate.bunny.data.ChatMessage
import ru.thepirate.bunny.data.ConversationState
import ru.thepirate.bunny.data.MessageOutcome
import ru.thepirate.bunny.data.ReplyStats
import ru.thepirate.bunny.ui.theme.BunnyTheme

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class InlineCodeUiTest : RoboComposeTest() {
    private companion object {
        const val INLINE_CONTENT_TAG = "androidx.compose.foundation.text.inlineContent"
    }

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    @Before
    fun resetReplyStats() {
        ReplyStats.resetForTests(context)
    }

    private fun show(messages: List<ChatMessage>, darkTheme: Boolean = false) {
        val chat = FakeChatUiController()
        chat.conversations["c"] = ConversationState(messages = messages)
        compose.setContent {
            BunnyTheme(darkTheme = darkTheme) {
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
        id = "a" + content.hashCode(),
        role = "assistant",
        content = content,
        streaming = false,
        outcome = MessageOutcome.DONE,
    )

    private fun layoutOf(text: String): TextLayoutResult {
        val node = compose.onNodeWithText(text).fetchSemanticsNode()
        val results = mutableListOf<TextLayoutResult>()
        assertTrue(node.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(results))
        return results.first()
    }

    private fun pillLayout(code: String): TextLayoutResult {
        val node = compose.onNodeWithText(code).fetchSemanticsNode()
        val results = mutableListOf<TextLayoutResult>()
        assertTrue(node.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(results))
        return results.first()
    }

    private fun pillStyle(code: String): TextStyle = pillLayout(code).layoutInput.style

    private fun inlineRanges(annotated: AnnotatedString): List<String> =
        annotated.getStringAnnotations(INLINE_CONTENT_TAG, 0, annotated.length)
            .map { annotated.text.substring(it.start, it.end) }

    private fun assertPill(code: String, darkTheme: Boolean = false) {
        val style = pillStyle(code)
        assertEquals(FontFamily.Monospace, style.fontFamily)
        assertEquals(inlineCodePillColors(darkTheme).text, style.color)
    }

    private fun rawTagNodes(): Int = listOf("<deliver-assets", "</deliver-assets", "<media").sumOf { tag ->
        compose.onAllNodesWithText(tag, substring = true).fetchSemanticsNodes().size
    }

    @Test
    fun inlineCodeIsRenderedAsMonospacePillWithoutQuotes() {
        val content = "Запусти `npm ci` и открой `README.md`."
        val expected = "Запусти npm ci и открой README.md."
        show(listOf(assistant(content)))
        compose.onNodeWithText(expected).assertExists()
        assertEquals(
            "обратные кавычки не должны оставаться видимым текстом",
            0,
            compose.onAllNodesWithText("`", substring = true).fetchSemanticsNodes().size,
        )
        val annotated = layoutOf(expected).layoutInput.text
        assertEquals(expected, annotated.text)
        assertEquals(listOf("npm ci", "README.md"), inlineRanges(annotated))
        assertTrue(annotated.spanStyles.isEmpty())
        assertPill("npm ci")
        assertPill("README.md")
        assertEquals(1, pillLayout("npm ci").lineCount)
    }

    @Test
    fun inlineCodeUsesPillTextColorOfCurrentTheme() {
        val content = "Запусти `npm ci`"
        val expected = "Запусти npm ci"
        var darkTheme by mutableStateOf(false)
        val chat = FakeChatUiController()
        chat.conversations["c"] = ConversationState(messages = listOf(assistant(content)))
        compose.setContent {
            BunnyTheme(darkTheme = darkTheme) {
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
        compose.onNodeWithText(expected).assertExists()
        assertEquals(inlineCodePillColors(false).text, pillStyle("npm ci").color)
        darkTheme = true
        settle()
        assertEquals(inlineCodePillColors(true).text, pillStyle("npm ci").color)
    }

    @Test
    fun unclosedBacktickRendersAsPlainCharacterWithoutPills() {
        val content = "Открой `файл и всё"
        show(listOf(assistant(content)))
        compose.onNodeWithText(content).assertExists()
        val annotated = layoutOf(content).layoutInput.text
        assertEquals(content, annotated.text)
        assertTrue(annotated.spanStyles.isEmpty())
        assertTrue(inlineRanges(annotated).isEmpty())
        assertEquals(0, compose.onAllNodesWithText("файл и всё").fetchSemanticsNodes().size)
    }

    @Test
    fun closedFragmentStillRendersWhenMessageHasOddBackticks() {
        val content = "Запусти `npm ci` и проверь `отчёт"
        val expected = "Запусти npm ci и проверь `отчёт"
        show(listOf(assistant(content)))
        compose.onNodeWithText(expected).assertExists()
        val annotated = layoutOf(expected).layoutInput.text
        assertEquals(expected, annotated.text)
        assertEquals(listOf("npm ci"), inlineRanges(annotated))
        assertPill("npm ci")
    }

    @Test
    fun emptyFragmentLeavesNoArtifactsAndCodeContentStaysLiteral() {
        val content = "До `` после и `**a** [x](https://e.test)  b` конец"
        val expected = "До после и **a** [x](https://e.test)  b конец"
        show(listOf(assistant(content)))
        compose.onNodeWithText(expected).assertExists()
        assertEquals(
            "пустой фрагмент и кавычки внутри кода не должны оставлять следов",
            0,
            compose.onAllNodesWithText("`", substring = true).fetchSemanticsNodes().size,
        )
        val annotated = layoutOf(expected).layoutInput.text
        assertEquals(expected, annotated.text)
        assertEquals(listOf("**a** [x](https://e.test)  b"), inlineRanges(annotated))
        assertTrue(annotated.spanStyles.isEmpty())
        assertPill("**a** [x](https://e.test)  b")
    }

    @Test
    fun inlineCodeWorksNextToDeliverAssetsCards() {
        val content = "Запусти `npm ci`\n<deliver-assets>\n" +
            "<media role=\"deliverable\" type=\"file\" src=\"/tmp/log.txt\" name=\"log.txt\" caption=\"Журнал\" />\n" +
            "</deliver-assets>\nГотово `ok`"
        show(listOf(assistant(content)))
        compose.onNodeWithText("Запусти npm ci").assertExists()
        compose.onNodeWithText("Готово ok").assertExists()
        compose.onNodeWithText("log.txt").assertExists()
        compose.onNodeWithText("Журнал").assertExists()
        assertEquals("сырая разметка не должна показываться текстом", 0, rawTagNodes())
        assertEquals(0, compose.onAllNodesWithText("`", substring = true).fetchSemanticsNodes().size)
        val before = layoutOf("Запусти npm ci").layoutInput.text
        assertEquals(listOf("npm ci"), inlineRanges(before))
        assertPill("npm ci")
        val after = layoutOf("Готово ok").layoutInput.text
        assertEquals(listOf("ok"), inlineRanges(after))
        assertPill("ok")
    }

    @Test
    fun inlineCodeInsideUserQuoteRendersAsPill() {
        val content = "<user-provided-context>\nЗапусти `npm ci` и всё\n</user-provided-context>\nОбъясни"
        show(listOf(ChatMessage(id = "u1", role = "user", content = content)))
        compose.onNodeWithText("Запусти npm ci и всё").assertExists()
        assertPill("npm ci")
    }

    @Test
    fun boldLinksAndLineBreaksRemainIntactAroundInlineCode() {
        val content = "Первая строка\n**Жирный** и [ссылка](https://example.com)\n`код` в конце"
        val expected = "Первая строка\nЖирный и ссылка (https://example.com)\nкод в конце"
        show(listOf(assistant(content)))
        compose.onNodeWithText(expected).assertExists()
        assertFalse(expected.contains("**"))
        assertFalse(expected.contains("`"))
        val annotated = layoutOf(expected).layoutInput.text
        assertEquals(expected, annotated.text)
        assertEquals(listOf("код"), inlineRanges(annotated))
        assertTrue(annotated.spanStyles.isEmpty())
        assertPill("код")
    }

}
