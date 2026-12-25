package ru.thepirate.bunny.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.util.TypedValue
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontFamily
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import ru.thepirate.bunny.data.ChatMessage
import ru.thepirate.bunny.data.ConversationState
import ru.thepirate.bunny.data.MessageOutcome
import ru.thepirate.bunny.data.ReplyStats
import ru.thepirate.bunny.ui.theme.BunnyTheme
import java.io.File
import java.io.FileOutputStream
import kotlin.math.abs
import kotlin.math.roundToInt

/** Локальные снимки и пиксельная проверка плашек встроенного кода в светлой и тёмной теме. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h720dp-xxhdpi")
class InlineCodeRenderTest : RoboComposeTest() {
    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    @Before
    fun resetReplyStats() {
        ReplyStats.resetForTests(context)
    }

    private fun show(content: String, darkTheme: Boolean) {
        val chat = FakeChatUiController()
        chat.conversations["c"] = ConversationState(
            historyLoaded = true,
            messages = listOf(
                ChatMessage(
                    id = "a1",
                    role = "assistant",
                    content = content,
                    timestampMs = 2_000L,
                    durationMs = 6_000L,
                    streaming = false,
                    outcome = MessageOutcome.DONE,
                ),
            ),
        )
        compose.setContent {
            BunnyTheme(darkTheme = darkTheme) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background,
                ) {
                    ConversationScreen(
                        chat = chat,
                        loggedIn = true,
                        chatKey = "c",
                        sessionId = null,
                        onNewChat = null,
                        onSessionExpired = {},
                        festive = false,
                    )
                }
            }
        }
        settle(600L)
        compose.waitForIdle()
    }

    private fun outputDir(): File {
        val module = listOf(File("."), File("app"))
            .firstOrNull { File(it, "src/main/java/ru/thepirate/bunny/ui/ConversationScreen.kt").isFile }
            ?: error("module directory not found")
        return File(module, "build/reports/inline-code").apply { mkdirs() }
    }

    @Suppress("UNCHECKED_CAST")
    private fun saveBitmap(name: String): Pair<File, Bitmap> {
        val rule = compose as AndroidComposeTestRule<*, ComponentActivity>
        val parent = rule.activity.findViewById<ViewGroup>(android.R.id.content)
        val view = parent.getChildAt(0) ?: error("root view not found")
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        val file = File(outputDir(), name)
        FileOutputStream(file).use { out -> bitmap.compress(Bitmap.CompressFormat.PNG, 100, out) }
        assertTrue("screenshot must be saved: " + file.absolutePath, file.length() > 10_000)
        return file to bitmap
    }

    private fun layoutOf(text: String): TextLayoutResult {
        val node = compose.onNodeWithText(text).fetchSemanticsNode()
        val results = mutableListOf<TextLayoutResult>()
        assertTrue(node.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(results))
        return results.first()
    }

    private fun sample(bitmap: Bitmap, x: Int, y: Int): Int = bitmap.getPixel(
        x.coerceIn(0, bitmap.width - 1),
        y.coerceIn(0, bitmap.height - 1),
    )

    private fun assertColorNear(expected: Int, actual: Int, what: String) {
        val channels = listOf(16, 8, 0).map { shift -> abs(((expected shr shift) and 0xFF) - ((actual shr shift) and 0xFF)) }
        assertTrue(
            what + ": ожидался #" + Integer.toHexString(expected) + ", получен #" + Integer.toHexString(actual),
            channels.all { it <= 4 },
        )
    }

    private fun assertPillPixels(bitmap: Bitmap, code: String, darkTheme: Boolean) {
        val node = compose.onNodeWithText(code).fetchSemanticsNode()
        val metrics = context.resources.displayMetrics
        val paddingPx = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 5f, metrics)
        val heightPx = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 22f, metrics)
        val left = node.boundsInRoot.left - paddingPx
        val centerY = (node.boundsInRoot.top + node.boundsInRoot.bottom) / 2f
        val top = centerY - heightPx / 2f
        val pageColor = if (darkTheme) Color(0xFF101216) else Color(0xFFFFFFFF)
        val pillColor = inlineCodePillColors(darkTheme).background

        val corner = sample(bitmap, (left + 2f).roundToInt(), (top + 2f).roundToInt())
        assertColorNear(pageColor.toArgb(), corner, "угол плашки должен быть скруглён и показывать фон сообщения в "
            + (if (darkTheme) "тёмной" else "светлой") + " теме")
        assertNotEquals("в углу не должно быть фона плашки", pillColor.toArgb(), corner)

        val insidePadding = sample(bitmap, (left + 4f).roundToInt(), centerY.roundToInt())
        assertColorNear(
            pillColor.toArgb(),
            insidePadding,
            "внутренний отступ плашки должен быть залит её фоном в " + (if (darkTheme) "тёмной" else "светлой") + " теме",
        )
    }

    private fun sampleContent(): String = listOf(
        "`npm ci` ставит зависимости.",
        "Открой `README.md`, затем жми `ok`.",
        "В конце строки `done`",
        "Длинная команда: `gradlew.bat clean testDebugUnitTest --tests *InlineCodeMessageText* --info --stacktrace --console=plain --no-daemon --build-cache` и слово после неё.",
    ).joinToString("\n")

    @Test
    fun lightThemeScreenshotWithPills() {
        show(sampleContent(), darkTheme = false)
        val (file, bitmap) = saveBitmap("inline-code-light.png")
        assertTrue(file.absolutePath.endsWith("inline-code-light.png"))
        assertPillPixels(bitmap, "npm ci", darkTheme = false)
        assertPillPixels(bitmap, "README.md", darkTheme = false)
        assertPillPixels(bitmap, "ok", darkTheme = false)
        assertPillPixels(bitmap, "done", darkTheme = false)
        assertEquals(inlineCodePillColors(false).text, layoutOf("npm ci").layoutInput.style.color)
    }

    @Test
    fun darkThemeScreenshotWithPills() {
        show(sampleContent(), darkTheme = true)
        val (file, bitmap) = saveBitmap("inline-code-dark.png")
        assertTrue(file.absolutePath.endsWith("inline-code-dark.png"))
        assertPillPixels(bitmap, "npm ci", darkTheme = true)
        assertPillPixels(bitmap, "README.md", darkTheme = true)
        assertPillPixels(bitmap, "ok", darkTheme = true)
        assertPillPixels(bitmap, "done", darkTheme = true)
        assertEquals(inlineCodePillColors(true).text, layoutOf("npm ci").layoutInput.style.color)
    }

    @Test
    fun shortUserMessageWithInlineCodeKeepsCompactBubble() {
        val chat = FakeChatUiController()
        chat.conversations["c"] = ConversationState(
            historyLoaded = true,
            messages = listOf(
                ChatMessage(
                    id = "u1",
                    role = "user",
                    content = "Запусти `npm ci`",
                    timestampMs = 1_000L,
                ),
            ),
        )
        compose.setContent {
            BunnyTheme(darkTheme = false) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background,
                ) {
                    ConversationScreen(
                        chat = chat,
                        loggedIn = true,
                        chatKey = "c",
                        sessionId = null,
                        onNewChat = null,
                        onSessionExpired = {},
                        festive = false,
                    )
                }
            }
        }
        settle(600L)
        compose.waitForIdle()
        val messageNode = compose.onNodeWithText("Запусти npm ci").fetchSemanticsNode()
        val root = compose.onRoot().fetchSemanticsNode()
        assertTrue(
            "короткое сообщение пользователя не должно растягиваться на всю ширину",
            messageNode.boundsInRoot.width < root.boundsInRoot.width * 0.75f,
        )
        assertEquals(FontFamily.Monospace, layoutOf("npm ci").layoutInput.style.fontFamily)
    }

    @Test
    fun longInlineCodeEllipsizesInsidePillAndStaysWithinMessage() {
        val code = "gradlew.bat clean testDebugUnitTest --tests *InlineCodeMessageText* " +
            "--info --stacktrace --console=plain --no-daemon --build-cache --rerun-tasks --warning-mode=all"
        val content = "Запусти `$code` и готово"
        val expected = "Запусти $code и готово"
        show(content, darkTheme = true)
        val parentNode = compose.onNodeWithText(expected).fetchSemanticsNode()
        val pillLayout = layoutOf(code)
        val pillNode = compose.onNodeWithText(code).fetchSemanticsNode()
        val metrics = context.resources.displayMetrics
        val paddingPx = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 5f, metrics)
        assertEquals(1, pillLayout.lineCount)
        assertTrue("длинный код должен обрезаться многоточием", pillLayout.isLineEllipsized(0))
        assertTrue(pillNode.boundsInRoot.left >= parentNode.boundsInRoot.left)
        assertTrue(
            "плашка не должна выходить за правый край сообщения",
            pillNode.boundsInRoot.right + paddingPx <= parentNode.boundsInRoot.right + 0.5f,
        )
        saveBitmap("inline-code-long-dark.png")
    }
}
