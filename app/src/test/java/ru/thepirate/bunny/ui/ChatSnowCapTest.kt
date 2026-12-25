package ru.thepirate.bunny.ui

import android.content.Context
import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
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
import ru.thepirate.bunny.data.ChatUiController
import ru.thepirate.bunny.data.ConversationState
import ru.thepirate.bunny.data.ReplyStats
import ru.thepirate.bunny.ui.theme.BunnyTheme
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Снег на верхней кромке плашки ввода: вырастает в небольшие горки, не закрывает текст и кнопки,
 * сбрасывается после отправки, накапливается заново и не перекрывается гирляндой.
 * Геометрия снега проверяется на слое без гирлянды, чтобы ореолы лампочек не мешали замеру.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h800dp-xhdpi")
class ChatSnowCapTest : RoboComposeTest() {
    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    private val density: Float
        get() = context.resources.displayMetrics.density

    private var fill = Color.White
    private var primary = Color.White
    private var onSurface = Color.Black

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

    private fun advance(ms: Long) {
        compose.mainClock.advanceTimeBy(ms)
        compose.waitForIdle()
    }

    @androidx.compose.runtime.Composable
    private fun colors() {
        fill = MaterialTheme.colorScheme.surfaceVariant
        primary = MaterialTheme.colorScheme.primary
        onSurface = MaterialTheme.colorScheme.onSurface
    }

