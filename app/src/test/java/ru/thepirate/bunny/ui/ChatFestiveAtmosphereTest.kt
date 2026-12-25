package ru.thepirate.bunny.ui

import android.content.Context
import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import ru.thepirate.bunny.R
import ru.thepirate.bunny.data.ChatMessage
import ru.thepirate.bunny.data.ChatUiController
import ru.thepirate.bunny.data.ConversationState
import ru.thepirate.bunny.data.MessageOutcome
import ru.thepirate.bunny.data.ReplyStats
import ru.thepirate.bunny.ui.theme.BunnyTheme
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Поведение новогоднего оформления: падающий свет за сообщениями и гирлянда на контуре плашки
 * проверяются по реально нарисованным пикселям в светлой и тёмной темах, по нажатиям,
 * прокрутке и остановке кадров, когда экран уходит в фон.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h800dp-xhdpi")
class ChatFestiveAtmosphereTest : RoboComposeTest() {
    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    private companion object {
        const val SWEEP_STEPS = 100
        const val SWEEP_STEP_MS = 300L
    }

    private val density: Float
        get() = context.resources.displayMetrics.density

    private class Palette(
        val background: Color,
        val fill: Color,
        val primary: Color,
        val onSurface: Color,
    )

    private var palette = Palette(Color.White, Color.White, Color.White, Color.Black)

    private class RecordingChat : ChatUiController {
        override val conversations = mutableStateMapOf<String, ConversationState>()
        var sentKey: String? = null
        override fun updateDraft(key: String, text: String) {
            conversations[key] = (conversations[key] ?: ConversationState()).copy(draft = text)
        }
        override fun ensureConversationLoaded(key: String, sessionId: String) = Unit
        override fun loadHistory(key: String, sessionId: String) = Unit
        override fun loadOlder(key: String, sessionId: String) = Unit
        override fun sendMessage(key: String, knownSessionId: String?) { sentKey = key }
        override fun retry(key: String) = Unit
        override fun stop(key: String) = Unit
        override fun repeat(key: String, assistantMessageId: String) = Unit
        override fun newChat(key: String) = Unit
    }

    private class TestLifecycleOwner(initial: Lifecycle.State) : LifecycleOwner {
        private val registry = LifecycleRegistry(this)
        override val lifecycle: Lifecycle get() = registry
        init {
            registry.currentState = initial
        }
        fun moveTo(state: Lifecycle.State) {
            registry.currentState = state
        }
    }

    @Before
    fun resetReplyStats() {
        ReplyStats.resetForTests(context)
    }

    private fun advance(ms: Long) {
        compose.mainClock.advanceTimeBy(ms)
        compose.waitForIdle()
    }

