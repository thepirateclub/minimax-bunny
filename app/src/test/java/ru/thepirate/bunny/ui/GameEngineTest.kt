package ru.thepirate.bunny.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** Генератор случайных уровней и решатель: уровень обязан быть проходимым. */
class GameEngineTest {
    @Test
    fun generatorIsDeterministicBySeedAndSolvable() {
        listOf(1L, 2L, 42L, 777L, 20261223L).forEach { seed ->
            val first = GameLevelGenerator.generate(seed)
            val second = GameLevelGenerator.generate(seed)
            assertEquals("seed $seed must be deterministic", first, second)
            assertTrue("seed $seed must be solvable", GameSolver.isSolvable(first))
            assertNotNull("seed $seed must have a solution", GameSolver.shortestSolution(first))
            assertEquals(GameLevelGenerator.CARROT_COUNT, first.carrotTotal)
            assertTrue("seed $seed start must be in bounds", first.startX in 0 until GameLevelGenerator.COLS && first.startY in 0 until GameLevelGenerator.ROWS)
            assertEquals(GameCell.DIRT, first.cellAt(first.startX, first.startY))
        }
    }

    @Test
    fun everyGeneratedLevelIsSolvableAndWinsByRules() {
        val rng = Random(20261225L)
        val seeds = (1L..400L) + List(200) { rng.nextLong() }
        seeds.forEach { seed ->
            val level = GameLevelGenerator.generate(seed)
            val solution = GameSolver.shortestSolution(level)
            assertNotNull("seed $seed must have a solution", solution)
            var round = GameRound(level = level, x = level.startX, y = level.startY)
            solution.orEmpty().forEach { dir -> round = GameRules.move(round, dir) }
            assertTrue("seed $seed: playing the solver path must win", round.won)
            assertEquals("seed $seed: all carrots collected", level.carrotTotal, round.carrotsGot)
            assertEquals("seed $seed: collected set", level.carrotTotal, round.collected.size)
        }
    }

    @Test
    fun generatedLevelsRespectCountsAndBounds() {
        for (seed in 1L..60L) {
            val level = GameLevelGenerator.generate(seed)
            assertEquals(GameLevelGenerator.COLS * GameLevelGenerator.ROWS, level.cells.size)
            assertEquals(GameLevelGenerator.STONE_COUNT, level.cells.count { it == GameCell.STONE })
            assertEquals(GameLevelGenerator.FENCE_COUNT, level.cells.count { it == GameCell.FENCE })
            assertEquals(GameLevelGenerator.CARROT_COUNT, level.cells.count { it == GameCell.CARROT })
            assertTrue(
                "seed $seed: тропинок должно хватать для игры",
                level.cells.count { it.isWalkable() } >= GameLevelGenerator.CARROT_COUNT + 8,
            )
            assertTrue(
                "seed $seed: изгородь должна окружать тропинки",
                level.cells.count { it == GameCell.GRASS } >= 10,
            )
            assertEquals(GameCell.DIRT, level.cellAt(level.startX, level.startY))
            assertTrue(GameSolver.isSolvable(level))
        }
    }

    @Test
    fun differentSeedsGiveDifferentLevels() {
        val levels = (1L..20L).map { GameLevelGenerator.generate(it) }
        val distinct = levels.map { it.cells to (it.startX to it.startY) }.distinct()
        assertTrue("20 seeds must not collapse to one level, got " + distinct.size, distinct.size >= 8)
        assertFalse("seed 1 and seed 2 must differ", GameLevelGenerator.generate(1L) == GameLevelGenerator.generate(2L))
    }

    @Test
    fun fallbackLevelRespectsGeneratorCounts() {
        val level = GameLevelGenerator.fallbackLevel()
        assertEquals(GameLevelGenerator.CARROT_COUNT, level.carrotTotal)
        assertEquals(GameLevelGenerator.STONE_COUNT, level.cells.count { it == GameCell.STONE })
        assertEquals(GameLevelGenerator.FENCE_COUNT, level.cells.count { it == GameCell.FENCE })
        assertEquals(GameCell.DIRT, level.cellAt(level.startX, level.startY))
        assertTrue("fallback must be solvable", GameSolver.isSolvable(level))
    }

    @Test
    fun oldBestAboveCarrotCountIsClamped() {
        val round = GameRules.start(seed = 5L, best = 99)
        assertEquals(round.level.carrotTotal, round.best)
        val fresh = GameRules.start(seed = 5L, best = 0)
        assertEquals(0, fresh.best)
    }