    /** Плашка с одним слоем снега: без гирлянды и без содержимого, чтобы замерять только снег. */
    private fun showSnowOnly(darkTheme: Boolean, sending: MutableState<Boolean>) {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            BunnyTheme(darkTheme = darkTheme) {
                colors()
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    Column(modifier = Modifier.fillMaxSize()) {
                        Spacer(modifier = Modifier.weight(1f))
                        Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp)) {
                            Surface(
                                modifier = Modifier.fillMaxWidth().height(96.dp),
                                shape = RoundedCornerShape(26.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                border = bunnyHairlineBorder(),
                            ) {}
                            ChatSnowCap(
                                sending = sending.value,
                                modifier = Modifier.matchParentSize(),
                                cornerRadius = 26.dp,
                            )
                        }
                        Spacer(modifier = Modifier.height(40.dp))
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    /** Настоящая плашка ввода внизу экрана, как в чате. */
    private fun showBar(
        darkTheme: Boolean,
        chat: RecordingChat,
        festive: MutableState<Boolean>,
        onNewChat: () -> Unit = {},
    ) {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            BunnyTheme(darkTheme = darkTheme) {
                colors()
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    Column(modifier = Modifier.fillMaxSize()) {
                        Spacer(modifier = Modifier.weight(1f))
                        ChatInputBar(
                            chat = chat,
                            key = "c",
                            sessionId = null,
                            state = chat.conversations["c"] ?: ConversationState(),
                            enabled = true,
                            onNewChat = onNewChat,
                            festive = festive.value,
                        )
                    }
                }
            }
        }
        compose.waitForIdle()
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

    /** Границы плашки ввода по заливке: left, top, right, bottom. */
    private fun plateBox(bitmap: Bitmap): IntArray {
        val fillInt = colorInt(fill)
        val rows = (0 until bitmap.height).filter { y ->
            (0 until bitmap.width).count { x -> distance(bitmap.getPixel(x, y), fillInt) <= 1.5f } > bitmap.width / 2
        }
        assertTrue("плашка ввода не найдена на снимке", rows.size > 120)
        var left = bitmap.width
        var right = -1
        for (y in rows.first()..rows.last()) {
            for (x in 0 until bitmap.width) {
                if (distance(bitmap.getPixel(x, y), fillInt) <= 1.5f) {
                    if (x < left) left = x
                    if (x > right) right = x
                }
            }
        }
        return intArrayOf(left, rows.first(), right, rows.last())
    }

    private fun isSnow(pixel: Int, darkTheme: Boolean): Boolean =
        distance(pixel, colorInt(snowColor(darkTheme))) <= 2.5f

    private fun isColored(pixel: Int): Boolean {
        val hsv = FloatArray(3)
        android.graphics.Color.colorToHSV(pixel, hsv)
        return hsv[1] > 0.22f && hsv[2] > 0.3f && hsv[1] * hsv[2] > 0.18f
    }

    /** Верхняя точка снега в столбце x над плашкой или -1, если снега нет. */
    private fun snowTop(bitmap: Bitmap, box: IntArray, x: Int, darkTheme: Boolean): Int {
        for (y in box[1] - (14 * density).toInt() until box[1] - 1) {
            if (isSnow(bitmap.getPixel(x, y), darkTheme)) return y
        }
        return -1
    }

    /** Число пикселей снега в полосе над верхней кромкой и на самой кромке. */
    private fun snowPixels(bitmap: Bitmap, box: IntArray, darkTheme: Boolean): Int {
        var count = 0
        for (y in box[1] - (14 * density).toInt()..box[1] + 2) {
            for (x in box[0]..box[2]) {
                if (isSnow(bitmap.getPixel(x, y), darkTheme)) count++
            }
        }
        return count
    }

    private class SnowFrame(val bare: Bitmap, val full: Bitmap, val box: IntArray)

    private fun fullSnow(darkTheme: Boolean, sending: MutableState<Boolean>): SnowFrame {
        showSnowOnly(darkTheme, sending)
        advance(100L)
        val bare = shot()
        val box = plateBox(bare)
        advance(FULL_SNOW_MS)
        return SnowFrame(bare, shot(), box)
    }

    private fun chatWithDraft(): RecordingChat {
        val chat = RecordingChat()
        chat.conversations["c"] = ConversationState(draft = "Привет, Bunny!")
        return chat
    }

    private fun checkDrifts(darkTheme: Boolean) {
        val frame = fullSnow(darkTheme, mutableStateOf(false))
        val box = frame.box
        val radius = (26 * density).toInt()
        val heights = (box[0] + radius..box[2] - radius step 4).map { x ->
            val top = snowTop(frame.full, box, x, darkTheme)
            if (top < 0) 0f else (box[1] - top) / density
        }
        val themeName = if (darkTheme) "тёмной" else "светлой"
        assertTrue(
            "снег должен лежать по всей верхней кромке в " + themeName + " теме",
            heights.count { it > 0f } > heights.size * 9 / 10,
        )
        assertTrue("снег должен лежать сплошным слоем: минимум " + heights.min(), heights.min() >= 0.5f)
        assertTrue("горки должны быть небольшими: максимум " + heights.max(), heights.max() in 4f..10.5f)
        var peaks = 0
        var lastPeak = -100
        heights.forEachIndexed { index, height ->
            val before = heights.getOrElse(index - 1) { 0f }
            val after = heights.getOrElse(index + 1) { 0f }
            if (height > 3f && height >= before && height > after && index - lastPeak > 10) {
                peaks++
                lastPeak = index
            }
        }
        assertTrue("на кромке должно быть несколько горок: " + peaks, peaks >= 3)
        // На скруглениях углов снег лежит ниже верхней кромки, поэтому внутри проверяется прямая часть.
        var inside = 0
        for (y in box[1] + (4 * density).toInt()..box[3] + (20 * density).toInt()) {
            for (x in box[0] + radius..box[2] - radius) {
                if (isSnow(frame.full.getPixel(x, y), darkTheme)) inside++
            }
        }
        assertEquals("снег оказался внутри плашки или под ней", 0, inside)
        assertEquals("без снега плашка должна быть пустой", 0, snowPixels(frame.bare, box, darkTheme))
    }

    @Test
    fun snowBuildsSmallDriftsOnTopOfInputInLightTheme() {
        checkDrifts(darkTheme = false)
    }

    @Test
    fun snowBuildsSmallDriftsOnTopOfInputInDarkTheme() {
        checkDrifts(darkTheme = true)
    }

    @Test
    fun snowGrowsGraduallyOverTime() {
        showSnowOnly(darkTheme = false, sending = mutableStateOf(false))
        advance(100L)
        val box = plateBox(shot())
        val counts = listOf(2_000L, 8_000L, 6_000L, 6_000L).map { step ->
            advance(step)
            snowPixels(shot(), box, darkTheme = false)
        }
        assertTrue("снег должен накапливаться постепенно: " + counts, counts[0] < counts[1])
        assertTrue("снег должен накапливаться постепенно: " + counts, counts[1] < counts[2])
        assertTrue("снег не должен убывать: " + counts, counts[2] <= counts[3])
        assertTrue("в начале снега почти нет: " + counts, counts[0] < counts[3] / 4)
    }

    @Test
    fun snowDoesNotCoverTextAndButtonsStayClickable() {
        val chat = chatWithDraft()
        var newChatClicked = false
        val festive = mutableStateOf(false)
        showBar(darkTheme = false, chat, festive) { newChatClicked = true }
        advance(100L)
        val bare = shot()
        festive.value = true
        advance(FULL_SNOW_MS)
        val bitmap = shot()
        val text = compose.onNodeWithText("Привет, Bunny!").fetchSemanticsNode().boundsInRoot
        val textColor = colorInt(onSurface)
        var glyphs = 0
        var changed = 0
        for (y in text.top.toInt()..text.bottom.toInt()) {
            for (x in text.left.toInt() until text.right.toInt() - (8 * density).toInt()) {
                val base = bare.getPixel(x, y)
                if (distance(base, textColor) <= 3f) {
                    glyphs++
                    if (bitmap.getPixel(x, y) != base) changed++
                }
            }
        }
        assertTrue("в поле ввода не найдены пиксели текста: " + glyphs, glyphs > 50)
        assertEquals("снег изменил пиксели текста поля ввода", 0, changed)
        compose.onNodeWithText(context.getString(R.string.chat_new_chat)).performClick()
        assertTrue("кнопка нового чата не нажимается под снегом", newChatClicked)
        compose.onNodeWithContentDescription(context.getString(R.string.chat_send)).performClick()
        assertEquals("кнопка отправки не нажимается под снегом", "c", chat.sentKey)
    }

    private fun checkShed(darkTheme: Boolean) {
        val sending = mutableStateOf(false)
        val frame = fullSnow(darkTheme, sending)
        val full = snowPixels(frame.full, frame.box, darkTheme)
        assertTrue("снег не накопился: " + full, full > 500)
        sending.value = true
        // Сброс запускается на текущем времени часов, затем идут кадры сползания.
        compose.waitForIdle()
        advance(150L)
        val mid = snowPixels(shot(), frame.box, darkTheme)
        assertTrue("снег должен сползать постепенно: " + mid + " из " + full, mid in (full / 4)..(full * 9 / 10))
        advance(500L)
        assertEquals("после отправки снег должен быть сброшен", 0, snowPixels(shot(), frame.box, darkTheme))
        sending.value = false
        compose.waitForIdle()
        advance(FULL_SNOW_MS)
        val again = snowPixels(shot(), frame.box, darkTheme)
        assertTrue("снег должен накапливаться заново: " + again + " из " + full, again > full / 2)
    }

    @Test
    fun snowIsShedAfterSendingInLightTheme() {
        checkShed(darkTheme = false)
    }

    @Test
    fun snowIsShedAfterSendingInDarkTheme() {
        checkShed(darkTheme = true)
    }

    private fun checkGarlandUnderSnow(darkTheme: Boolean) {
        val chat = chatWithDraft()
        val festive = mutableStateOf(false)
        showBar(darkTheme, chat, festive)
        advance(100L)
        val box = plateBox(shot())
        festive.value = true
        advance(FULL_SNOW_MS)
        val bitmap = shot()
        // На самой кромке, где лежат провод и лампочки, под снегом не должно быть ничего лишнего.
        val radius = (26 * density).toInt()
        var body = 0
        var covered = 0
        for (x in box[0] + radius..box[2] - radius) {
            for (y in box[1] - 3..box[1] + 1) {
                body++
                if (!isSnow(bitmap.getPixel(x, y), darkTheme)) covered++
            }
        }
        assertTrue("снег должен лежать на верхней кромке: " + body, body > 2000)
        assertEquals("гирлянда перекрывает снег: " + covered + " пикселей из " + body, 0, covered)
        var colored = 0
        for (y in box[3] - (6 * density).toInt()..box[3] + (6 * density).toInt()) {
            for (x in box[0]..box[2]) {
                if (isColored(bitmap.getPixel(x, y))) colored++
            }
        }
        assertTrue("гирлянда должна оставаться видимой под плашкой: " + colored, colored > 150)
    }

    @Test
    fun garlandDoesNotCoverSnowInLightTheme() {
        checkGarlandUnderSnow(darkTheme = false)
    }

    @Test
    fun garlandDoesNotCoverSnowInDarkTheme() {
        checkGarlandUnderSnow(darkTheme = true)
    }

    private companion object {
        const val FULL_SNOW_MS = 21_000L
    }
}
