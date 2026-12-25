package ru.thepirate.bunny.ui

import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import ru.thepirate.bunny.R

/**
 * Движение героя через настоящую композицию CarrotCatchGame: кнопка стрелки двигает ровно на одну клетку,
 * а камень или забор на соседней клетке героя не пускают.
 * Тест идёт по публичной игре и геометрии узлов, поэтому переименование композаблов набор не роняет,
 * а пропуск препятствий роняет.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w400dp-h1000dp-xhdpi")
class GameMoveTest {
    @get:Rule
    val host = composeHostRule()

    private data class Encounter(val prefix: List<GameDir>, val blocked: GameDir, val obstacle: GameCell)

    /** Первое место на пути решения, где рядом с героем стоит камень или забор. */
    private fun encounter(level: GameLevelGenerator.Level): Encounter? {
        var round = GameRound(level = level, x = level.startX, y = level.startY)
        val prefix = mutableListOf<GameDir>()
        for (dir in GameSolver.shortestSolution(level).orEmpty()) {
            for (candidate in GameDir.entries) {
                val nx = round.x + candidate.dx
                val ny = round.y + candidate.dy
                if (nx !in 0 until GameLevelGenerator.COLS || ny !in 0 until GameLevelGenerator.ROWS) continue
                val cell = level.cellAt(nx, ny)
                if (cell == GameCell.STONE || cell == GameCell.FENCE) {
                    return Encounter(prefix.toList(), candidate, cell)
                }
            }
            round = GameRules.move(round, dir)
            prefix += dir
            if (round.won) break
        }
        return null
    }

    private fun heroCell(): Pair<Int, Int> {
        val board = host.compose.onNodeWithTag(GAME_BOARD_TAG).fetchSemanticsNode().boundsInRoot
        val hero = host.compose
            .onNodeWithContentDescription(host.text(R.string.chat_game_place_hero))
            .fetchSemanticsNode()
            .boundsInRoot
        val cellW = board.width / GameLevelGenerator.COLS
        val cellH = board.height / GameLevelGenerator.ROWS
        // Центр клетки стоит на середине шага, поэтому номер клетки берётся отбрасыванием дробной части.
        return ((hero.center.x - board.left) / cellW).toInt() to
            ((hero.center.y - board.top) / cellH).toInt()
    }

    @Test
    fun obstacleKeepsHeroInPlaceAndFreeCellMovesHimOneStep() {
        val seed = (1L..200L).firstOrNull { encounter(GameLevelGenerator.generate(it)) != null }
            ?: error("ни один уровень не ставит камень или забор рядом с путём решения")
        val level = GameLevelGenerator.generate(seed)
        val meet = encounter(level) ?: error("уровень seed $seed должен содержать препятствие у пути")
        host.startGame(seed = seed)
        assertEquals("герой стоит на старте", level.startX to level.startY, heroCell())

        host.play(meet.prefix)
        var expected = GameRound(level = level, x = level.startX, y = level.startY)
        meet.prefix.forEach { dir -> expected = GameRules.move(expected, dir) }
        val reached = heroCell()
        assertEquals("префикс решения приводит героя к препятствию", expected.x to expected.y, reached)

        host.tapPad(meet.blocked)
        assertEquals("препятствие " + meet.obstacle + " не пускает героя", reached, heroCell())

        val free = GameDir.entries.firstOrNull { GameSolver.step(level, expected.x, expected.y, it) != null }
        assertNotNull("рядом с препятствием должна быть свободная клетка", free)
        free ?: return
        host.tapPad(free)
        assertEquals(
            "свободная клетка: шаг ровно на одну клетку",
            (expected.x + free.dx) to (expected.y + free.dy),
            heroCell(),
        )
    }
}
