package ru.thepirate.bunny.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Проверка логики уровней: генератор не выдаёт непроходимых уровней и уровней с тупиком.
 * Проходимость проверяется независимым поиском (solveLevel) и заканчивается настоящей победой
 * через GameRules.move; тупики ищутся по всем достижимым состояниям (trapStates).
 */
class GameLevelLogicTest {
    private companion object {
        /** Сколько разных зёрен проверяется в каждом тесте. */
        const val SEEDS = 2000
    }

    @Test
    fun everyGeneratedLevelIsSolvable() {
        val broken = (1L..SEEDS).filter { seed -> solveLevel(GameLevelGenerator.generate(seed)) == null }
        assertTrue("непроходимые уровни, зёрна: " + broken.take(10), broken.isEmpty())
    }

    @Test
    fun everyGeneratedLevelHasNoTrapState() {
        val trapped = (1L..SEEDS).filter { seed -> trapStates(GameLevelGenerator.generate(seed)).isNotEmpty() }
        assertTrue("уровни с тупиком, зёрна: " + trapped.take(10), trapped.isEmpty())
    }

    @Test
    fun solverPathWinsByGameRules() {
        (1L..200L).forEach { seed ->
            val level = GameLevelGenerator.generate(seed)
            val path = solveLevel(level)
            assertNotNull("seed " + seed + " должен иметь решение", path)
            var round = GameRound(level = level, x = level.startX, y = level.startY)
            path.orEmpty().forEach { dir -> round = GameRules.move(round, dir) }
            assertTrue("seed " + seed + ": путь решения должен приводить к победе", round.won)
            assertEquals("seed " + seed + ": все морковки собраны", level.carrotTotal, round.carrotsGot)
        }
    }

    @Test
    fun generatorReportCountsRejectedCandidates() {
        var attempts = 0
        var unsolvable = 0
        var trapped = 0
        var fallbacks = 0
        var trappedBeforeFix = 0
        for (seed in 1L..SEEDS) {
            val report = GameLevelGenerator.generateReport(seed)
            attempts += report.attempts
            unsolvable += report.unsolvable
            trapped += report.trapped
            if (report.fallback) fallbacks++
            if (report.firstSolvableTrapped) trappedBeforeFix++
            assertNotNull("seed " + seed + ": уровень должен быть проходимым", solveLevel(report.level))
            assertTrue("seed " + seed + ": тупиков быть не должно", trapStates(report.level).isEmpty())
        }
        println(
            "GameLevelLogicTest: уровней " + SEEDS +
                ", кандидатов " + attempts +
                ", непроходимых " + unsolvable +
                ", с тупиком " + trapped +
                ", запасных " + fallbacks +
                ", уровней с тупиком до исправления " + trappedBeforeFix,
        )
        assertEquals("запасной уровень не должен выдаваться", 0, fallbacks)
        assertTrue("генератор должен отбрасывать непроходимых кандидатов", unsolvable > 0)
    }

    @Test
    fun unsolvableLevelIsDetected() {
        // Морковка за камнями со всех сторон: пройти нельзя, проверка обязана это увидеть.
        val level = levelOf(
            0, 0,
            Triple(3, 3, GameCell.CARROT),
            Triple(2, 3, GameCell.STONE),
            Triple(4, 3, GameCell.STONE),
            Triple(3, 2, GameCell.STONE),
            Triple(3, 4, GameCell.STONE),
            Triple(6, 5, GameCell.GOAL),
        )
        assertNull("уровень с недостижимой морковкой непроходим", solveLevel(level))
        assertTrue("непроходимый уровень считается тупиком", trapStates(level).isNotEmpty())
        assertTrue("решатель генератора тоже должен это видеть", !GameSolver.isSolvable(level))
        assertTrue("проверка тупиков тоже должна это видеть", GameSolver.hasTrap(level))
    }

    @Test
    fun trappedLevelIsDetected() {
        // Уровень проходим, но плита заводит героя в карман: из кармана победы нет.
        val level = levelOf(
            0, 0,
            Triple(1, 0, GameCell.CARROT),
            Triple(5, 0, GameCell.ARROW_RIGHT),
            Triple(6, 1, GameCell.STONE),
            Triple(0, 5, GameCell.GOAL),
        )
        assertNotNull("уровень должен оставаться проходимым", solveLevel(level))
        val traps = trapStates(level)
        assertTrue("карман за плитой должен считаться тупиком", traps.isNotEmpty())
        assertTrue("проверка тупиков генератора должна это видеть", GameSolver.hasTrap(level))
        val pocket = 0 * GameLevelGenerator.COLS + 6
        assertTrue("тупик - клетка за плитой, получено " + traps, traps.any { it.first == pocket })
    }
}