    private fun advanceFrame() {
        compose.mainClock.advanceTimeByFrame()
        compose.waitForIdle()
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

    private fun wrap(darkTheme: Boolean, content: @androidx.compose.runtime.Composable () -> Unit) {
        compose.setContent {
            BunnyTheme(darkTheme = darkTheme) {
                palette = Palette(
                    background = MaterialTheme.colorScheme.background,
                    fill = MaterialTheme.colorScheme.surfaceVariant,
                    primary = MaterialTheme.colorScheme.primary,
                    onSurface = MaterialTheme.colorScheme.onSurface,
                )
                Surface(modifier = Modifier.fillMaxSize(), color = palette.background) {
                    content()
                }
            }
        }
    }

    private fun colorInt(color: Color): Int = android.graphics.Color.rgb(
        (color.red * 255f).roundToInt(),
        (color.green * 255f).roundToInt(),
        (color.blue * 255f).roundToInt(),
    )

    private fun channel(pixel: Int, shift: Int): Int = (pixel shr shift) and 0xFF

    private fun distance(a: Int, b: Int): Float {
        val dr = abs(channel(a, 16) - channel(b, 16))
        val dg = abs(channel(a, 8) - channel(b, 8))
        val db = abs(channel(a, 0) - channel(b, 0))
        return (dr + dg + db) / 3f
    }

    private fun changedPixels(
        a: Bitmap,
        b: Bitmap,
        threshold: Float = 6f,
        where: (Int, Int) -> Boolean = { _, _ -> true },
    ): Int {
        var count = 0
        for (y in 0 until a.height) {
            for (x in 0 until a.width) {
                if (!where(x, y)) continue
                if (distance(a.getPixel(x, y), b.getPixel(x, y)) > threshold) count++
            }
        }
        return count
    }

    private fun isColored(pixel: Int): Boolean {
        val hsv = FloatArray(3)
        android.graphics.Color.colorToHSV(pixel, hsv)
        return hsv[1] > 0.22f && hsv[2] > 0.3f && hsv[1] * hsv[2] > 0.18f
    }

    private fun hueBucket(hue: Float): Int = when {
        hue < 22f || hue >= 330f -> 0
        hue < 75f -> 1
        hue < 170f -> 2
        else -> 3
    }

    private fun chatWithShortMessage(): RecordingChat {
        val chat = RecordingChat()
        chat.conversations["c"] = ConversationState(
            messages = listOf(
                ChatMessage(id = "u1", role = "user", content = "Новогодний вопрос"),
                ChatMessage(
                    id = "a1", role = "assistant", content = "Готово: праздник в чате.",
                    outcome = MessageOutcome.DONE, durationMs = 3000L,
                ),
            ),
        )
        return chat
    }

    private fun checkFallingLight(darkTheme: Boolean) {
        val chat = chatWithShortMessage()
        val festive = mutableStateOf(false)
        compose.mainClock.autoAdvance = false
        wrap(darkTheme) {
            ConversationScreen(
                chat = chat,
                loggedIn = true,
                chatKey = "c",
                sessionId = null,
                onNewChat = {},
                onSessionExpired = {},
                festive = festive.value,
            )
        }
        compose.waitForIdle()
        advance(300L)
        val plain = shot()
        festive.value = true
        advance(1100L)
        val decorated = shot()
        val placeholderTop = compose.onNodeWithText(context.getString(R.string.chat_input_placeholder))
            .fetchSemanticsNode().boundsInRoot.top.toInt()
        val limitY = placeholderTop - 50
        val region = (limitY * decorated.width).coerceAtLeast(1)
        val changed = changedPixels(plain, decorated) { _, y -> y < limitY }
        assertTrue("падающий свет не нарисован в " + (if (darkTheme) "тёмной" else "светлой") + " теме: " + changed, changed > 60)
        assertTrue("свет занимает слишком много места и мешает чтению: " + changed, changed < region / 12)

        val message = compose.onNodeWithText("Готово: праздник в чате.")
            .fetchSemanticsNode().boundsInRoot
        val onSurface = colorInt(palette.onSurface)
        val glyphs = mutableListOf<Int>()
        for (y in message.top.toInt() until message.bottom.toInt()) {
            for (x in message.left.toInt() until message.right.toInt()) {
                if (distance(plain.getPixel(x, y), onSurface) <= 3f) glyphs.add(y * plain.width + x)
            }
        }
        assertTrue("в сообщении не найдены пиксели текста: " + glyphs.size, glyphs.size > 30)
        // За полный цикл каждая частица проходит через строку текста: свет не должен её закрывать.
        var covered = 0
        for (step in 1..SWEEP_STEPS) {
            advance(SWEEP_STEP_MS)
            val frame = shot()
            covered += glyphs.count { index ->
                val x = index % frame.width
                val y = index / frame.width
                distance(frame.getPixel(x, y), plain.getPixel(x, y)) > 2f
            }
        }
        assertEquals("падающий свет перекрыл текст сообщения", 0, covered)
    }

    @Test
    fun fallingLightIsDrawnBehindMessagesInLightTheme() {
        checkFallingLight(darkTheme = false)
    }

    @Test
    fun fallingLightIsDrawnBehindMessagesInDarkTheme() {
        checkFallingLight(darkTheme = true)
    }

    @Test
    fun fallingLightDoesNotInterceptScrollInChat() {
        val chat = RecordingChat()
        chat.conversations["c"] = ConversationState(
            messages = (1..28).map { index ->
                ChatMessage(
                    id = "m" + index,
                    role = "assistant",
                    content = "Сообщение " + index + ": проверка прокрутки за падающим светом.",
                    outcome = MessageOutcome.DONE,
                )
            },
        )
        compose.mainClock.autoAdvance = false
        wrap(darkTheme = false) {
            ConversationScreen(
                chat = chat, loggedIn = true, chatKey = "c", sessionId = null,
                onNewChat = {}, onSessionExpired = {},
            )
        }
        compose.waitForIdle()
        advance(400L)
        val scrollable = compose.onNode(hasScrollAction())
        val before = scrollable.fetchSemanticsNode()
            .config[SemanticsProperties.VerticalScrollAxisRange].value()
        compose.onNodeWithText("Сообщение 28: проверка прокрутки за падающим светом.")
            .performTouchInput { swipeDown() }
        advance(600L)
        val after = scrollable.fetchSemanticsNode()
            .config[SemanticsProperties.VerticalScrollAxisRange].value()
        assertTrue("прокрутка чата не сработала поверх падающего света: " + before + " -> " + after, after > before)
    }

    private data class PlateBox(val left: Int, val top: Int, val right: Int, val bottom: Int)

    /**
     * Границы плашки ввода: строки, где заливка занимает больше половины ширины экрана.
     * Отдельные пиксели цвета заливки в сглаженных буквах подписи под плашкой в расчёт не идут.
     */
    private fun plateBox(bitmap: Bitmap): PlateBox {
        val fill = colorInt(palette.fill)
        val plateRows = (0 until bitmap.height).filter { y ->
            (0 until bitmap.width).count { x -> distance(bitmap.getPixel(x, y), fill) <= 1.5f } > bitmap.width / 2
        }
        assertTrue("плашка ввода не найдена на снимке", plateRows.size > 120)
        val top = plateRows.first()
        val bottom = plateRows.last()
        var left = bitmap.width
        var right = -1
        for (y in top..bottom) {
            for (x in 0 until bitmap.width) {
                if (distance(bitmap.getPixel(x, y), fill) <= 1.5f) {
                    if (x < left) left = x
                    if (x > right) right = x
                }
            }
        }
        assertTrue("плашка ввода слишком узкая", right - left > 500)
        return PlateBox(left, top, right, bottom)
    }

    private fun contourDistance(x: Int, y: Int, box: PlateBox): Float {
        val dx = maxOf(box.left - x, x - box.right, 0).toFloat()
        val dy = maxOf(box.top - y, y - box.bottom, 0).toFloat()
        if (dx > 0f || dy > 0f) return hypot(dx, dy)
        return minOf(x - box.left, box.right - x, y - box.top, box.bottom - y).toFloat()
    }

    private fun showInputBar(
        darkTheme: Boolean,
        chat: RecordingChat,
        onNewChat: () -> Unit,
    ) {
        compose.mainClock.autoAdvance = false
        wrap(darkTheme) {
            ChatInputBar(
                chat = chat,
                key = "c",
                sessionId = null,
                state = ConversationState(draft = "Привет, Bunny!"),
                enabled = true,
                onNewChat = onNewChat,
            )
        }
        compose.waitForIdle()
        advance(900L)
    }

    private fun checkGarland(darkTheme: Boolean) {
        val chat = RecordingChat()
        var newChatClicked = false
        showInputBar(darkTheme, chat) { newChatClicked = true }
        val bitmap = shot()
        val box = plateBox(bitmap)
        val band = 7.5f * density
        var colored = 0
        val buckets = IntArray(4)
        for (y in 0 until bitmap.height) {
            for (x in 0 until bitmap.width) {
                if (contourDistance(x, y, box) > band) continue
                val pixel = bitmap.getPixel(x, y)
                if (!isColored(pixel)) continue
                colored++
                val hsv = FloatArray(3)
                android.graphics.Color.colorToHSV(pixel, hsv)
                buckets[hueBucket(hsv[0])]++
            }
        }
        val themeName = if (darkTheme) "тёмной" else "светлой"
        assertTrue("гирлянда не видна на контуре в " + themeName + " теме: " + colored, colored > 150)
        val hueFamilies = buckets.count { it > 12 }
        assertTrue(
            "в гирлянде меньше трёх цветов в " + themeName + " теме: " + buckets.joinToString(","),
            hueFamilies >= 3,
        )

        val draft = compose.onNodeWithText("Привет, Bunny!").fetchSemanticsNode().boundsInRoot
        var coloredInText = 0
        for (y in draft.top.toInt() + 2 until draft.bottom.toInt() - 2) {
            for (x in draft.left.toInt() + 2 until draft.right.toInt() - 2) {
                if (isColored(bitmap.getPixel(x, y))) coloredInText++
            }
        }
        assertEquals("гирлянда залезла на текст поля ввода", 0, coloredInText)

        compose.onNodeWithText(context.getString(R.string.chat_new_chat)).performClick()
        assertTrue("кнопка нового чата не нажимается под гирляндой", newChatClicked)
        compose.onNodeWithContentDescription(context.getString(R.string.chat_send)).performClick()
        assertEquals("кнопка отправки не нажимается под гирляндой", "c", chat.sentKey)
    }

    @Test
    fun garlandIsVisibleOnInputContourInLightTheme() {
        checkGarland(darkTheme = false)
    }

    @Test
    fun garlandIsVisibleOnInputContourInDarkTheme() {
        checkGarland(darkTheme = true)
    }

    @Test
    fun garlandPulsesSmoothlyWithoutTouchingInputAndButtons() {
        val chat = RecordingChat()
        showInputBar(darkTheme = false, chat = chat) {}
        val box = plateBox(shot())
        val band = 9f * density
        advance(350L)
        val first = shot()
        advance(650L)
        val second = shot()
        val bandChanged = changedPixels(first, second, threshold = 2f) { x, y ->
            contourDistance(x, y, box) <= band
        }
        assertTrue("лампочки гирлянды не меняют яркость: " + bandChanged, bandChanged > 40)
        val outsideChanged = changedPixels(first, second, threshold = 0f) { x, y ->
            contourDistance(x, y, box) > band + 4f
        }
        assertEquals("меняется то, что вне контура плашки: " + outsideChanged + " пикселей", 0, outsideChanged)
        val send = compose.onNodeWithContentDescription(context.getString(R.string.chat_send))
            .fetchSemanticsNode().boundsInRoot
        val probeX = (send.center.x - 14.dp.value * density).toInt()
        val probeY = send.center.y.toInt()
        assertTrue(
            "свечение гирлянды перекрасило кнопку отправки",
            distance(second.getPixel(probeX, probeY), colorInt(palette.primary)) <= 4f,
        )
    }

    @Test
    fun festiveAnimationStopsInBackgroundAndResumes() {
        val owner = TestLifecycleOwner(Lifecycle.State.RESUMED)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            CompositionLocalProvider(LocalLifecycleOwner provides owner) {
                BunnyTheme(darkTheme = true) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.background),
                    ) {
                        FallingLightLayer(modifier = Modifier.fillMaxSize())
                        Box(
                            modifier = Modifier
                                .padding(32.dp)
                                .fillMaxWidth()
                                .height(140.dp),
                        ) {
                            ChatContourGarland(modifier = Modifier.matchParentSize())
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
        advance(700L)
        val moving = shot()
        advance(600L)
        val moved = shot()
        val movingDiff = changedPixels(moving, moved, threshold = 4f)
        assertTrue("анимация не идёт на активном экране: " + movingDiff, movingDiff > 40)

        owner.moveTo(Lifecycle.State.STARTED)
        advanceFrame()
        val stoppedBase = shot()
        advance(1200L)
        val stopped = shot()
        val leaked = changedPixels(stoppedBase, stopped, threshold = 0f)
        assertEquals("анимация продолжает идти в фоне", 0, leaked)

        owner.moveTo(Lifecycle.State.RESUMED)
        // Цикл кадров перезапускается после цикла главного потока, затем идут кадры.
        compose.waitForIdle()
        advanceFrame()
        advance(700L)
        val resumed = shot()
        val resumedDiff = changedPixels(stopped, resumed, threshold = 4f)
        assertTrue("анимация не возобновилась после возврата: " + resumedDiff, resumedDiff > 40)
    }
}
