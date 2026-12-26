package ru.thepirate.bunny.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Действие четырёх новых элементов на настоящих правилах игры: ключ и ворота, шлагбаум с односторонним
 * проходом, рычаг и мост через яму, норка-телепорт. Отрицательные случаи проверяются рядом с положительными:
 * ворота без ключа не пропускают, шлагбаум не пускает в обратную сторону, яма без моста блокирует шаг,
 * а норка переносит именно в парную норку.
 */
class GameNewElementsTest {

    private val goal = Triple(6, 5, GameCell.GOAL)

    // ---- ключ и ворота ----

    @Test
    fun gateDoesNotLetHeroThroughWithoutKey() {
        val level = levelOf(0, 0, Triple(1, 0, GameCell.GATE), Triple(2, 0, GameCell.CARROT), goal)
        assertNull("ворота без ключа не пропускают", GameSolver.step(level, stateAt(level, 0, 0), GameDir.RIGHT))
        assertEquals(GameHint.GATE_LOCKED, GameSolver.blockReason(level, stateAt(level, 0, 0), GameDir.RIGHT))
        val blocked = GameRules.move(roundAt(level, 0, 0), GameDir.RIGHT)
        assertEquals("герой остаётся перед воротами", 0 to 0, blocked.x to blocked.y)
        assertEquals("морковка за воротами не собрана", 0, blocked.carrotsGot)
        assertFalse(blocked.hasKey)
        assertEquals("подсказка объясняет, что нужен ключ", GameHint.GATE_LOCKED, blocked.hint)
        assertNotNull("с ключом в руках те же ворота проходимы", GameSolver.step(level, stateAt(level, 0, 0, hasKey = true), GameDir.RIGHT))
    }

    @Test
    fun keyOpensGateInBothDirections() {
        val level = levelOf(0, 0, Triple(1, 0, GameCell.KEY), Triple(2, 0, GameCell.GATE), Triple(3, 0, GameCell.CARROT), goal)
        var round = roundAt(level, 0, 0)
        round = GameRules.move(round, GameDir.RIGHT)
        assertTrue("ключ взят", round.hasKey)
        assertEquals(GameHint.KEY_TAKEN, round.hint)
        round = GameRules.move(round, GameDir.RIGHT)
        assertEquals("герой прошёл ворота", 2 to 0, round.x to round.y)
        round = GameRules.move(round, GameDir.RIGHT)
        assertEquals("морковка за воротами собрана", 1, round.carrotsGot)
        round = GameRules.move(round, GameDir.LEFT)
        round = GameRules.move(round, GameDir.LEFT)
        assertEquals("ворота открыты и обратно", 1 to 0, round.x to round.y)
        assertTrue("ключ не теряется", round.hasKey)
    }

    @Test
    fun keyIsTakenOnlyOnce() {
        val level = levelOf(0, 0, Triple(1, 0, GameCell.KEY), goal)
        var round = roundAt(level, 0, 0)
        round = GameRules.move(round, GameDir.RIGHT)
        round = GameRules.move(round, GameDir.LEFT)
        round = GameRules.move(round, GameDir.RIGHT)
        assertTrue("ключ остаётся у героя", round.hasKey)
        assertNull("повторный заход на клетку ключа не даёт новой подсказки", round.hint)
    }

    // ---- шлагбаум ----

    @Test
    fun barrierLetsHeroThroughOnlyInItsDirection() {
        val level = levelOf(0, 1, Triple(1, 1, GameCell.BARRIER_RIGHT), Triple(2, 1, GameCell.CARROT), goal)
        assertEquals("шлагбаум не толкает дальше", 1 to 1, stepFrom(level, 0, 1, GameDir.RIGHT))
        assertNull("против направления не войти", stepFrom(level, 2, 1, GameDir.LEFT))
        assertNull("сбоку не войти", stepFrom(level, 1, 0, GameDir.DOWN))
        assertNull("сбоку не войти", stepFrom(level, 1, 2, GameDir.UP))
        assertNull("обратно через шлагбаум не выйти", stepFrom(level, 1, 1, GameDir.LEFT))
        assertEquals("вперёд по направлению можно", 2 to 1, stepFrom(level, 1, 1, GameDir.RIGHT))
        assertEquals("вбок с шлагбаума можно", 1 to 0, stepFrom(level, 1, 1, GameDir.UP))
    }

