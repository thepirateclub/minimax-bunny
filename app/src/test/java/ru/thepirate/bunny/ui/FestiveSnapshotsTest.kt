package ru.thepirate.bunny.ui

import android.content.Context
import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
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

/**
 * Локальные снимки чата с новогодним оформлением в светлой и тёмной теме.
 * Тест сам рисует экран в Robolectric и складывает PNG в build/festive-snapshots,
 * поэтому снимки всегда соответствуют текущему коду.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h800dp-xhdpi")
class FestiveSnapshotsTest : RoboComposeTest() {
    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    @Before
    fun resetReplyStats() {
        ReplyStats.resetForTests(context)
    }

    @Suppress("UNCHECKED_CAST")
    private fun shot(): Bitmap {
        val rule = compose as AndroidComposeTestRule<*, ComponentActivity>
        val parent = rule.activity.findViewById<android.view.ViewGroup>(android.R.id.content)
        val view = parent.getChildAt(0) ?: error("нет корневого представления")
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(android.graphics.Canvas(bitmap))
        return bitmap
    }

    private fun chatState(): FakeChatUiController {
        val chat = FakeChatUiController()
        chat.conversations["c"] = ConversationState(
            draft = "Привет, Bunny!",
            messages = listOf(
                ChatMessage(id = "u1", role = "user", content = "Привет, Bunny! Расскажи, как идут дела."),
                ChatMessage(
                    id = "a1",
                    role = "assistant",
                    content = "Всё готово: новогоднее настроение включено. " +
                        "В чате зажигается гирлянда, а за сообщениями тихо падает свет.\n" +
                        "Текст остаётся читаемым, поле ввода и кнопки работают как обычно.",
                    outcome = MessageOutcome.DONE,
                    durationMs = 4200L,
                ),
            ),
        )
        return chat
    }

    private fun render(darkTheme: Boolean, afterSend: Boolean): Bitmap {
        val chat = chatState()
        compose.mainClock.autoAdvance = false
        compose.setContent {
            BunnyTheme(darkTheme = darkTheme) {
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        ConversationScreen(
                            chat = chat,
                            loggedIn = true,
                            chatKey = "c",
                            sessionId = null,
                            onNewChat = {},
                            onSessionExpired = {},
                        )
                    }
                }
            }
        }
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(SNOW_FULL_MS)
        compose.waitForIdle()
        if (afterSend) {
            chat.conversations["c"] = (chat.conversations["c"] ?: ConversationState())
                .copy(sending = true, draft = "")
            compose.waitForIdle()
            compose.mainClock.advanceTimeBy(700L)
            compose.waitForIdle()
        }
        return shot()
    }

    private fun save(bitmap: Bitmap, name: String): File {
        val moduleDir = listOf(File("."), File("app"))
            .firstOrNull { File(it, "src/main/java/ru/thepirate/bunny/MainActivity.kt").isFile }
            ?: error("module directory not found")
        val dir = File(moduleDir, "build/festive-snapshots")
        dir.mkdirs()
        val file = File(dir, name)
        FileOutputStream(file).use { out ->
            assertTrue("PNG не сохранился: " + file.absolutePath, bitmap.compress(Bitmap.CompressFormat.PNG, 100, out))
        }
        assertTrue("снимок пуст: " + file.absolutePath, file.length() > 1024L)
        return file
    }

    @Test
    fun savesLightChatSnapshot() {
        save(render(darkTheme = false, afterSend = false), "chat-light.png")
    }

    @Test
    fun savesDarkChatSnapshot() {
        save(render(darkTheme = true, afterSend = false), "chat-dark.png")
    }

    @Test
    fun savesLightChatAfterSendSnapshot() {
        save(render(darkTheme = false, afterSend = true), "chat-light-after-send.png")
    }

    @Test
    fun savesDarkChatAfterSendSnapshot() {
        save(render(darkTheme = true, afterSend = true), "chat-dark-after-send.png")
    }

    private companion object {
        const val SNOW_FULL_MS = 21_000L
    }
}
