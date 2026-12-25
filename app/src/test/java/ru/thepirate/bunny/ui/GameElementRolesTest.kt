package ru.thepirate.bunny.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Роль новых элементов в уровнях генератора. Уровень проходим только с учётом состояния элементов
 * (взят ли ключ, нажат ли рычаг, открыт ли мост, в какую норку вошёл герой), не имеет тупиков,
 * а каждый элемент что-то решает: с выключенным элементом уровень пройти нельзя.
 */
class GameElementRolesTest {
    private companion object {
        /** Сколько разных зёрен проверяется в каждом тесте. */
        const val SEEDS = 1000
    }

    private fun barriers(level: GameLevelGenerator.Level): List<GameCell> =
        level.cells.filter { it.barrierDir() != null }.distinct()

    @Test
    fun everyGeneratedLevelHasAllFourElements() {
        (1L..SEEDS).forEach { seed ->
            val level = GameLevelGenerator.generate(seed)
            assertEquals("seed " + seed + ": один ключ", 1, level.cells.count { it == GameCell.KEY })
            assertEquals("seed " + seed + ": одни ворота", 1, level.cells.count { it == GameCell.GATE })
            assertEquals("seed " + seed + ": один шлагбаум", 1, barriers(level).size)
            assertEquals("seed " + seed + ": один рычаг", 1, level.cells.count { it == GameCell.LEVER })
            assertEquals("seed " + seed + ": одна яма с мостом", 1, level.cells.count { it == GameCell.BRIDGE_PIT })
            assertEquals("seed " + seed + ": две норки", 2, level.cells.count { it == GameCell.HOLE })
            assertEquals("seed " + seed + ": обычных ям осталось две", GameLevelGenerator.PIT_COUNT, level.cells.count { it == GameCell.PIT })
            assertEquals("seed " + seed + ": герой стартует на пустой клетке", GameCell.EMPTY, level.cellAt(level.startX, level.startY))
        }
    }

    @Test
    fun everyGeneratedLevelIsSolvableWithElementState() {
        val broken = (1L..SEEDS).filter { seed -> solveLevel(GameLevelGenerator.generate(seed)) == null }
        assertTrue("непроходимые уровни, зёрна: " + broken.take(10), broken.isEmpty())
    }

    @Test
    fun everyGeneratedLevelHasNoTrapState() {
        val trapped = (1L..SEEDS).filter { seed -> trapStates(GameLevelGenerator.generate(seed)).isNotEmpty() }
        assertTrue("уровни с тупиком, зёрна: " + trapped.take(10), trapped.isEmpty())
    }

    @Test
    fun everyElementDecidesTheSolution() {
        val useless = mutableListOf<String>()
        for (seed in 1L..SEEDS) {
            val level = GameLevelGenerator.generate(seed)
            val elements = listOf(GameCell.GATE, GameCell.BRIDGE_PIT, GameCell.HOLE) + barriers(level)
            elements.forEach { cell ->
                val without = disabled(level, cell)
                if (solveLevel(without) != null || GameSolver.isSolvable(without)) {
                    useless += "seed " + seed + ": " + cell
                }
            }
        }
        assertTrue("элементы, без которых уровень всё равно проходим: " + useless.take(10), useless.isEmpty())
    }

    @Test
    fun shortestSolutionReallyUsesEveryElement() {
        (1L..200L).forEach { seed ->
            val level = GameLevelGenerator.generate(seed)
            val path = solveLevel(level)
            assertNotNull("seed " + seed + ": решение должно быть", path)
            var round = GameRound(level = level, x = level.startX, y = level.startY)
            var tookKey = false
            var openedBridge = false
            var teleported = false
            var crossedBarrier = false
            path.orEmpty().forEach { dir ->
                val before = round
                round = GameRules.move(round, dir)
                if (round.hasKey && !before.hasKey) tookKey = true
                if (round.bridgeOpen && !before.bridgeOpen) openedBridge = true
                if (round.hint == GameHint.TELEPORTED) teleported = true
                if (round.level.cellAt(round.x, round.y).barrierDir() != null) crossedBarrier = true
            }
            assertTrue("seed " + seed + ": решение приводит к победе", round.won)
            assertTrue("seed " + seed + ": решение берёт ключ", tookKey)
            assertTrue("seed " + seed + ": решение нажимает рычаг", openedBridge)
            assertTrue("seed " + seed + ": решение идёт через норку", teleported)
            assertTrue("seed " + seed + ": решение идёт через шлагбаум", crossedBarrier)
        }
    }

