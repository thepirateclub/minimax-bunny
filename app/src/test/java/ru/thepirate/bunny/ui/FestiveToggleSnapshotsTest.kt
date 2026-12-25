package ru.thepirate.bunny.ui

import android.content.Context
import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import ru.thepirate.bunny.data.BunnyController
import ru.thepirate.bunny.data.ChatMessage
import ru.thepirate.bunny.data.ConversationState
import ru.thepirate.bunny.data.FestiveSettingsController
import ru.thepirate.bunny.data.MessageOutcome
import ru.thepirate.bunny.data.ReplyStats
import ru.thepirate.bunny.ui.theme.BunnyTheme
import java.io.File
import java.io.FileOutputStream

/**
 * Снимки проверки переключателя новогодних украшений: настройки с включённым и выключенным
 * переключателем и чат в обоих состояниях. PNG кладутся в verification/festive-toggle.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "ru-rRU-w360dp-h900dp-xhdpi")
class FestiveToggleSnapshotsTest : RoboComposeTest() {
    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    @Before
    fun resetStores() {
        FestiveSettingsController.resetForTests(context)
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

    private fun save(bitmap: Bitmap, name: String): File {
        val repoRoot = generateSequence(File(".").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "app/build.gradle.kts").isFile }
            ?: error("repository root not found")
        val dir = File(repoRoot, "verification/festive-toggle")
        dir.mkdirs()
        val file = File(dir, name)
        FileOutputStream(file).use { out ->
            assertTrue("PNG не сохранился: " + file.absolutePath, bitmap.compress(Bitmap.CompressFormat.PNG, 100, out))
        }
        assertTrue("снимок пуст: " + file.absolutePath, file.length() > 1024L)
        return file
    }

    private fun showSettings() {
        compose.mainClock.autoAdvance = true
        compose.setContent {
            BunnyTheme {
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    SettingsScreen(controller = BunnyController.get(context), onOpen = {})
                }
            }
        }
        settle()
    }

    @Test
    fun savesSettingsWithDecorationsOn() {
        showSettings()
        save(shot(), "settings-enabled.png")
    }

    @Test
    fun savesSettingsWithDecorationsOff() {
        showSettings()
        compose.onNode(isToggleable()).performClick()
        settle()
        save(shot(), "settings-disabled.png")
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

    private fun renderChat(festive: Boolean): Bitmap {
        FestiveSettingsController.get(context).select(festive)
        val controller = FestiveSettingsController.get(context)
        val chat = chatState()
        compose.mainClock.autoAdvance = false
        compose.setContent {
            BunnyTheme(darkTheme = false) {
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        ConversationScreen(
                            chat = chat,
                            loggedIn = true,
                            chatKey = "c",
                            sessionId = null,
                            onNewChat = {},
                            onSessionExpired = {},
                            festive = controller.enabled,
                        )
                    }
                }
            }
        }
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(if (festive) 21_000L else 1_000L)
        compose.waitForIdle()
        return shot()
    }

    @Test
    fun savesChatWithDecorationsOn() {
        save(renderChat(festive = true), "chat-festive-on.png")
    }

    @Test
    fun savesChatWithDecorationsOff() {
        save(renderChat(festive = false), "chat-festive-off.png")
    }
}