    @Test
    fun everyBarrierDirectionWorksTheSameWay() {
        val barriers = mapOf(
            GameCell.BARRIER_UP to GameDir.UP,
            GameCell.BARRIER_DOWN to GameDir.DOWN,
            GameCell.BARRIER_LEFT to GameDir.LEFT,
            GameCell.BARRIER_RIGHT to GameDir.RIGHT,
        )
        barriers.forEach { (cell, dir) ->
            val before = 3 - dir.dx to 3 - dir.dy
            val after = 3 + dir.dx to 3 + dir.dy
            val level = levelOf(before.first, before.second, Triple(3, 3, cell), goal)
            assertEquals(cell.toString() + ": вход по направлению", 3 to 3, stepFrom(level, before.first, before.second, dir))
            assertNull(cell.toString() + ": вход против направления", stepFrom(level, after.first, after.second, dir.opposite()))
            assertNull(cell.toString() + ": обратный выход", stepFrom(level, 3, 3, dir.opposite()))
            assertEquals(cell.toString() + ": выход по направлению", after, stepFrom(level, 3, 3, dir))
        }
    }

    @Test
    fun barrierKeepsHeroAndExplainsWhy() {
        val level = levelOf(2, 1, Triple(1, 1, GameCell.BARRIER_RIGHT), goal)
        val round = roundAt(level, 2, 1)
        val blocked = GameRules.move(round, GameDir.LEFT)
        assertEquals("герой остаётся на месте", round.x to round.y, blocked.x to blocked.y)
        assertEquals(GameHint.BARRIER_WRONG_WAY, blocked.hint)
        assertEquals(GameHint.BARRIER_WRONG_WAY, GameSolver.blockReason(level, stateAt(level, 2, 1), GameDir.LEFT))
        assertEquals(GameHint.BARRIER_WRONG_WAY, GameSolver.blockReason(level, stateAt(level, 1, 1), GameDir.LEFT))
    }

    @Test
    fun barrierDoesNotPushUnlikeArrowPlate() {
        val barrier = levelOf(0, 1, Triple(1, 1, GameCell.BARRIER_RIGHT), Triple(2, 1, GameCell.CARROT), goal)
        val plate = levelOf(0, 1, Triple(1, 1, GameCell.ARROW_RIGHT), Triple(2, 1, GameCell.CARROT), goal)
        assertEquals("шлагбаум оставляет героя на клетке", 1 to 1, stepFrom(barrier, 0, 1, GameDir.RIGHT))
        assertNull("в шлагбаум сбоку не войти", stepFrom(barrier, 1, 0, GameDir.DOWN))
        assertEquals("плита со стрелкой уносит дальше", 2 to 1, stepFrom(plate, 1, 0, GameDir.DOWN))
    }

    // ---- рычаг и мост ----

    @Test
    fun pitBlocksUntilLeverIsPressed() {
        val level = levelOf(0, 0, Triple(1, 0, GameCell.BRIDGE_PIT), Triple(2, 0, GameCell.CARROT), Triple(0, 1, GameCell.LEVER), goal)
        assertNull("яма без моста блокирует шаг", GameSolver.step(level, stateAt(level, 0, 0), GameDir.RIGHT))
        assertEquals(GameHint.BRIDGE_UP, GameSolver.blockReason(level, stateAt(level, 0, 0), GameDir.RIGHT))
        var round = roundAt(level, 0, 0)
        round = GameRules.move(round, GameDir.RIGHT)
        assertEquals("герой остаётся перед ямой", 0 to 0, round.x to round.y)
        assertEquals(GameHint.BRIDGE_UP, round.hint)
        round = GameRules.move(round, GameDir.DOWN)
        assertTrue("рычаг нажат", round.bridgeOpen)
        assertEquals(GameHint.BRIDGE_OPEN, round.hint)
        round = GameRules.move(round, GameDir.UP)
        assertNull("обычный шаг снимает подсказку", round.hint)
        round = GameRules.move(round, GameDir.RIGHT)
        assertEquals("герой идёт по мосту", 1 to 0, round.x to round.y)
        round = GameRules.move(round, GameDir.RIGHT)
        assertEquals("морковка за ямой собрана", 1, round.carrotsGot)
        round = GameRules.move(round, GameDir.LEFT)
        round = GameRules.move(round, GameDir.LEFT)
        assertEquals("мост открыт в обе стороны", 0 to 0, round.x to round.y)
    }

