package ru.thepirate.bunny.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Роль каждого объекта мини-игры: плита со стрелкой, камень, забор, куст, яма, морковка на грядке,
 * мишень и таймер. Каждый тест показывает действие объекта на настоящих правилах игры.
 */
class GameObjectRolesTest {

    @Test
    fun arrowPlateCarriesHeroAlongItsDirection() {
        // Герой входит в плиту сверху, плита смотрит вправо: его сносит вправо, а не вниз.
        val level = levelOf(2, 0, Triple(2, 1, GameCell.ARROW_RIGHT))
        assertEquals(3 to 1, GameSolver.step(level, 2, 0, GameDir.DOWN))
        val moved = GameRules.move(GameRound(level = level, x = 2, y = 0), GameDir.DOWN)
        assertEquals(3, moved.x)
        assertEquals(1, moved.y)
    }

    @Test
    fun arrowPlateKeepsHeroWhenEnteredAlongItsDirection() {
        // Шаг совпадает со стрелкой: герой остаётся на плите и дальше не едет.
        val level = levelOf(1, 1, Triple(2, 1, GameCell.ARROW_RIGHT))
        assertEquals(2 to 1, GameSolver.step(level, 1, 1, GameDir.RIGHT))
    }

    @Test
    fun arrowPlateDoesNotLetHeroThroughOtherDirections() {
        // Плита смотрит вверх: герой идёт вправо, но сквозь плиту не проходит - его уносит вверх.
        val free = levelOf(1, 1, Triple(2, 1, GameCell.ARROW_UP))
        assertEquals(2 to 0, GameSolver.step(free, 1, 1, GameDir.RIGHT))
        // Над плитой камень: шаг запрещён, пройти сквозь плиту вправо или влево нельзя.
        val blocked = levelOf(1, 1, Triple(2, 1, GameCell.ARROW_UP), Triple(2, 0, GameCell.STONE))
        assertNull("сквозь плиту вправо нельзя", GameSolver.step(blocked, 1, 1, GameDir.RIGHT))
        assertNull("сквозь плиту влево нельзя", GameSolver.step(blocked, 3, 1, GameDir.LEFT))
        // Снизу вверх - вдоль стрелки: герой встаёт на плиту и в камень не проходит.
        assertEquals("вдоль стрелки герой встаёт на плиту", 2 to 1, GameSolver.step(blocked, 2, 2, GameDir.UP))
    }

    @Test
    fun stoneFenceHedgeAndPitBlockTheStep() {
        listOf(GameCell.STONE, GameCell.FENCE, GameCell.GRASS, GameCell.PIT).forEach { obstacle ->
            val level = levelOf(0, 0, Triple(1, 0, obstacle))
            assertNull(obstacle.toString() + " должен блокировать шаг", GameSolver.step(level, 0, 0, GameDir.RIGHT))
            val round = GameRound(level = level, x = 0, y = 0)
            assertEquals(obstacle.toString() + ": герой остаётся на месте", round, GameRules.move(round, GameDir.RIGHT))
        }
    }

    @Test
    fun borderBlocksTheStep() {
        val level = levelOf(0, 0)
        assertNull(GameSolver.step(level, 0, 0, GameDir.LEFT))
        assertNull(GameSolver.step(level, 0, 0, GameDir.UP))
        val round = GameRound(level = level, x = 0, y = 0)
        assertEquals(round, GameRules.move(round, GameDir.LEFT))
        assertEquals(round, GameRules.move(round, GameDir.UP))
    }

    @Test
    fun carrotIsCollectedOnceAndItsCellStaysAPassableBed() {
        val level = levelOf(0, 0, Triple(1, 0, GameCell.CARROT))
        var round = GameRound(level = level, x = 0, y = 0)
        round = GameRules.move(round, GameDir.RIGHT)
        assertEquals("морковка снята со счёта", 1, round.carrotsGot)
        assertEquals(setOf(1), round.collected)
        assertEquals("клетка остаётся грядкой", GameCell.CARROT, level.cellAt(1, 0))
        round = GameRules.move(round, GameDir.LEFT)
        round = GameRules.move(round, GameDir.RIGHT)
        assertEquals("повторный заход на грядку не считает морковку снова", 1, round.carrotsGot)
        assertEquals(1, round.level.carrotTotal)
    }

    @Test
    fun goalStaysLockedUntilAllCarrotsAndWinsOnlyWhenOpen() {
        val level = levelOf(
            0, 0,
            Triple(1, 0, GameCell.GOAL),
            Triple(2, 0, GameCell.CARROT),
            Triple(0, 1, GameCell.CARROT),
        )
        var round = GameRound(level = level, x = 0, y = 0)
        assertFalse("мишень закрыта на старте", round.goalOpen)
        round = GameRules.move(round, GameDir.RIGHT)
        assertFalse("мишень без морковок не даёт победы", round.won)
        assertTrue(round.playing)
        round = GameRules.move(round, GameDir.RIGHT)
        assertEquals(1, round.carrotsGot)
        assertFalse("после первой морковки мишень ещё закрыта", round.goalOpen)
        round = GameRules.move(round, GameDir.LEFT)
        assertFalse("не все морковки собраны - победы нет", round.won)
        round = GameRules.move(round, GameDir.LEFT)
        round = GameRules.move(round, GameDir.DOWN)
        assertEquals(2, round.carrotsGot)
        assertTrue("после всех морковок мишень открыта", round.goalOpen)
        assertFalse("сама по себе последняя морковка победы не даёт", round.won)
        round = GameRules.move(round, GameDir.UP)
        round = GameRules.move(round, GameDir.RIGHT)
        assertTrue("победа на открытой мишени", round.won)
        assertFalse(round.playing)
        assertEquals("после победы ходов нет", round, GameRules.move(round, GameDir.LEFT))
    }

    @Test
    fun timerRunsOnlyWhileRoundIsPlayingAndRulesAreClosed() {
        assertTrue(gameTimerTicks(playing = true, won = false, rulesOpen = false))
        assertFalse("на окне правил таймер стоит", gameTimerTicks(playing = true, won = false, rulesOpen = true))
        assertFalse("после победы таймер стоит", gameTimerTicks(playing = true, won = true, rulesOpen = false))
        assertFalse("после закрытия игры таймер стоит", gameTimerTicks(playing = false, won = false, rulesOpen = false))

        val round = GameRules.start(seed = 7L, best = 0)
        assertEquals(1, GameRules.tick(round).elapsedSec)
        assertEquals(2, GameRules.tick(GameRules.tick(round)).elapsedSec)
        assertEquals("закрытый раунд не идёт", 0, GameRules.tick(round.copy(playing = false)).elapsedSec)
        assertEquals("выигранный раунд не идёт", 0, GameRules.tick(round.copy(won = true)).elapsedSec)
    }
}
