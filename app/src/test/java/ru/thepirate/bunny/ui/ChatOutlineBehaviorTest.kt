package ru.thepirate.bunny.ui

import android.content.Context
import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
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
import ru.thepirate.bunny.data.ChatMessage
import ru.thepirate.bunny.data.ConversationState
import ru.thepirate.bunny.data.MessageOutcome
import ru.thepirate.bunny.data.PcStatus
import ru.thepirate.bunny.data.ReplyStats
import ru.thepirate.bunny.ui.theme.BunnyTheme
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Контур чата проверяется по реально нарисованным пикселям при xhdpi (плотность 2):
 * волосяная рамка поля ввода занимает ровно один пиксель вместо прежних трёх,
 * цвет мягче полного цвета схемы, но рамка остаётся заметной на фоне в обеих темах.
 * Тени и ореола снаружи плашки нет.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h800dp-xhdpi")
class ChatOutlineBehaviorTest : RoboComposeTest() {
    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    private val density: Float
        get() = context.resources.displayMetrics.density

    private data class Palette(
        val background: Color,
        val fill: Color,
        val cardFill: Color,
        val outline: Color,
        val primary: Color,
    )

    private var palette = Palette(Color.White, Color.White, Color.White, Color.White, Color.White)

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

    private fun show(darkTheme: Boolean, content: @androidx.compose.runtime.Composable () -> Unit) {
        compose.setContent {
            BunnyTheme(darkTheme = darkTheme) {
                palette = Palette(
                    background = MaterialTheme.colorScheme.background,
                    fill = MaterialTheme.colorScheme.surfaceVariant,
                    cardFill = MaterialTheme.colorScheme.surfaceContainerLow,
                    outline = MaterialTheme.colorScheme.outlineVariant,
                    primary = MaterialTheme.colorScheme.primary,
                )
                Surface(modifier = Modifier.fillMaxSize(), color = palette.background) {
                    content()
                }
            }
        }
        settle()
    }

