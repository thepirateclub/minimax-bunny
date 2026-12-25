package ru.thepirate.bunny.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.test.core.app.ApplicationProvider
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

/** Локальные снимки экрана со ссылками на чат в светлой и тёмной теме. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h720dp-xxhdpi")
class ChatLinkScreenshotTest : RoboComposeTest() {
    private val context: Context
        get() = ApplicationProvider.getApplicationContext()
    private val id = "mvs_0123456789abcdef0123456789abcdef"
    private val otherId = "mvs_fedcba9876543210fedcba9876543210"

    @Before
    fun resetReplyStats() {
        ReplyStats.resetForTests(context)
    }

    private fun show(darkTheme: Boolean) {
        val chat = FakeChatUiController()
        chat.conversations["c"] = ConversationState(
            historyLoaded = true,
            messages = listOf(
                ChatMessage(
                    id = "u1",
                    role = "user",
                    content = "Покажи отчёт по сборке",
                    timestampMs = 1_000L,
                ),
                ChatMessage(
                    id = "a1",
                    role = "assistant",
                    content = "**Готово.** Отчёт по сборке лежит в [задаче по сборке](#bunny/task/$id).\n" +
                        "Ещё ссылка: https://bunny/task/$otherId\n" +
                        "Пример в коде: `#bunny/task/$id`",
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
                        onChatLinkClick = {},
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
        return File(module, "build/reports/chat-links").apply { mkdirs() }
    }

    @Suppress("UNCHECKED_CAST")
    private fun save(name: String): File {
        val rule = compose as AndroidComposeTestRule<*, ComponentActivity>
        val parent = rule.activity.findViewById<ViewGroup>(android.R.id.content)
        val view = parent.getChildAt(0) ?: error("root view not found")
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        val file = File(outputDir(), name)
        FileOutputStream(file).use { out -> bitmap.compress(Bitmap.CompressFormat.PNG, 100, out) }
        assertTrue("screenshot must be saved: " + file.absolutePath, file.length() > 10_000)
        return file
    }

    @Test
    fun lightThemeScreenshotWithChatLink() {
        show(darkTheme = false)
        save("chat-link-light.png")
    }

    @Test
    fun darkThemeScreenshotWithChatLink() {
        show(darkTheme = true)
        save("chat-link-dark.png")
    }
}
