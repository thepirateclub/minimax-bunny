package ru.thepirate.bunny.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Поиск генератора против независимой копии правил: длина и число кратчайших решений, тупики и сам шаг
 * обязаны совпадать на уровнях генератора. Копия правил (oracleStep) не зовёт GameSolver.step.
 */
class GameSearchAgreementTest {
    private companion object {
        /** Сколько разных зёрен проверяется в поиске. */
        const val SEEDS = 1000

        /** Сколько разных зёрен проверяется по шагам из всех достижимых состояний. */
        const val STEP_SEEDS = 200
    }

    @Test
    fun generatorSearchAgreesWithIndependentRules() {
        for (seed in 1L..SEEDS) {
            val level = GameLevelGenerator.generate(seed)
            val oracle = oracleSolutions(level)
            val search = GameLevelGenerator.solutions(level)
            assertEquals("seed " + seed + ": длина решения", oracle.first, search.length)
            assertEquals("seed " + seed + ": число кратчайших решений", oracle.second, search.count)
            assertEquals("seed " + seed + ": тупики", trapStates(level).isNotEmpty(), GameLevelGenerator.hasDeadEnd(level))
        }
    }

    @Test
    fun shortestSolutionCountIsExactOnAHandMadeLevel() {
        // Пустое поле, старт в (0, 0), мишень в (2, 2): кратчайших путей ровно 6 (две клетки вправо и две вниз).
        val level = levelOf(0, 0, Triple(2, 2, GameCell.GOAL))
        assertEquals(4, oracleSolutions(level).first)
        assertEquals(6L, oracleSolutions(level).second)
        assertEquals(6L, GameLevelGenerator.solutions(level).count)
        // Камень на (1, 0) закрывает все три пути, начинающихся шагом вправо: кратчайших путей остаётся 3.
        val blocked = levelOf(0, 0, Triple(2, 2, GameCell.GOAL), Triple(1, 0, GameCell.STONE))
        assertEquals(3L, oracleSolutions(blocked).second)
        assertEquals(3L, GameLevelGenerator.solutions(blocked).count)
    }

    @Test
    fun independentStepAgreesWithSolverOnEveryReachableState() {
        for (seed in 1L..STEP_SEEDS) {
            val level = GameLevelGenerator.generate(seed)
            val start = level.startState
            val seen = mutableSetOf(start)
            val queue = ArrayDeque<GameState>()
            queue.add(start)
            while (queue.isNotEmpty()) {
                val state = queue.removeFirst()
                GameDir.entries.forEach { dir ->
                    val oracle = oracleStep(level, state, dir)
                    assertEquals("seed " + seed + ": шаг " + dir + " из " + state, GameSolver.step(level, state, dir), oracle)
                    if (oracle != null && seen.add(oracle)) queue.add(oracle)
                }
            }
        }
    }
}