    @Test
    fun bridgeStaysOpenAfterSteppingOnLeverAgain() {
        val level = levelOf(0, 0, Triple(0, 1, GameCell.LEVER), Triple(1, 0, GameCell.BRIDGE_PIT), goal)
        var round = roundAt(level, 0, 0)
        round = GameRules.move(round, GameDir.DOWN)
        round = GameRules.move(round, GameDir.UP)
        round = GameRules.move(round, GameDir.DOWN)
        assertTrue("мост остаётся открытым", round.bridgeOpen)
        assertNull("повторное нажатие не даёт новой подсказки", round.hint)
        assertNotNull("яма остаётся проходимой", GameSolver.step(level, stateAt(level, 0, 0, bridgeOpen = true), GameDir.RIGHT))
    }

    @Test
    fun plainPitStaysBlockedWhenBridgeIsOpen() {
        val level = levelOf(0, 0, Triple(1, 0, GameCell.PIT), Triple(0, 1, GameCell.LEVER), goal)
        val round = GameRules.move(roundAt(level, 0, 0), GameDir.DOWN)
        assertTrue(round.bridgeOpen)
        assertNull("обычная яма не закрывается мостом", GameSolver.step(level, stateAt(level, 0, 0, bridgeOpen = true), GameDir.RIGHT))
        assertNull("и подсказки у обычной ямы нет", GameSolver.blockReason(level, stateAt(level, 0, 0, bridgeOpen = true), GameDir.RIGHT))
    }

    // ---- норки ----

    @Test
    fun burrowMovesHeroToThePairedBurrow() {
        val level = levelOf(0, 0, Triple(1, 0, GameCell.HOLE), Triple(1, 3, GameCell.HOLE), goal)
        val step = GameSolver.resolve(level, stateAt(level, 0, 0), GameDir.RIGHT)
        assertNotNull("шаг в норку возможен", step)
        assertTrue("шаг в норку переносит", step!!.teleported)
        assertEquals("герой выходит из парной норки", 1 to 3, step.state.index % 7 to step.state.index / 7)
        val round = GameRules.move(roundAt(level, 0, 0), GameDir.RIGHT)
        assertEquals("герой стоит на парной норке, а не на той, в которую вошёл", 1 to 3, round.x to round.y)
        assertEquals(GameHint.TELEPORTED, round.hint)
        val back = GameRules.move(roundAt(level, 0, 3), GameDir.RIGHT)
        assertEquals("вторая норка ведёт в первую", 1 to 0, back.x to back.y)
    }

    @Test
    fun burrowDoesNotTeleportWhenHeroLeavesIt() {
        val level = levelOf(0, 0, Triple(1, 0, GameCell.HOLE), Triple(1, 3, GameCell.HOLE), goal)
        val round = GameRules.move(roundAt(level, 0, 0), GameDir.RIGHT)
        val left = GameRules.move(round, GameDir.LEFT)
        assertEquals("с клетки норки герой уходит обычным шагом", 0 to 3, left.x to left.y)
        val up = GameRules.move(round, GameDir.UP)
        assertEquals(1 to 2, up.x to up.y)
        assertNull("обычный шаг подсказки не даёт", up.hint)
    }

    @Test
    fun unpairedBurrowKeepsHeroOnIt() {
        val level = levelOf(0, 0, Triple(1, 0, GameCell.HOLE), goal)
        assertNull("непарной норки нет в парах", level.holePair(1))
        assertEquals("непарная норка не переносит", 1 to 0, stepFrom(level, 0, 0, GameDir.RIGHT))
    }

