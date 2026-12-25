package ru.thepirate.bunny.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.onAllNodesWithText
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import ru.thepirate.bunny.R
import ru.thepirate.bunny.ui.theme.BunnyTheme
import java.io.File

/**
 * Снимки экрана проверки иконок: весь набор в светлой и тёмной теме.
 * Экран рисуется в высоком окне целиком и режется на кадры, чтобы набор можно было
 * рассмотреть глазами: края, толщину контура, вырезы и читаемость в малом размере.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w400dp-h9000dp-xhdpi")
class IconCheckScreensTest {
    @get:Rule
    val host = composeHostRule()

    @Test
    fun iconCheckInLightTheme() {
        capture(darkTheme = false)
    }

    @Test
    fun iconCheckInDarkTheme() {
        capture(darkTheme = true)
    }

    private fun capture(darkTheme: Boolean) {
        host.compose.mainClock.autoAdvance = true
        host.compose.setContent {
            BunnyTheme(darkTheme = darkTheme) {
                Surface(modifier = Modifier.fillMaxSize()) { IconCheckScreen() }
            }
        }
        host.compose.waitForIdle()
        assertEveryIconOfTheSetIsShown()
        val view = host.compose.activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        val dir = File(moduleDir(), "build/reports/icon-check")
        dir.mkdirs()
        val theme = if (darkTheme) "dark" else "light"
        val slice = 2600
        var index = 1
        var top = 0
        while (top < bitmap.height) {
            val height = minOf(slice, bitmap.height - top)
            val part = Bitmap.createBitmap(bitmap, 0, top, bitmap.width, height)
            File(dir, "icon-check-" + theme + "-" + index + ".png").outputStream().use {
                part.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
            top += height
            index++
        }
    }

    /** На экране есть подпись каждой иконки набора: набор не потерялся при перерисовке. */
    private fun assertEveryIconOfTheSetIsShown() {
        ChatIcons.all.forEach { glyph ->
            val name = host.text(glyph.nameRes)
            val shown = host.compose.onAllNodesWithText(name).fetchSemanticsNodes().size
            assertTrue("на экране проверки нет иконки «" + name + "»", shown > 0)
        }
        // В наборе 38 иконок: морковка в него не входит, это готовая картинка R.drawable.game_carrot.
        assertTrue("в наборе 38 иконок, найдено " + ChatIcons.all.size, ChatIcons.all.size >= 38)
        assertTrue(
            "морковка осталась готовой картинкой",
            host.compose.onAllNodesWithText(host.text(R.string.icon_name_carrot)).fetchSemanticsNodes().isNotEmpty(),
        )
    }

    private fun moduleDir(): File = listOf(File("."), File("app")).first { File(it, "src/main/res").isDirectory }
}
