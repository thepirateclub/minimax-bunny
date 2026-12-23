package ru.thepirate.bunny.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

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
            assertEquals(1, first.cells.count { it == GameCell.GOAL })
            assertTrue("seed $seed start must be in bounds", first.startX in 0 until GameLevelGenerator.COLS && first.startY in 0 until GameLevelGenerator.ROWS)
            assertEquals(GameCell.EMPTY, first.cellAt(first.startX, first.startY))
        }
    }

    @Test
    fun generatedLevelsRespectCountsAndBounds() {
        for (seed in 1L..40L) {
            val level = GameLevelGenerator.generate(seed)
            assertEquals(GameLevelGenerator.COLS * GameLevelGenerator.ROWS, level.cells.size)
            assertEquals(GameLevelGenerator.STONE_COUNT, level.cells.count { it == GameCell.STONE })
            assertEquals(GameLevelGenerator.FENCE_COUNT, level.cells.count { it == GameCell.FENCE })
            assertEquals(GameLevelGenerator.GRASS_COUNT, level.cells.count { it == GameCell.GRASS })
            assertEquals(GameLevelGenerator.PIT_COUNT, level.cells.count { it == GameCell.PIT })
            assertEquals(GameLevelGenerator.ARROW_COUNT, level.cells.count { it == GameCell.ARROW_UP || it == GameCell.ARROW_DOWN || it == GameCell.ARROW_LEFT || it == GameCell.ARROW_RIGHT })
            assertEquals(GameCell.EMPTY, level.cellAt(level.startX, level.startY))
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
    fun oldBestAboveCarrotCountIsClamped() {
        val round = GameRules.start(seed = 5L, best = 99)
        assertEquals(round.level.carrotTotal, round.best)
        val fresh = GameRules.start(seed = 5L, best = 0)
        assertEquals(0, fresh.best)
    }

    @Test
    fun fallbackLevelRespectsGeneratorCounts() {
        val level = GameLevelGenerator.fallbackLevel()
        assertEquals(GameLevelGenerator.CARROT_COUNT, level.carrotTotal)
        assertEquals(1, level.cells.count { it == GameCell.GOAL })
        assertEquals(GameLevelGenerator.STONE_COUNT, level.cells.count { it == GameCell.STONE })
        assertEquals(GameLevelGenerator.FENCE_COUNT, level.cells.count { it == GameCell.FENCE })
        assertEquals(GameLevelGenerator.GRASS_COUNT, level.cells.count { it == GameCell.GRASS })
        assertEquals(GameLevelGenerator.PIT_COUNT, level.cells.count { it == GameCell.PIT })
        assertEquals(GameLevelGenerator.ARROW_COUNT, level.cells.count { it == GameCell.ARROW_UP || it == GameCell.ARROW_DOWN || it == GameCell.ARROW_LEFT || it == GameCell.ARROW_RIGHT })
        assertEquals(GameCell.EMPTY, level.cellAt(level.startX, level.startY))
        assertTrue("fallback must be solvable", GameSolver.isSolvable(level))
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
    fun gameNormalizesPersistedBestOnStart() {
        val moduleDir = listOf(File("."), File("app"))
            .firstOrNull { File(it, "src/main/java/ru/thepirate/bunny/ui/MiniGame.kt").isFile }
            ?: error("MiniGame.kt not found")
        val miniGame = File(moduleDir, "src/main/java/ru/thepirate/bunny/ui/MiniGame.kt").readText()
        assertTrue(
            "старт игры обязан нормализовать сохранённый рекорд в хранилище",
            miniGame.contains("normalizeBestInPlace(GameLevelGenerator.CARROT_COUNT)"),
        )
        val stats = File(moduleDir, "src/main/java/ru/thepirate/bunny/data/ReplyStats.kt").readText()
        assertTrue(
            "нормализация обязана писать обратно в тот же ключ",
            stats.contains("putInt(KEY_BEST, normalized)"),
        )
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
    }

    @Test
    fun cannotCrossBorderWallOrPit() {
        val cells = MutableList(GameLevelGenerator.COLS * GameLevelGenerator.ROWS) { GameCell.EMPTY }
        fun at(x: Int, y: Int): Int = y * GameLevelGenerator.COLS + x
        cells[at(1, 0)] = GameCell.STONE
        cells[at(0, 1)] = GameCell.PIT
        val level = GameLevelGenerator.Level(cells, startX = 0, startY = 0)
        assertNull(GameSolver.step(level, 0, 0, GameDir.LEFT))
        assertNull(GameSolver.step(level, 0, 0, GameDir.UP))
        assertNull(GameSolver.step(level, 0, 0, GameDir.RIGHT))
        assertNull(GameSolver.step(level, 0, 0, GameDir.DOWN))
        val round = GameRound(level = level, x = 0, y = 0)
        GameDir.entries.forEach { dir ->
            assertEquals("move $dir must be blocked", round, GameRules.move(round, dir))
        }
        assertFalse(GameSolver.isSolvable(level))
    }

    @Test
    fun goalOpensOnlyAfterAllCarrots() {
        val cells = MutableList(GameLevelGenerator.COLS * GameLevelGenerator.ROWS) { GameCell.EMPTY }
        fun at(x: Int, y: Int): Int = y * GameLevelGenerator.COLS + x
        cells[at(1, 0)] = GameCell.CARROT
        cells[at(2, 0)] = GameCell.GOAL
        val level = GameLevelGenerator.Level(cells, startX = 0, startY = 0)
        var round = GameRound(level = level, x = 0, y = 0)
        round = GameRules.move(round, GameDir.RIGHT)
        assertEquals(1, round.carrotsGot)
        assertTrue(round.goalOpen)
        assertFalse(round.won)
        round = GameRules.move(round, GameDir.RIGHT)
        assertTrue(round.won)
        assertFalse(round.playing)

        val lockedCells = MutableList(GameLevelGenerator.COLS * GameLevelGenerator.ROWS) { GameCell.EMPTY }
        lockedCells[at(1, 0)] = GameCell.CARROT
        lockedCells[at(2, 0)] = GameCell.GOAL
        lockedCells[at(3, 0)] = GameCell.CARROT
        val lockedLevel = GameLevelGenerator.Level(lockedCells, startX = 0, startY = 0)
        var early = GameRound(level = lockedLevel, x = 0, y = 0)
        early = GameRules.move(early, GameDir.RIGHT)
        assertFalse(early.goalOpen)
        early = GameRules.move(early, GameDir.RIGHT)
        assertFalse("goal without all carrots must not win", early.won)
    }

    @Test
    fun arrowPlatePushesAndBlocksAtWall() {
        val cells = MutableList(GameLevelGenerator.COLS * GameLevelGenerator.ROWS) { GameCell.EMPTY }
        fun at(x: Int, y: Int): Int = y * GameLevelGenerator.COLS + x
        cells[at(1, 0)] = GameCell.ARROW_DOWN
        val level = GameLevelGenerator.Level(cells, startX = 0, startY = 0)
        assertEquals(1 to 1, GameSolver.step(level, 0, 0, GameDir.RIGHT))
        val round = GameRound(level = level, x = 0, y = 0)
        val moved = GameRules.move(round, GameDir.RIGHT)
        assertEquals(1, moved.x)
        assertEquals(1, moved.y)

        val blockedCells = MutableList(GameLevelGenerator.COLS * GameLevelGenerator.ROWS) { GameCell.EMPTY }
        blockedCells[at(1, 0)] = GameCell.ARROW_UP
        blockedCells[at(1, 1)] = GameCell.STONE
        val blockedLevel = GameLevelGenerator.Level(blockedCells, startX = 0, startY = 0)
        assertNull("arrow into border must block the step", GameSolver.step(blockedLevel, 0, 0, GameDir.RIGHT))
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

    @Test
    fun newStringsExistInBothLocalesWithoutEmoji() {
        val moduleDir = listOf(File("."), File("app"))
            .firstOrNull { File(it, "src/main/res/values/strings.xml").isFile }
            ?: error("strings.xml not found")
        val en = File(moduleDir, "src/main/res/values/strings.xml").readText()
        val ru = File(moduleDir, "src/main/res/values-ru/strings.xml").readText()
        listOf(
            "chat_game_carrots",
            "chat_game_hint_collect",
            "chat_game_hint_goal",
            "chat_game_up",
            "chat_game_down",
            "chat_game_left",
            "chat_game_right",
            "icon_check_section_game",
        ).forEach { name ->
            assertTrue("$name must exist in English", en.contains("name=\"$name\""))
            assertTrue("$name must exist in Russian", ru.contains("name=\"$name\""))
        }
        assertFalse("no carrot emoji anywhere", (en + ru).contains("\uD83E\uDD52"))
    }
}
