package ru.thepirate.bunny.ui

import android.content.Context
import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import ru.thepirate.bunny.R
import ru.thepirate.bunny.data.ReplyStats
import ru.thepirate.bunny.ui.theme.BunnyTheme
import java.io.File
import java.io.FileOutputStream

/**
 * Локальные снимки мини-игры и её витрины в светлой и тёмной теме.
 * Тест сам рисует экран в Robolectric и складывает PNG в build/game-snapshots,
 * поэтому снимки всегда соответствуют текущему коду.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h800dp-xhdpi")
class GameSnapshotsTest : RoboComposeTest() {
    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    @Before
    fun resetStats() {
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

    private fun label(dir: GameDir): String = context.getString(
        when (dir) {
            GameDir.UP -> R.string.chat_game_up
            GameDir.DOWN -> R.string.chat_game_down
            GameDir.LEFT -> R.string.chat_game_left
            GameDir.RIGHT -> R.string.chat_game_right
        },
    )

    private fun settle() {
        repeat(2) {
            compose.mainClock.advanceTimeByFrame()
            compose.waitForIdle()
        }
    }

    private fun renderGame(darkTheme: Boolean, moves: List<GameDir>): Bitmap {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            BunnyTheme(darkTheme = darkTheme) {
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                        BunnyCard(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                            padding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                        ) {
                            CarrotCatchGame(onClose = {}, modifier = Modifier, seed = GAME_SEED)
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
        settle()
        moves.forEach { dir ->
            compose.onNodeWithContentDescription(label(dir)).performClick()
            settle()
        }
        return shot()
    }

    private fun renderShowcase(darkTheme: Boolean): Bitmap {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            BunnyTheme(darkTheme = darkTheme) {
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                    ) {
                        GameAtlasShowcase()
                    }
                }
            }
        }
        compose.waitForIdle()
        settle()
        return shot()
    }

    private fun save(bitmap: Bitmap, name: String): File {
        val dir = File(moduleDir(), "build/game-snapshots")
        dir.mkdirs()
        val file = File(dir, name)
        FileOutputStream(file).use { out ->
            assertTrue("PNG не сохранился: " + file.absolutePath, bitmap.compress(Bitmap.CompressFormat.PNG, 100, out))
        }
        assertTrue("снимок пуст: " + file.absolutePath, file.length() > 1024L)
        return file
    }

    /** Высокую витрину режем на кадры, чтобы графику можно было рассмотреть глазами. */
    private fun saveSlices(bitmap: Bitmap, theme: String) {
        val dir = File(moduleDir(), "build/game-snapshots")
        dir.mkdirs()
        val slice = 1500
        var index = 1
        var top = 0
        while (top < bitmap.height) {
            val height = minOf(slice, bitmap.height - top)
            val part = Bitmap.createBitmap(bitmap, 0, top, bitmap.width, height)
            val file = File(dir, "icon-check-game-" + theme + "-" + index + ".png")
            FileOutputStream(file).use { out -> part.compress(Bitmap.CompressFormat.PNG, 100, out) }
            top += height
            index++
        }
    }

    private fun moduleDir(): File = listOf(File("."), File("app")).first { File(it, "src/main/res").isDirectory }

    @Test
    fun savesLightGameSnapshot() {
        save(renderGame(darkTheme = false, moves = gameSolution().take(movesUntilCarrots(2))), "game-light.png")
    }

    @Test
    fun savesDarkGameSnapshot() {
        save(renderGame(darkTheme = true, moves = gameSolution().take(movesUntilCarrots(2))), "game-dark.png")
    }

    @Test
    fun savesLightWonSnapshot() {
        save(renderGame(darkTheme = false, moves = gameSolution()), "game-won-light.png")
    }

    @Test
    fun savesDarkWonSnapshot() {
        save(renderGame(darkTheme = true, moves = gameSolution()), "game-won-dark.png")
    }

    @Test
    @Config(qualifiers = "ru-rRU-w360dp-h800dp-xhdpi")
    fun savesRussianGameSnapshot() {
        save(renderGame(darkTheme = false, moves = gameSolution().take(movesUntilCarrots(2))), "game-ru-light.png")
    }

    @Test
    @Config(qualifiers = "w360dp-h2800dp-xhdpi")
    fun savesLightShowcaseSnapshots() {
        saveSlices(renderShowcase(darkTheme = false), "light")
    }

    @Test
    @Config(qualifiers = "w360dp-h2800dp-xhdpi")
    fun savesDarkShowcaseSnapshots() {
        saveSlices(renderShowcase(darkTheme = true), "dark")
    }
}