    private fun showInput(darkTheme: Boolean, draft: String) {
        val chat = FakeChatUiController()
        show(darkTheme) {
            ChatInputBar(
                chat = chat,
                key = "c",
                sessionId = null,
                state = ConversationState(draft = draft),
                enabled = true,
                onNewChat = {},
                festive = false,
            )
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

    private fun rgba(pixel: Int): String =
        "(" + channel(pixel, 16) + "," + channel(pixel, 8) + "," + channel(pixel, 0) + ")"

    /** Полоса пикселей рамки на горизонтальной линии через текст поля ввода. */
    private fun inputBand(bitmap: Bitmap, draft: String): List<Int> {
        val label = if (draft.isEmpty()) context.getString(R.string.chat_input_placeholder) else draft
        val y = compose.onNodeWithText(label, useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot.center.y.toInt()
        val bg = colorInt(palette.background)
        val fill = colorInt(palette.fill)
        var x = 0
        while (x < bitmap.width && distance(bitmap.getPixel(x, y), bg) <= 2f) x++
        assertTrue("рамка поля ввода не найдена на снимке", x < bitmap.width)
        val edgeX = x
        // Снаружи плашки, прямо у волосяной линии, нет тени или ореола.
        for (probe in 1..3) {
            val px = edgeX - probe
            if (px >= 0) {
                assertTrue(
                    "снаружи плашки есть тень или ореол: x=" + px + " " + rgba(bitmap.getPixel(px, y)),
                    distance(bitmap.getPixel(px, y), bg) <= 1f,
                )
            }
        }
        val band = mutableListOf<Int>()
        while (x < bitmap.width && distance(bitmap.getPixel(x, y), fill) > 1f) {
            band.add(bitmap.getPixel(x, y))
            x++
        }
        return band
    }

    /** Вертикальная полоса рамки под плашкой поля ввода и чистота фона сразу под ней. */
    private fun inputBottomBand(bitmap: Bitmap): List<Int> {
        val send = compose.onNodeWithContentDescription(context.getString(R.string.chat_send))
            .fetchSemanticsNode()
        val cx = send.boundsInRoot.center.x.toInt()
        val bg = colorInt(palette.background)
        val fill = colorInt(palette.fill)
        var y = send.boundsInRoot.bottom.toInt() + 1
        var lastInk = -1
        while (y < bitmap.height) {
            if (distance(bitmap.getPixel(cx, y), bg) <= 2f) break
            lastInk = y
            y++
        }
        assertTrue("нижняя рамка поля ввода не найдена", lastInk > 0)
        val band = mutableListOf<Int>()
        var yy = lastInk
        while (yy >= 0 && distance(bitmap.getPixel(cx, yy), fill) > 1f) {
            band.add(0, bitmap.getPixel(cx, yy))
            yy--
        }
        for (probe in 0..2) {
            val py = lastInk + 1 + probe
            if (py < bitmap.height) {
                assertTrue(
                    "под плашкой осталась тень: y=" + py + " " + rgba(bitmap.getPixel(cx, py)),
                    distance(bitmap.getPixel(cx, py), bg) <= 1f,
                )
            }
        }
        return band
    }

    private fun assertHairline(band: List<Int>, place: String) {
        assertEquals(
            "рамка " + place + " должна быть волосяной и занимать один пиксель: " +
                band.joinToString(" ") { rgba(it) },
            1,
            band.size,
        )
        val dp = band.size / density
        assertTrue("толщина рамки " + place + " меньше 1 dp: " + dp, dp < 0.75f)
    }

    private fun assertSoftNeutral(pixel: Int) {
        val fill = colorInt(palette.fill)
        val full = distance(colorInt(palette.outline), fill)
        val actual = distance(pixel, fill)
        assertTrue("рамка заметна на плашке: " + rgba(pixel), actual > 3f)
        assertTrue(
            "рамка мягче полного outlineVariant: " + actual + " из " + full + " " + rgba(pixel),
            actual <= full * 0.85f,
        )
        val contrast = distance(pixel, colorInt(palette.background))
        assertTrue("плашка не потеряла контраст с фоном: " + contrast, contrast >= 8f)
    }

    private fun assertSoftAccent(pixel: Int) {
        val fill = colorInt(palette.fill)
        val full = distance(colorInt(palette.primary), fill)
        val coverage = distance(pixel, fill) / full
        assertTrue("акцентная рамка остаётся заметной: " + coverage, coverage >= 0.22f)
        assertTrue("акцентная рамка мягче прежних 55 %: " + coverage + " " + rgba(pixel), coverage <= 0.48f)
        assertTrue(
            "акцентная рамка сохраняет синий акцент темы: " + rgba(pixel),
            channel(pixel, 0) > channel(pixel, 16),
        )
    }

    private fun assertCleanBackgroundAtRow(bitmap: Bitmap, y: Int, fromX: Int, bg: Int, fill: Int): List<Int> {
        var x = fromX
        while (x < bitmap.width && distance(bitmap.getPixel(x, y), bg) <= 2f) x++
        assertTrue("рамка карточки не найдена: y=" + y, x < bitmap.width)
        val band = mutableListOf<Int>()
        while (x < bitmap.width && distance(bitmap.getPixel(x, y), fill) > 1f) {
            band.add(bitmap.getPixel(x, y))
            x++
        }
        return band
    }

    @Test
    fun lightNeutralInputFrameIsHairlineAndSoftButVisible() {
        showInput(darkTheme = false, draft = "")
        val bitmap = shot()
        val horizontal = inputBand(bitmap, "")
        assertHairline(horizontal, "слева")
        assertSoftNeutral(horizontal[0])
        val vertical = inputBottomBand(bitmap)
        assertHairline(vertical, "снизу")
        assertSoftNeutral(vertical[0])
    }

    @Test
    fun darkNeutralInputFrameIsHairlineAndSoftButVisible() {
        showInput(darkTheme = true, draft = "")
        val bitmap = shot()
        val horizontal = inputBand(bitmap, "")
        assertHairline(horizontal, "слева")
        assertSoftNeutral(horizontal[0])
        val vertical = inputBottomBand(bitmap)
        assertHairline(vertical, "снизу")
        assertSoftNeutral(vertical[0])
    }

    @Test
    fun lightActiveInputFrameKeepsAccentButBecomesSofter() {
        showInput(darkTheme = false, draft = "Привет, Bunny")
        val horizontal = inputBand(shot(), "Привет, Bunny")
        assertHairline(horizontal, "активного поля слева")
        assertSoftAccent(horizontal[0])
    }

    @Test
    fun darkActiveInputFrameKeepsAccentButBecomesSofter() {
        showInput(darkTheme = true, draft = "Привет, Bunny")
        val horizontal = inputBand(shot(), "Привет, Bunny")
        assertHairline(horizontal, "активного поля слева")
        assertSoftAccent(horizontal[0])
    }

    @Test
    fun chatCardsUseHairlineOutlineInLightTheme() {
        val chat = FakeChatUiController()
        chat.conversations["c"] = ConversationState(
            draft = "",
            messages = listOf(
                ChatMessage(
                    id = "a1",
                    role = "assistant",
                    content = "Готово. Отчёт собран.\n" +
                        "<deliver-assets>\n" +
                        "<media role=\"deliverable\" type=\"file\" src=\"/work/report.pdf\" name=\"report.pdf\" caption=\"Отчёт\" />\n" +
                        "</deliver-assets>",
                    outcome = MessageOutcome.DONE,
                    durationMs = 5000L,
                ),
            ),
        )
        show(darkTheme = false) {
            ConversationScreen(
                chat = chat,
                loggedIn = true,
                chatKey = "c",
                sessionId = null,
                onNewChat = null,
                onSessionExpired = {},
                banner = {
                    PcStatusCard(
                        status = PcStatus.Offline,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        onAction = {},
                    )
                },
                festive = false,
            )
        }
        val bitmap = shot()
        val bg = colorInt(palette.background)
        val cardFill = colorInt(palette.cardFill)
        val pcY = compose.onNodeWithText(context.getString(R.string.pc_status_offline_label))
            .fetchSemanticsNode().boundsInRoot.center.y.toInt()
        val pcBand = assertCleanBackgroundAtRow(bitmap, pcY, 0, bg, cardFill)
        assertHairline(pcBand, "карточки статуса ПК")
        val fileY = compose.onNodeWithText("report.pdf", useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot.center.y.toInt()
        val fileBand = assertCleanBackgroundAtRow(bitmap, fileY, 0, bg, cardFill)
        assertHairline(fileBand, "карточки файла")
    }
}