    @Test
    fun normalizedBestValueClampsOldRecords() {
        assertEquals(4, ru.thepirate.bunny.data.normalizedBestValue(15, 4))
        assertEquals(3, ru.thepirate.bunny.data.normalizedBestValue(3, 4))
        assertEquals(0, ru.thepirate.bunny.data.normalizedBestValue(0, 4))
        assertEquals(0, ru.thepirate.bunny.data.normalizedBestValue(-5, 4))
        assertEquals(4, ru.thepirate.bunny.data.normalizedBestValue(99, 4))
    }

    @Test
    fun solutionPlaysToWinByRules() {
        val level = GameLevelGenerator.generate(4242L)
        val solution = GameSolver.shortestSolution(level)
        assertNotNull(solution)
        var round = GameRound(level = level, x = level.startX, y = level.startY)
        solution.orEmpty().forEach { dir -> round = GameRules.move(round, dir) }
        assertTrue("playing the solver path must win", round.won)
        assertFalse(round.playing)
        assertEquals(level.carrotTotal, round.carrotsGot)
        assertEquals(level.carrotTotal, round.collected.size)
        assertEquals(0, round.carrotsLeft)
    }

    @Test
    fun cannotCrossBorderHedgeStoneOrFence() {
        val cells = MutableList(GameLevelGenerator.COLS * GameLevelGenerator.ROWS) { GameCell.DIRT }
        fun at(x: Int, y: Int): Int = y * GameLevelGenerator.COLS + x
        cells[at(1, 0)] = GameCell.STONE
        cells[at(0, 1)] = GameCell.FENCE
        cells[at(2, 2)] = GameCell.GRASS
        val level = GameLevelGenerator.Level(cells, startX = 0, startY = 0)
        assertNull("граница слева", GameSolver.step(level, 0, 0, GameDir.LEFT))
        assertNull("граница сверху", GameSolver.step(level, 0, 0, GameDir.UP))
        assertNull("камень", GameSolver.step(level, 0, 0, GameDir.RIGHT))
        assertNull("забор", GameSolver.step(level, 0, 0, GameDir.DOWN))
        assertNull("изгородь", GameSolver.step(level, 1, 2, GameDir.RIGHT))
        val round = GameRound(level = level, x = 0, y = 0)
        GameDir.entries.forEach { dir ->
            assertEquals("move $dir must be blocked", round, GameRules.move(round, dir))
        }
        assertEquals(GameCell.STONE, level.cellAt(1, 0))
        assertEquals(GameCell.FENCE, level.cellAt(0, 1))
        assertEquals(GameCell.GRASS, level.cellAt(2, 2))
    }

    @Test
    fun levelIsWonOnlyWhenAllCarrotsAreCollected() {
        val cells = MutableList(GameLevelGenerator.COLS * GameLevelGenerator.ROWS) { GameCell.DIRT }
        fun at(x: Int, y: Int): Int = y * GameLevelGenerator.COLS + x
        cells[at(1, 0)] = GameCell.CARROT
        cells[at(2, 0)] = GameCell.CARROT
        val level = GameLevelGenerator.Level(cells, startX = 0, startY = 0)
        var round = GameRound(level = level, x = 0, y = 0)
        assertEquals(2, round.carrotsLeft)

        round = GameRules.move(round, GameDir.RIGHT)
        assertEquals(1, round.carrotsGot)
        assertEquals(1, round.carrotsLeft)
        assertFalse("одна морковка из двух не победа", round.won)
        assertTrue(round.playing)

        // Возврат на собранную морковку не считает её второй раз.
        round = GameRules.move(round, GameDir.LEFT)
        round = GameRules.move(round, GameDir.RIGHT)
        assertEquals(1, round.carrotsGot)

        round = GameRules.move(round, GameDir.RIGHT)
        assertEquals(2, round.carrotsGot)
        assertTrue("все морковки собраны", round.won)
        assertFalse(round.playing)
        assertEquals("после победы герой не ходит", round, GameRules.move(round, GameDir.RIGHT))

        val short = GameLevelGenerator.Level(cells, startX = 0, startY = 0)
        val stuck = GameRound(level = short, x = 0, y = 0)
        assertFalse("уровень с двумя морковками не пройден на старте", stuck.won)
    }

    @Test
    fun finishKeepsBestAndRestartKeepsIt() {
        var round = GameRules.start(seed = 99L, best = 3)
        val solution = GameSolver.shortestSolution(round.level).orEmpty()
        solution.take(1).forEach { dir -> round = GameRules.move(round, dir) }
        val closed = GameRules.finish(round)
        assertFalse(closed.playing)
        assertEquals(maxOf(3, closed.carrotsGot), closed.best)
        val restarted = GameRules.restart(closed, seed = 100L)
        assertTrue(restarted.playing)
        assertFalse(restarted.won)
        assertEquals(0, restarted.carrotsGot)
        assertEquals(closed.best, restarted.best)
        val ticked = GameRules.tick(restarted)
        assertEquals(1, ticked.elapsedSec)
    }
}
