package ru.thepirate.bunny.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.test.core.app.ApplicationProvider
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
 * Скрепка в кнопке прикрепления файлов: в одноцветном виде нити не сливаются в пятно.
 * Проверяется настоящее изображение кнопки: на поперечном срезе кадра должно быть видно
 * не меньше трёх отдельных нитей, у сплошного пятна на срезе одна полоса.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w400dp-h1000dp-xhdpi")
class PaperclipIconTest {
    @get:Rule
    val host = composeHostRule()

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    @Test
    fun attachButtonIconKeepsSeparateStrands() {
        host.compose.mainClock.autoAdvance = true
        host.compose.setContent {
            BunnyTheme(darkTheme = false) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    AttachButton(enabled = true, onAttachment = {})
                }
            }
        }
        host.compose.waitForIdle()

        val bounds = host.compose
            .onNodeWithContentDescription(context.getString(R.string.attachment_attach))
            .fetchSemanticsNode()
            .boundsInRoot
        val view = host.compose.activity.window.decorView
        val screen = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(screen))
        val left = bounds.left.roundToInt()
        val top = bounds.top.roundToInt()
        val width = bounds.width.roundToInt()
        val height = bounds.height.roundToInt()
        val background = screen.getPixel(left, top)
        var strands = 0
        for (y in 0 until height) {
            var runs = 0
            var inside = false
            for (x in 0 until width) {
                val ink = differs(screen.getPixel(left + x, top + y), background)
                if (ink && !inside) runs++
                inside = ink
            }
            if (runs > strands) strands = runs
        }

        assertTrue(
            "скрепка в кнопке прикрепления не сливается в пятно: отдельных нитей на срезе " + strands,
            strands >= 3,
        )
    }

    private fun differs(pixel: Int, background: Int): Boolean {
        val delta = maxOf(
            abs(Color.red(pixel) - Color.red(background)),
            abs(Color.green(pixel) - Color.green(background)),
            abs(Color.blue(pixel) - Color.blue(background)),
        )
        return delta > 40
    }
}
