package ru.thepirate.bunny.ui

import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Роль старых объектов (камни, заборы, кусты, ямы, плиты со стрелками) в уровнях генератора.
 * Проверяется независимой копией правил: без объекта уровень непроходим, либо кратчайшее решение
 * другой длины, либо кратчайших решений стало другое число, либо охраняемый новый элемент перестал
 * быть обязательным.
 */
class GameOldObjectRolesTest {
    private companion object {
        /** Сколько разных зёрен проверяется в каждом тесте. */
        const val SEEDS = 1000
    }

    @Test
    fun everyOldObjectDecidesTheSolution() {
        val idle = mutableListOf<String>()
        for (seed in 1L..SEEDS) {
            val level = GameLevelGenerator.generate(seed)
            idle += idleOldObjects(level).map { index -> "seed " + seed + ": клетка " + index + " " + level.cells[index] }
        }
        assertTrue("объекты без роли: " + idle.take(10), idle.isEmpty())
    }

    @Test
    fun fallbackLevelKeepsRoleOfEveryOldObject() {
        val level = GameLevelGenerator.fallbackLevel()
        val idle = idleOldObjects(level)
        assertTrue("запасной уровень, объекты без роли: " + idle, idle.isEmpty())
    }
}
