package ru.thepirate.bunny.ui

import android.content.Context
import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
import ru.thepirate.bunny.data.FestiveSettingsStore
import ru.thepirate.bunny.data.MessageOutcome
import ru.thepirate.bunny.data.ReplyStats
import ru.thepirate.bunny.ui.theme.BunnyTheme

/**
 * Переключатель новогодних украшений в настройках и его влияние на чат:
 * по умолчанию включён, выбор сохраняется, чат меняется сразу без перезапуска.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h800dp-xhdpi")
class FestiveSettingsUiTest : RoboComposeTest() {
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
    fun switchIsOnByDefaultAndTurnsDecorationsOffImmediately() {
        val controller = FestiveSettingsController.get(context)
        assertTrue("по умолчанию украшения включены", controller.enabled)
        showSettings()
        compose.onNode(isToggleable()).assertIsOn()
        compose.onNode(isToggleable()).performClick()
        settle()
        assertFalse("выключатель должен сохранять выбор в контроллере", controller.enabled)
        assertFalse("выбор должен лечь в хранилище", FestiveSettingsStore(context).load())
        compose.onNode(isToggleable()).assertIsOff()
    }

    @Test
    fun switchTurnsDecorationsBackOnAndPersistsAcrossRestart() {
        FestiveSettingsController.get(context).select(false)
        showSettings()
        compose.onNode(isToggleable()).assertIsOff()
        compose.onNode(isToggleable()).performClick()
        settle()
        assertTrue(FestiveSettingsController.get(context).enabled)
        assertTrue(FestiveSettingsStore(context).load())
        compose.onNode(isToggleable()).assertIsOn()
        val reloaded = FestiveSettingsController(FestiveSettingsStore(context))
        assertTrue("после перезапуска выбор остаётся включённым", reloaded.enabled)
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

    private fun differingPixels(a: Bitmap, b: Bitmap): Int {
        var count = 0
        val height = minOf(a.height, b.height)
        val width = minOf(a.width, b.width)
        for (y in 0 until height) {
            for (x in 0 until width) {
                if (a.getPixel(x, y) != b.getPixel(x, y)) count++
            }
        }
        return count
    }

    @Test
    fun chatDecorationsDisappearAndReturnWithoutRestart() {
        val controller = FestiveSettingsController.get(context)
        controller.select(false)
        val chat = chatState()
        compose.mainClock.autoAdvance = false
        compose.setContent {
            BunnyTheme {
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
        compose.mainClock.advanceTimeBy(1_000L)
        compose.waitForIdle()
        val bare = shot()

        controller.select(true)
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(21_000L)
        compose.waitForIdle()
        val festive = shot()
        val shown = differingPixels(bare, festive)
        assertTrue("украшения должны появиться без перезапуска: изменено " + shown, shown > 2_000)

        controller.select(false)
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(500L)
        compose.waitForIdle()
        val off = shot()
        val hidden = differingPixels(bare, off)
        assertTrue("после выключения гирлянда и снег должны исчезнуть: осталось " + hidden, hidden < 500)

        compose.mainClock.advanceTimeBy(1_000L)
        compose.waitForIdle()
        val later = shot()
        assertEquals("без украшений чат не должен продолжать анимироваться", 0, differingPixels(off, later))
    }
}