    @Test
    fun solverPathWinsByGameRules() {
        (1L..200L).forEach { seed ->
            val level = GameLevelGenerator.generate(seed)
            val path = GameSolver.shortestSolution(level)
            assertNotNull("seed " + seed + ": решатель генератора должен найти путь", path)
            var round = GameRound(level = level, x = level.startX, y = level.startY)
            path.orEmpty().forEach { dir -> round = GameRules.move(round, dir) }
            assertTrue("seed " + seed + ": путь решателя должен приводить к победе", round.won)
            assertEquals("seed " + seed + ": все морковки собраны", level.carrotTotal, round.carrotsGot)
        }
    }

    @Test
    fun generatorReportCountsRejectedCandidates() {
        var attempts = 0
        var unsolvable = 0
        var trapped = 0
        var roleFailed = 0
        var fallbacks = 0
        var steps = 0
        for (seed in 1L..SEEDS) {
            val report = GameLevelGenerator.generateReport(seed)
            attempts += report.attempts
            unsolvable += report.unsolvable
            trapped += report.trapped
            roleFailed += report.roleFailed
            if (report.fallback) fallbacks++
            steps += GameSolver.shortestSolution(report.level).orEmpty().size
            assertNotNull("seed " + seed + ": уровень должен быть проходимым", solveLevel(report.level))
            assertTrue("seed " + seed + ": тупиков быть не должно", trapStates(report.level).isEmpty())
        }
        println(
            "GameElementRolesTest: уровней " + SEEDS +
                ", заготовок " + attempts +
                ", добавлений, сделавших уровень непроходимым " + unsolvable +
                ", добавлений с тупиком " + trapped +
                ", уровней с лишним элементом " + roleFailed +
                ", запасных " + fallbacks +
                ", средняя длина решения " + (steps.toDouble() / SEEDS),
        )
        assertEquals("запасной уровень не должен выдаваться", 0, fallbacks)
        assertTrue("генератор должен отбрасывать непроходимые добавления", unsolvable > 0)
    }

    @Test
    fun fallbackLevelHasAllElementsAndRoles() {
        val level = GameLevelGenerator.fallbackLevel()
        assertEquals(1, level.cells.count { it == GameCell.KEY })
        assertEquals(1, level.cells.count { it == GameCell.GATE })
        assertEquals(1, level.cells.count { it.barrierDir() != null })
        assertEquals(1, level.cells.count { it == GameCell.LEVER })
        assertEquals(1, level.cells.count { it == GameCell.BRIDGE_PIT })
        assertEquals(2, level.cells.count { it == GameCell.HOLE })
        assertNotNull("запасной уровень проходим", solveLevel(level))
        assertTrue("запасной уровень без тупиков", trapStates(level).isEmpty())
        assertNull("без ворот запасной уровень непроходим", solveLevel(disabled(level, GameCell.GATE)))
        assertNull("без моста запасной уровень непроходим", solveLevel(disabled(level, GameCell.BRIDGE_PIT)))
        assertNull("без норок запасной уровень непроходим", solveLevel(disabled(level, GameCell.HOLE)))
        assertNull("без шлагбаума запасной уровень непроходим", solveLevel(disabled(level, GameCell.BARRIER_UP)))
        assertFalse("решатель генератора тоже видит запасной уровень", GameSolver.hasTrap(level))
    }
}
