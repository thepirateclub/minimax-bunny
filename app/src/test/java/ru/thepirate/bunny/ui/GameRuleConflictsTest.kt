package ru.thepirate.bunny.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Правила не конфликтуют между собой: плита не заводит героя в яму, препятствие или за границу,
 * цепочка плит конечна, а уровень с двумя плитами остаётся проходимым и без тупиков.
 */
class GameRuleConflictsTest {

    @Test
    fun plateNeverPushesHeroIntoPitObstacleOrBorder() {
        // Плита смотрит в препятствие: шаг на неё запрещён, герой не оказывается в препятствии.
        listOf(GameCell.STONE, GameCell.FENCE, GameCell.GRASS, GameCell.PIT).forEach { obstacle ->
            val level = levelOf(1, 1, Triple(2, 1, GameCell.ARROW_DOWN), Triple(2, 2, obstacle))
            assertNull(obstacle.toString() + ": плита не должна заводить героя в препятствие", GameSolver.step(level, 1, 1, GameDir.RIGHT))
            val round = GameRound(level = level, x = 1, y = 1)
            assertEquals(obstacle.toString() + ": герой остаётся на месте", round, GameRules.move(round, GameDir.RIGHT))
        }
        // Плита смотрит за границу поля.
        val topBorder = levelOf(1, 0, Triple(2, 0, GameCell.ARROW_UP))
        assertNull("плита не выносит героя за верхнюю границу", GameSolver.step(topBorder, 1, 0, GameDir.RIGHT))
        val rightBorder = levelOf(6, 1, Triple(6, 0, GameCell.ARROW_RIGHT))
        assertNull("плита не выносит героя за правую границу", GameSolver.step(rightBorder, 6, 1, GameDir.UP))
    }

    @Test
    fun plateChainCarriesHeroThroughSeveralPlates() {
        // Первая плита несёт вправо, вторая - вниз: героя проносит по цепочке.
        val level = levelOf(
            2, 0,
            Triple(2, 1, GameCell.ARROW_RIGHT),
            Triple(3, 1, GameCell.ARROW_DOWN),
        )
        assertEquals(3 to 2, GameSolver.step(level, 2, 0, GameDir.DOWN))
    }

    @Test
    fun plateChainStopsOnPlateThatMatchesDirection() {
        // Вторая плита смотрит туда же, куда несёт первая: герой остаётся на второй плите.
        val level = levelOf(
            2, 0,
            Triple(2, 1, GameCell.ARROW_RIGHT),
            Triple(3, 1, GameCell.ARROW_RIGHT),
        )
        assertEquals(3 to 1, GameSolver.step(level, 2, 0, GameDir.DOWN))
    }

    @Test
    fun plateChainStopsWhenNextPlateIsBlocked() {
        // Вторая плита упирается в камень: герой остаётся на первой плите, в камень не попадает.
        val level = levelOf(
            2, 0,
            Triple(2, 1, GameCell.ARROW_RIGHT),
            Triple(3, 1, GameCell.ARROW_DOWN),
            Triple(3, 2, GameCell.STONE),
        )
        assertEquals(2 to 1, GameSolver.step(level, 2, 0, GameDir.DOWN))
    }

    @Test
    fun platesPointingAtEachOtherDoNotLoopForever() {
        val level = levelOf(
            2, 0,
            Triple(2, 1, GameCell.ARROW_RIGHT),
            Triple(3, 1, GameCell.ARROW_LEFT),
        )
        val landed = GameSolver.step(level, 2, 0, GameDir.DOWN)
        assertTrue(
            "шаг должен заканчиваться на одной из плит или быть запрещён, получено " + landed,
            landed == null || landed == 2 to 1 || landed == 3 to 1,
        )
    }

    @Test
    fun levelWithTwoPlatesStaysSolvableAndTrapFree() {
        val level = levelOf(
            0, 0,
            Triple(2, 1, GameCell.ARROW_RIGHT),
            Triple(3, 1, GameCell.ARROW_DOWN),
            Triple(5, 5, GameCell.CARROT),
            Triple(6, 0, GameCell.GOAL),
        )
        assertNotNull("уровень с двумя плитами должен быть проходимым", solveLevel(level))
        assertTrue("уровень с двумя плитами не должен иметь тупиков", trapStates(level).isEmpty())
    }

    @Test
    fun everyGeneratedLevelKeepsTwoPlatesAndStaysPassable() {
        (1L..500L).forEach { seed ->
            val level = GameLevelGenerator.generate(seed)
            assertEquals("seed " + seed + ": две плиты", 2, level.cells.count { it.arrowDir() != null })
            assertNotNull("seed " + seed + ": уровень с двумя плитами проходим", solveLevel(level))
            assertTrue("seed " + seed + ": тупиков нет", trapStates(level).isEmpty())
        }
    }
}
