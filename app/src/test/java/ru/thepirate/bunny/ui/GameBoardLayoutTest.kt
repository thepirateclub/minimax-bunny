package ru.thepirate.bunny.ui

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import ru.thepirate.bunny.R
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.abs

/**
 * Геометрия настоящего поля игры против манифеста атласа и PNG подложки.
 * Рендер манифест не читает: поле меряется константами GameBoard, сетка - GameLevelGenerator.
 * Тест рендерит публичную игру на экране шириной в пиксель ширины поля (mdpi) и сверяет размер поля
 * и положение каждого тайла с числами манифеста, поэтому вынос констант в другой файл набор не роняет,
 * а расхождение рендера с манифестом или PNG роняет.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w1098dp-h1600dp-mdpi")
class GameBoardLayoutTest {
    @get:Rule
    val host = composeHostRule()

    @Test
    fun renderedBoardMatchesManifestGeometryAndPng() {
        val moduleDir = listOf(File("."), File("app"))
            .firstOrNull { File(it, "src/main/assets/game/atlas-manifest.json").isFile }
            ?: error("module directory not found")
        val board = JsonReader(File(moduleDir, "src/main/assets/game/atlas-manifest.json").readText())
            .parse().jsonObject().jsonObject("board")
        val width = board.jsonInt("w")
        val height = board.jsonInt("h")
        val border = board.jsonInt("border")
        val cell = board.jsonInt("cell")
        val cols = board.jsonInt("cols")
        val rows = board.jsonInt("rows")
        val png = ImageIO.read(File(moduleDir, "src/main/res/drawable-nodpi/" + board.jsonString("drawable") + ".png"))
            ?: error("board drawable missing")
        assertEquals("PNG ширина поля", width, png.width)
        assertEquals("PNG высота поля", height, png.height)
        assertEquals("сетка генератора по ширине", GameLevelGenerator.COLS, cols)
        assertEquals("сетка генератора по высоте", GameLevelGenerator.ROWS, rows)
        assertEquals("клетки укладываются по ширине", cols * cell + 2 * border, width)
        assertEquals("клетки укладываются по высоте", rows * cell + 2 * border, height)

        host.startGame()
        val root = host.compose.onNodeWithTag(GAME_BOARD_TAG).fetchSemanticsNode().boundsInRoot
        assertClose("ширина поля в рендере", width.toFloat(), root.width)
        assertClose("высота поля в рендере", height.toFloat(), root.height)

        val level = GameLevelGenerator.generate(GAME_SEED)
        assertEquals("клеток уровня", cols * rows, level.cells.size)
        val expected = mutableMapOf<String, MutableList<Rect>>()
        fun expect(labelRes: Int, col: Int, row: Int) {
            val left = root.left + border + col * cell
            val top = root.top + border + row * cell
            expected.getOrPut(host.text(labelRes)) { mutableListOf() }
                .add(Rect(left, top, left + cell, top + cell))
        }
        level.cells.forEachIndexed { index, gameCell ->
            val label = when (gameCell) {
                GameCell.STONE -> R.string.chat_game_place_stone
                GameCell.FENCE -> R.string.chat_game_place_fence
                GameCell.GRASS -> R.string.chat_game_place_hedge
                GameCell.PIT -> R.string.chat_game_place_pit
                GameCell.CARROT -> R.string.chat_game_place_bed
                GameCell.GOAL -> R.string.chat_game_place_goal_locked
                GameCell.ARROW_UP, GameCell.ARROW_DOWN, GameCell.ARROW_LEFT, GameCell.ARROW_RIGHT -> R.string.chat_game_place_arrow
                GameCell.KEY -> R.string.chat_game_place_key
                GameCell.GATE -> R.string.chat_game_place_gate_locked
                GameCell.BARRIER_UP, GameCell.BARRIER_DOWN, GameCell.BARRIER_LEFT, GameCell.BARRIER_RIGHT -> R.string.chat_game_place_barrier
                GameCell.LEVER -> R.string.chat_game_place_lever_off
                GameCell.BRIDGE_PIT -> R.string.chat_game_place_pit
                GameCell.HOLE -> R.string.chat_game_place_hole
                GameCell.EMPTY -> null
            }
            if (label != null) expect(label, index % cols, index / cols)
        }
        expect(R.string.chat_game_place_hero, level.startX, level.startY)

        expected.forEach { (label, rects) ->
            val actual = host.compose.onAllNodesWithContentDescription(label).fetchSemanticsNodes().map { it.boundsInRoot }
            assertEquals("тайлы «" + label + "»", rects.size, actual.size)
            rects.forEach { rect ->
                assertTrue(
                    "тайл «" + label + "» должен стоять в " + rect + ", получено " + actual,
                    actual.any { close(it, rect) },
                )
            }
        }
    }

    private fun assertClose(what: String, expected: Float, actual: Float) {
        assertTrue(what + ": ожидалось " + expected + ", получено " + actual, abs(expected - actual) < 0.5f)
    }

    private fun close(first: Rect, second: Rect): Boolean =
        abs(first.left - second.left) < 0.5f && abs(first.top - second.top) < 0.5f &&
            abs(first.right - second.right) < 0.5f && abs(first.bottom - second.bottom) < 0.5f
}