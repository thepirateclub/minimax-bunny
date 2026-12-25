package ru.thepirate.bunny.ui

import android.content.Context
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontFamily
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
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

    private fun assistant(content: String) = ChatMessage(
        id = "a1",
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

    private fun rawTagNodes(): Int = listOf("<deliver-assets", "</deliver-assets", "<media").sumOf { tag ->
        compose.onAllNodesWithText(tag, substring = true).fetchSemanticsNodes().size
    }

    @Test
    fun inlineCodeIsRenderedMonospaceWithBackgroundAndWithoutQuotes() {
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
        assertEquals(2, annotated.spanStyles.size)
        val first = annotated.spanStyles.single { annotated.text.substring(it.start, it.end) == "npm ci" }
        assertEquals(FontFamily.Monospace, first.item.fontFamily)
        assertNotEquals(Color.Unspecified, first.item.background)
        assertTrue(first.item.background.alpha > 0f)
    }

    @Test
    fun unclosedBacktickRendersAsPlainCharacterWithoutCodeSpans() {
        val content = "Открой `файл и всё"
        show(listOf(assistant(content)))
        compose.onNodeWithText(content).assertExists()
        val annotated = layoutOf(content).layoutInput.text
        assertEquals(content, annotated.text)
        assertTrue(annotated.spanStyles.isEmpty())
    }

    @Test
    fun closedFragmentStillRendersWhenMessageHasOddBackticks() {
        val content = "Запусти `npm ci` и проверь `отчёт"
        val expected = "Запусти npm ci и проверь `отчёт"
        show(listOf(assistant(content)))
        compose.onNodeWithText(expected).assertExists()
        val annotated = layoutOf(expected).layoutInput.text
        assertEquals(1, annotated.spanStyles.size)
        val span = annotated.spanStyles.single()
        assertEquals("npm ci", expected.substring(span.start, span.end))
        assertEquals(FontFamily.Monospace, span.item.fontFamily)
        assertTrue(span.item.background.alpha > 0f)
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
        assertEquals(1, annotated.spanStyles.size)
        val span = annotated.spanStyles.single()
        assertEquals("**a** [x](https://e.test)  b", expected.substring(span.start, span.end))
        assertEquals(FontFamily.Monospace, span.item.fontFamily)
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
        val beforeSpans = layoutOf("Запусти npm ci").layoutInput.text.spanStyles
        assertEquals(1, beforeSpans.size)
        assertEquals("npm ci", "Запусти npm ci".substring(beforeSpans[0].start, beforeSpans[0].end))
        val afterSpans = layoutOf("Готово ok").layoutInput.text.spanStyles
        assertEquals(1, afterSpans.size)
        assertEquals("ok", "Готово ok".substring(afterSpans[0].start, afterSpans[0].end))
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
        assertEquals(1, annotated.spanStyles.size)
        val span = annotated.spanStyles.single()
        assertEquals("код", expected.substring(span.start, span.end))
        assertEquals(FontFamily.Monospace, span.item.fontFamily)
    }
}
