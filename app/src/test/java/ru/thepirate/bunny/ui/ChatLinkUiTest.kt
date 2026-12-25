package ru.thepirate.bunny.ui

import android.content.Context
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextDecoration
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
@Config(sdk = [36], qualifiers = "w400dp-h1000dp-xhdpi")
class ChatLinkUiTest : RoboComposeTest() {
    private val context: Context
        get() = ApplicationProvider.getApplicationContext()
    private val id = "mvs_0123456789abcdef0123456789abcdef"
    private val otherId = "mvs_fedcba9876543210fedcba9876543210"

    @Before
    fun resetReplyStats() {
        ReplyStats.resetForTests(context)
    }

    private fun show(content: String, onLink: (String) -> Unit) {
        val chat = FakeChatUiController()
        chat.conversations["c"] = ConversationState(
            messages = listOf(
                ChatMessage(
                    id = "a1",
                    role = "assistant",
                    content = content,
                    streaming = false,
                    outcome = MessageOutcome.DONE,
                ),
            ),
        )
        compose.setContent {
            BunnyTheme(darkTheme = false) {
                ConversationScreen(
                    chat = chat,
                    loggedIn = true,
                    chatKey = "c",
                    sessionId = null,
                    onNewChat = null,
                    onSessionExpired = {},
                    onChatLinkClick = onLink,
                )
            }
        }
        settle()
    }

    private fun layoutOf(fullText: String): TextLayoutResult {
        val node = compose.onNodeWithText(fullText).fetchSemanticsNode()
        val results = mutableListOf<TextLayoutResult>()
        assertTrue(node.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(results))
        return results.first()
    }

    private fun clickSubstring(fullText: String, substring: String) {
        val layout = layoutOf(fullText)
        val annotated = layout.layoutInput.text
        val offset = annotated.text.indexOf(substring)
        assertTrue("substring not found in visible text: " + substring + " in " + annotated.text, offset >= 0)
        val box = layout.getBoundingBox(offset)
        compose.onNodeWithText(fullText).performTouchInput {
            click(Offset(box.left + box.width / 2f, box.top + box.height / 2f))
        }
        settle()
    }

    private fun underlinedSubstrings(fullText: String): List<String> {
        val annotated = layoutOf(fullText).layoutInput.text
        return annotated.spanStyles
            .filter { it.item.textDecoration == TextDecoration.Underline }
            .map { annotated.text.substring(it.start, it.end) }
            .distinct()
    }

    @Test
    fun markdownLinkShowsTitleAndOpensChatOnClick() {
        val clicked = mutableListOf<String>()
        val content = "Готово. Подробности в [отчёте по задаче](#bunny/task/$id)."
        val visible = "Готово. Подробности в отчёте по задаче."
        show(content) { clicked += it }
        compose.onNodeWithText(visible).assertExists()
        assertEquals(0, compose.onAllNodesWithText("#bunny/task", substring = true).fetchSemanticsNodes().size)
        assertEquals(listOf("отчёте по задаче"), underlinedSubstrings(visible))
        clickSubstring(visible, "отчёте по задаче")
        assertEquals(listOf(id), clicked)
    }

    @Test
    fun rawHashAndHttpsLinksOpenTheirChats() {
        val clicked = mutableListOf<String>()
        val rawHash = "#bunny/task/$id"
        val rawHttps = "https://bunny/task/$otherId"
        val visible = "Первая $rawHash и вторая $rawHttps"
        show("Первая $rawHash и вторая $rawHttps") { clicked += it }
        compose.onNodeWithText(visible).assertExists()
        assertEquals(listOf(rawHash, rawHttps), underlinedSubstrings(visible))
        clickSubstring(visible, rawHash)
        assertEquals(listOf(id), clicked)
        clickSubstring(visible, rawHttps)
        assertEquals(listOf(id, otherId), clicked)
    }

    @Test
    fun linkInsideInlineCodeIsLiteralAndNotClickable() {
        val clicked = mutableListOf<String>()
        val raw = "#bunny/task/$id"
        val visible = "Команда: $raw конец"
        show("Команда: `$raw` конец") { clicked += it }
        compose.onNodeWithText(visible).assertExists()
        val annotated = layoutOf(visible).layoutInput.text
        assertEquals(visible, annotated.text)
        assertEquals(0, annotated.spanStyles.size)
        val codeLayout = layoutOf(raw)
        assertEquals(FontFamily.Monospace, codeLayout.layoutInput.style.fontFamily)
        assertTrue(underlinedSubstrings(visible).isEmpty())
        compose.onNodeWithText(raw).performTouchInput { click() }
        settle()
        assertTrue("ссылка внутри кода не должна открывать чат", clicked.isEmpty())
        compose.onNodeWithText(visible).assertExists()
    }

    @Test
    fun serviceReportLinesAreNotLinksOrButtons() {
        val clicked = mutableListOf<String>()
        val visible = "Готово."
        show("Готово.\nTask link: #bunny/task/$id\nSession ID: $id") { clicked += it }
        compose.onNodeWithText(visible).assertExists()
        assertEquals(0, compose.onAllNodesWithText("Task link", substring = true).fetchSemanticsNodes().size)
        assertEquals(0, compose.onAllNodesWithText(id, substring = true).fetchSemanticsNodes().size)
        assertTrue(underlinedSubstrings(visible).isEmpty())
        clickSubstring(visible, "Готово.")
        assertTrue(clicked.isEmpty())
    }

    @Test
    fun webLinkBoldAndCodeWorkWhileChatLinkRemainsClickable() {
        val clicked = mutableListOf<String>()
        val visible = "Жирный и сайт (https://example.com) и код и Отчёт"
        show("**Жирный** и [сайт](https://example.com) и `код` и [Отчёт](#bunny/task/$id)") { clicked += it }
        compose.onNodeWithText(visible).assertExists()
        assertEquals(listOf("Отчёт"), underlinedSubstrings(visible))
        clickSubstring(visible, "Отчёт")
        assertEquals(listOf(id), clicked)
    }

    @Test
    fun ordinaryWebLinkStaysPlainAndDoesNotOpenChat() {
        val clicked = mutableListOf<String>()
        val visible = "Сайт (https://example.com) и жирный и код"
        show("[Сайт](https://example.com) и **жирный** и `код`") { clicked += it }
        compose.onNodeWithText(visible).assertExists()
        assertTrue(underlinedSubstrings(visible).isEmpty())
        clickSubstring(visible, "Сайт")
        assertTrue("обычная веб-ссылка не должна открывать чат", clicked.isEmpty())
    }

    @Test
    fun deliverAssetsCardStaysVisibleWithChatLink() {
        val clicked = mutableListOf<String>()
        val visible = "Итог: Отчёт"
        val content = "Итог: [Отчёт](#bunny/task/$id)\n" +
            "<deliver-assets><media role=\"deliverable\" type=\"file\" src=\"/tmp/report.pdf\" name=\"report.pdf\" caption=\"Готово\" /></deliver-assets>"
        show(content) { clicked += it }
        compose.onNodeWithText(visible).assertExists()
        compose.onNodeWithText("report.pdf").assertExists()
        compose.onNodeWithText("Готово").assertExists()
        assertFalse(visible.contains("deliver-assets"))
        clickSubstring(visible, "Отчёт")
        assertEquals(listOf(id), clicked)
    }
}
