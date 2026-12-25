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
import ru.thepirate.bunny.data.ChatToolCall
import ru.thepirate.bunny.data.ConversationState
import ru.thepirate.bunny.data.MessageOutcome
import ru.thepirate.bunny.data.ReplyStats
import ru.thepirate.bunny.ui.theme.BunnyTheme
import java.io.File
import java.io.FileOutputStream

/** Локальные снимки вопроса, ответа и служебных плашек в светлой и тёмной теме. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h1280dp-xxhdpi")
class MessageTagsScreenshotTest : RoboComposeTest() {
    private val context: Context
        get() = ApplicationProvider.getApplicationContext()
    private val taskId = "mvs_0123456789abcdef0123456789abcdef"

    @Before
    fun resetReplyStats() {
        ReplyStats.resetForTests(context)
    }

    private val args = """
        {"mode":"questionnaire","title":"Подтверждение входа","steps":[
          {"id":"approve","header":"Подтверждение входа",
           "question":"Открой ссылку и подтверди доступ к подписке. Что произошло?",
           "description":"Код живёт 10 минут.",
           "options":[
             {"label":"Подтвердил, всё ок","recommended":true,"description":"Токен сохранён"},
             {"label":"Ссылка не открывается","description":"Выдам новый код"},
             {"label":"Отмена"}]}
        ]}
    """.trimIndent()

    private fun show(darkTheme: Boolean) {
        val chat = FakeChatUiController()
        chat.conversations["c"] = ConversationState(
            historyLoaded = true,
            messages = listOf(
                ChatMessage(
                    id = "u1",
                    role = "user",
                    content = "<user-provided-context>\nПользователь выделил абзац про сборку\n</user-provided-context>\n" +
                        "Объясни, что здесь не так",
                    timestampMs = 1_000L,
                ),
                ChatMessage(
                    id = "a1",
                    role = "assistant",
                    content = "**Готово.** Пример кода \u0060npm ci\u0060 и ссылка [задача по сборке](#bunny/task/$taskId).\n" +
                        "<system-reminder>Правила проекта обновлены</system-reminder>\n" +
                        "<какой-то-тег>Служебные данные без разметки</какой-то-тег>\n" +
                        "<deliver-assets><media role=\"deliverable\" type=\"file\" src=\"/tmp/report.pdf\" name=\"report.pdf\" caption=\"Итоговый отчёт\" /></deliver-assets>",
                    timestampMs = 2_000L,
                    durationMs = 6_000L,
                    streaming = false,
                    outcome = MessageOutcome.DONE,
                    toolCalls = listOf(ChatToolCall("tc-ask", "ask_user", "done", args)),
                ),
                ChatMessage(
                    id = "u2",
                    role = "user",
                    content = "<questionnaire-response>\n" +
                        "  <requestId>ask_1</requestId>\n  <schemaVersion>2</schemaVersion>\n" +
                        "  <submittedAt>12</submittedAt>\n  <mode>questionnaire</mode>\n" +
                        "  <answers><answer><stepId>approve</stepId><selectedOptions><item>opt1</item></selectedOptions></answer></answers>\n" +
                        "</questionnaire-response>\n\n" +
                        "Q: Открой ссылку и подтверди доступ к подписке. Что произошло?  \n" +
                        "A: Подтвердил, всё ок",
                    timestampMs = 3_000L,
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
        return File(module, "build/reports/message-tags").apply { mkdirs() }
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
    fun lightThemeMessageTagsScreenshot() {
        show(darkTheme = false)
        save("message-tags-light.png")
    }

    @Test
    fun darkThemeMessageTagsScreenshot() {
        show(darkTheme = true)
        save("message-tags-dark.png")
    }
}
