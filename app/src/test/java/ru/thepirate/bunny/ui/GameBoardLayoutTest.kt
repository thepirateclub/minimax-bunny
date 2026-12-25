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
import kotlin.math.abs

/**
 * Геометрия настоящего поля игры против сетки генератора.
 * Рендер манифест не читает: поле меряется константами GameBoard, сетку задаёт GameLevelGenerator.
 * Тест рендерит публичную игру на экране шириной 1098 dp (mdpi): сетка внутри рамки 3 dp занимает
 * 1092 px, то есть ровно 7 x 6 клеток по 156 px. Каждая клетка обязана стоять на своём месте.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w1098dp-h1600dp-mdpi")
class GameBoardLayoutTest {
    @get:Rule
    val host = composeHostRule()

    @Test
    fun renderedBoardMatchesGeneratorGrid() {
        host.startGame()
        val root = host.compose.onNodeWithTag(GAME_BOARD_TAG).fetchSemanticsNode().boundsInRoot
        val cols = GameLevelGenerator.COLS
        val rows = GameLevelGenerator.ROWS
        val cellW = root.width / cols
        val cellH = root.height / rows
        assertClose("пропорции поля", cols.toFloat() / rows.toFloat(), root.width / root.height)
        assertClose("ширина клетки", 156f, cellW)
        assertClose("высота клетки", 156f, cellH)

        val level = GameLevelGenerator.generate(GAME_SEED)
        assertEquals("клеток уровня", cols * rows, level.cells.size)
        val expected = mutableMapOf<String, MutableList<Rect>>()
        fun expect(labelRes: Int, col: Int, row: Int) {
            val left = root.left + col * cellW
            val top = root.top + row * cellH
            expected.getOrPut(host.text(labelRes)) { mutableListOf() }
                .add(Rect(left, top, left + cellW, top + cellH))
        }
        level.cells.forEachIndexed { index, gameCell ->
            val col = index % cols
            val row = index / cols
            val ground = if (gameCell == GameCell.GRASS) R.string.chat_game_place_hedge else R.string.chat_game_place_path
            expect(ground, col, row)
            when (gameCell) {
                GameCell.STONE -> expect(R.string.chat_game_place_stone, col, row)
                GameCell.FENCE -> expect(R.string.chat_game_place_fence, col, row)
                GameCell.CARROT -> expect(R.string.chat_game_place_carrot, col, row)
                GameCell.DIRT, GameCell.GRASS -> Unit
            }
        }
        expect(R.string.chat_game_place_hero, level.startX, level.startY)

        val carrotLabel = host.text(R.string.chat_game_place_carrot)
        expected.forEach { (label, rects) ->
            val actual = host.compose.onAllNodesWithContentDescription(label).fetchSemanticsNodes().map { it.boundsInRoot }
            assertEquals("тайлы «" + label + "»", rects.size, actual.size)
            rects.forEach { rect ->
                // Морковка рисуется с запасом: её прозрачная подложка шире клетки, поэтому сверяется центр узла.
                assertTrue(
                    "тайл «" + label + "» должен стоять в " + rect + ", получено " + actual,
                    actual.any { if (label == carrotLabel) rect.contains(it.center) else close(it, rect) },
                )
            }
        }
    }

    private fun assertClose(what: String, expected: Float, actual: Float) {
        assertTrue(what + ": ожидалось " + expected + ", получено " + actual, abs(expected - actual) < 0.5f)
    }

    private fun close(first: Rect, second: Rect): Boolean =
        abs(first.left - second.left) < 1.5f && abs(first.top - second.top) < 1.5f &&
            abs(first.right - second.right) < 1.5f && abs(first.bottom - second.bottom) < 1.5f
}