    @Test
    fun burrowsPairInOrderOfAppearance() {
        val level = levelOf(
            0, 0,
            Triple(1, 0, GameCell.HOLE),
            Triple(1, 1, GameCell.HOLE),
            Triple(1, 2, GameCell.HOLE),
            Triple(1, 3, GameCell.HOLE),
            goal,
        )
        assertEquals("первая норка ведёт во вторую", 1 to 1, stepFrom(level, 0, 0, GameDir.RIGHT))
        assertEquals("третья норка ведёт в четвёртую", 1 to 3, stepFrom(level, 0, 2, GameDir.RIGHT))
    }

    // ---- плиты со стрелкой и новые элементы ----

    @Test
    fun arrowPlateDoesNotPushHeroIntoLockedGateOrClosedPit() {
        val gate = levelOf(1, 1, Triple(1, 0, GameCell.ARROW_RIGHT), Triple(2, 0, GameCell.GATE), goal)
        assertNull("плита не заводит в закрытые ворота", GameSolver.step(gate, stateAt(gate, 1, 1), GameDir.UP))
        assertNotNull("в открытые ворота плита заводит", GameSolver.step(gate, stateAt(gate, 1, 1, hasKey = true), GameDir.UP))
        val pit = levelOf(1, 1, Triple(1, 0, GameCell.ARROW_RIGHT), Triple(2, 0, GameCell.BRIDGE_PIT), goal)
        assertNull("плита не заводит в яму без моста", GameSolver.step(pit, stateAt(pit, 1, 1), GameDir.UP))
        assertNotNull("на мост плита заводит", GameSolver.step(pit, stateAt(pit, 1, 1, bridgeOpen = true), GameDir.UP))
    }

    @Test
    fun arrowPlatePushesHeroIntoBurrow() {
        val level = levelOf(1, 1, Triple(1, 0, GameCell.ARROW_RIGHT), Triple(2, 0, GameCell.HOLE), Triple(5, 5, GameCell.HOLE), goal)
        assertEquals("плита заносит в норку, и герой выходит из парной", 5 to 5, stepFrom(level, 1, 1, GameDir.UP))
    }

    @Test
    fun arrowPlateCannotPushHeroBackThroughBarrier() {
        val level = levelOf(3, 0, Triple(3, 1, GameCell.ARROW_LEFT), Triple(2, 1, GameCell.BARRIER_RIGHT), goal)
        assertNull("плита не заводит в шлагбаум против его направления", stepFrom(level, 3, 0, GameDir.DOWN))
        val along = levelOf(1, 0, Triple(1, 1, GameCell.ARROW_RIGHT), Triple(2, 1, GameCell.BARRIER_RIGHT), goal)
        assertEquals("по направлению шлагбаума плита заносит", 2 to 1, stepFrom(along, 1, 0, GameDir.DOWN))
    }

    // ---- уровень со всеми четырьмя элементами ----

    @Test
    fun levelWithAllFourElementsIsWonThroughRules() {
        val level = levelOf(
            0, 0,
            Triple(1, 0, GameCell.KEY),
            Triple(2, 0, GameCell.GATE),
            Triple(3, 0, GameCell.CARROT),
            Triple(4, 0, GameCell.BARRIER_RIGHT),
            Triple(5, 0, GameCell.HOLE),
            Triple(6, 0, GameCell.CARROT),
            Triple(0, 1, GameCell.LEVER),
            Triple(1, 1, GameCell.BRIDGE_PIT),
            Triple(2, 1, GameCell.CARROT),
            Triple(5, 3, GameCell.HOLE),
            goal,
        )
        val path = listOf(
            GameDir.DOWN, GameDir.RIGHT, GameDir.RIGHT, GameDir.LEFT, GameDir.LEFT,
            GameDir.UP, GameDir.RIGHT, GameDir.RIGHT, GameDir.RIGHT, GameDir.RIGHT, GameDir.RIGHT,
            GameDir.UP, GameDir.UP, GameDir.RIGHT, GameDir.UP,
            GameDir.DOWN, GameDir.DOWN, GameDir.DOWN, GameDir.DOWN, GameDir.DOWN,
        )
        var round = roundAt(level, 0, 0)
        path.forEach { dir -> round = GameRules.move(round, dir) }
        assertTrue("ключ, ворота, шлагбаум, рычаг с мостом и норки пройдены", round.won)
        assertEquals(3, round.carrotsGot)
        assertTrue(round.hasKey)
        assertTrue(round.bridgeOpen)
    }
}
