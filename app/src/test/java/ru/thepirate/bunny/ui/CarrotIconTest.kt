package ru.thepirate.bunny.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import ru.thepirate.bunny.R
import ru.thepirate.bunny.ui.theme.BunnyTheme
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Витрина морковки на экране проверки иконок: шесть образцов от 16 до 96 dp,
 * светлая и тёмная тема, ни одного эмодзи в видимом тексте.
 * Образцы рисуются готовой картинкой game_carrot.png из ресурсов: пиксели крупного
 * образца сверяются с самой картинкой, поэтому обводка или перекраска не пройдут.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w400dp-h1000dp-xhdpi")
class CarrotIconTest {
    @get:Rule
    val host = composeHostRule()

    private val exampleSizes = listOf(16, 24, 32, 48, 64, 96)

    private fun renderIconCheck(darkTheme: Boolean) {
        host.compose.mainClock.autoAdvance = true
        host.compose.setContent {
            BunnyTheme(darkTheme = darkTheme) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    IconCheckScreen()
                }
            }
        }
        host.compose.waitForIdle()
    }

    private fun assertCarrotShowcase() {
        val nodes = host.compose.onAllNodesWithTag(CARROT_SAMPLE_TAG).fetchSemanticsNodes()
        assertEquals(
            "на витрине шесть образцов морковки: 16, 24, 32, 48, 64 и 96 dp",
            6,
            nodes.size,
        )
        listOf("16 dp", "24 dp", "32 dp", "48 dp", "64 dp", "96 dp").forEach { label ->
            assertEquals(
                "образец «" + label + "»",
                1,
                host.compose.onAllNodesWithText(label).fetchSemanticsNodes().size,
            )
        }
        val density = host.compose.activity.resources.displayMetrics.density
        val widths = nodes.map { (it.boundsInRoot.width / density).roundToInt() }.sorted()
        assertEquals("размеры образцов 16-96 dp не меняются", exampleSizes, widths)
        assertEquals(
            "в видимом тексте нет эмодзи-морковки",
            0,
            host.compose.onAllNodes(
                SemanticsMatcher("visible text with carrot emoji") { node ->
                    node.config.getOrNull(SemanticsProperties.Text)
                        ?.any { it.text.contains("\uD83E\uDD55") } == true
                },
            ).fetchSemanticsNodes().size,
        )
    }

    /** Крупный образец 96 dp на тёмной подложке обязан совпадать с картинкой game_carrot.png. */
    private fun assertLargeSampleIsAssetPicture() {
        val nodes = host.compose.onAllNodesWithTag(CARROT_SAMPLE_TAG).fetchSemanticsNodes()
        val large = nodes.maxByOrNull { it.boundsInRoot.width } ?: error("нет образца морковки")
        val bounds = large.boundsInRoot
        val width = bounds.width.roundToInt()
        val height = bounds.height.roundToInt()
        val view = host.compose.activity.window.decorView
        val screen = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(screen))
        val rendered = Bitmap.createBitmap(
            screen,
            bounds.left.roundToInt(),
            bounds.top.roundToInt(),
            width,
            height,
        )
        val asset = BitmapFactory.decodeResource(
            host.compose.activity.resources,
            R.drawable.game_carrot,
        )
        val scaled = Bitmap.createScaledBitmap(asset, width, height, true)
        val background = Color.rgb(0x1B, 0x1B, 0x1F)
        var diffSum = 0.0
        var maxDiff = 0
        var carrotPixels = 0
        for (y in 0 until height) {
            for (x in 0 until width) {
                val source = scaled.getPixel(x, y)
                val alpha = Color.alpha(source) / 255.0
                val expectedRed = (Color.red(background) * (1 - alpha) + Color.red(source) * alpha).roundToInt()
                val expectedGreen = (Color.green(background) * (1 - alpha) + Color.green(source) * alpha).roundToInt()
                val expectedBlue = (Color.blue(background) * (1 - alpha) + Color.blue(source) * alpha).roundToInt()
                val actual = rendered.getPixel(x, y)
                val diff = maxOf(
                    abs(Color.red(actual) - expectedRed),
                    abs(Color.green(actual) - expectedGreen),
                    abs(Color.blue(actual) - expectedBlue),
                )
                diffSum += diff
                if (diff > maxDiff) maxDiff = diff
                if (alpha > 0.05) carrotPixels++
            }
        }
        val meanDiff = diffSum / (width * height)
        assertTrue(
            "образец совпадает с картинкой game_carrot.png: среднее расхождение " + meanDiff,
            meanDiff < 2.0,
        )
        assertTrue(
            "ни одна точка не перекрашена и не обведена: максимальное расхождение " + maxDiff,
            maxDiff <= 12,
        )
        assertTrue(
            "на образце видна морковка, а не пустой фон: " + carrotPixels + " из " + (width * height),
            carrotPixels > width * height / 6,
        )
    }

    @Test
    fun iconCheckShowsGameCarrotPictureInLightTheme() {
        renderIconCheck(darkTheme = false)
        assertCarrotShowcase()
        assertLargeSampleIsAssetPicture()
    }

    @Test
    fun iconCheckShowsGameCarrotPictureInDarkTheme() {
        renderIconCheck(darkTheme = true)
        assertCarrotShowcase()
        assertLargeSampleIsAssetPicture()
    }
}
