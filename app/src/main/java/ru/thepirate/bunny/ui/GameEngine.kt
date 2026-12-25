package ru.thepirate.bunny.ui

import ru.thepirate.bunny.data.normalizedBestValue
import kotlin.random.Random

/** Клетка игрового поля мини-игры во время ожидания ответа Bunny. */
enum class GameCell {
    EMPTY,
    CARROT,
    STONE,
    FENCE,
    GRASS,
    PIT,
    ARROW_UP,
    ARROW_DOWN,
    ARROW_LEFT,
    ARROW_RIGHT,
    GOAL,
}

/** Направление шага по полю (в координатах сетки). */
enum class GameDir(val dx: Int, val dy: Int) {
    UP(0, -1),
    DOWN(0, 1),
    LEFT(-1, 0),
    RIGHT(1, 0),
}

/** Плиты со стрелками: вектор толчка, иначе null (обычный шаг). */
fun GameCell.arrowDir(): GameDir? = when (this) {
    GameCell.ARROW_UP -> GameDir.UP
    GameCell.ARROW_DOWN -> GameDir.DOWN
    GameCell.ARROW_LEFT -> GameDir.LEFT
    GameCell.ARROW_RIGHT -> GameDir.RIGHT
    else -> null
}

/**
 * Уровни упрощённого аналога Bobby Carrot: собрать все морковки, потом на выход.
 * Генератор детерминирован по seed и никогда не выдаёт непроходимый уровень:
 * кандидат проверяется решателем поиском в ширину по состоянию (позиция + собранные).
 * Отбрасывается и кандидат с тупиком: таким считается уровень, где из достижимого состояния
 * победа уже недостижима (например, плита со стрелкой заводит героя в карман без выхода).
 */
object GameLevelGenerator {
    const val COLS: Int = 7
    const val ROWS: Int = 6
    const val CARROT_COUNT: Int = 4
    const val STONE_COUNT: Int = 5
    const val FENCE_COUNT: Int = 4
    const val GRASS_COUNT: Int = 4
    const val PIT_COUNT: Int = 2
    const val ARROW_COUNT: Int = 2

    private const val MAX_ATTEMPTS: Int = 200

    /** Уровень вместе с начальной позицией героя. */
    data class Level(
        val cells: List<GameCell>,
        val startX: Int,
        val startY: Int,
    ) {
        val carrotTotal: Int = cells.count { it == GameCell.CARROT }

        fun cellAt(x: Int, y: Int): GameCell {
            if (x !in 0 until COLS || y !in 0 until ROWS) return GameCell.GRASS
            return cells[y * COLS + x]
        }
    }

    /** Отчёт генерации: сколько кандидатов перебрано и почему отброшено. */
    data class Report(
        val level: Level,
        val attempts: Int,
        val unsolvable: Int,
        val trapped: Int,
        val fallback: Boolean,
        /** Был ли тупик у первого проходимого кандидата: без проверки тупиков такой уровень ушёл бы в игру. */
        val firstSolvableTrapped: Boolean,
    )

    /** Детерминированный уровень по seed. Непроходимые кандидаты и кандидаты с тупиком отбрасываются. */
    fun generate(seed: Long): Level = generateReport(seed).level

    /** Тот же уровень вместе со статистикой перебора: сколько кандидатов было непроходимых и с тупиком. */
    fun generateReport(seed: Long): Report {
        val rng = Random(seed)
        var attempts = 0
        var unsolvable = 0
        var trapped = 0
        var firstSolvableSeen = false
        var firstSolvableTrapped = false
        repeat(MAX_ATTEMPTS) {
            val level = candidate(rng) ?: return@repeat
            attempts++
            if (!GameSolver.isSolvable(level)) {
                unsolvable++
                return@repeat
            }
            val trap = GameSolver.hasTrap(level)
            if (!firstSolvableSeen) {
                firstSolvableSeen = true
                firstSolvableTrapped = trap
            }
            if (trap) {
                trapped++
                return@repeat
            }
            return Report(level, attempts, unsolvable, trapped, fallback = false, firstSolvableTrapped = firstSolvableTrapped)
        }
        return Report(fallbackLevel(), attempts, unsolvable, trapped, fallback = true, firstSolvableTrapped = firstSolvableTrapped)
    }

    private fun candidate(rng: Random): Level? {
        val startX = rng.nextInt(0, COLS)
        val startY = rng.nextInt(0, ROWS)
        val reserved = mutableSetOf(startX to startY)
        fun pick(count: Int): MutableList<Int> {
            val out = mutableListOf<Int>()
            var guard = 0
            while (out.size < count && guard++ < 500) {
                val x = rng.nextInt(0, COLS)
                val y = rng.nextInt(0, ROWS)
                if (!reserved.add(x to y)) continue
                out += y * COLS + x
            }
            return out
        }
        val carrots = pick(CARROT_COUNT)
        val stones = pick(STONE_COUNT)
        val fences = pick(FENCE_COUNT)
        val grasses = pick(GRASS_COUNT)
        val pits = pick(PIT_COUNT)
        val arrows = pick(ARROW_COUNT)
        val goals = pick(1)
        if (carrots.size < CARROT_COUNT || goals.isEmpty()) return null
        val cells = MutableList(COLS * ROWS) { GameCell.EMPTY }
        fun place(indices: List<Int>, cell: GameCell) {
            indices.forEach { cells[it] = cell }
        }
        place(carrots, GameCell.CARROT)
        place(stones, GameCell.STONE)
        place(fences, GameCell.FENCE)
        place(grasses, GameCell.GRASS)
        place(pits, GameCell.PIT)
        arrows.forEach { index ->
            cells[index] = when (rng.nextInt(4)) {
                0 -> GameCell.ARROW_UP
                1 -> GameCell.ARROW_DOWN
                2 -> GameCell.ARROW_LEFT
                else -> GameCell.ARROW_RIGHT
            }
        }
        cells[goals.single()] = GameCell.GOAL
        return Level(cells, startX, startY)
    }

    /** Запасной уровень, если перебор кандидатов по какой-то причине не дал решения. */
    internal fun fallbackLevel(): Level {
        val cells = MutableList(COLS * ROWS) { GameCell.EMPTY }
        fun at(x: Int, y: Int): Int = y * COLS + x
        cells[at(1, 0)] = GameCell.CARROT
        cells[at(3, 1)] = GameCell.CARROT
        cells[at(5, 2)] = GameCell.CARROT
        cells[at(2, 4)] = GameCell.CARROT
        cells[at(6, 0)] = GameCell.GOAL
        cells[at(2, 2)] = GameCell.STONE
        cells[at(4, 1)] = GameCell.STONE
        cells[at(1, 3)] = GameCell.STONE
        cells[at(5, 4)] = GameCell.STONE
        cells[at(6, 4)] = GameCell.STONE
        cells[at(4, 3)] = GameCell.FENCE
        cells[at(2, 5)] = GameCell.FENCE
        cells[at(6, 2)] = GameCell.FENCE
        cells[at(1, 1)] = GameCell.FENCE
        cells[at(0, 4)] = GameCell.GRASS
        cells[at(3, 5)] = GameCell.GRASS
        cells[at(5, 5)] = GameCell.GRASS
        cells[at(4, 0)] = GameCell.GRASS
        cells[at(6, 5)] = GameCell.PIT
        cells[at(0, 1)] = GameCell.PIT
        cells[at(6, 1)] = GameCell.ARROW_LEFT
        cells[at(0, 2)] = GameCell.ARROW_RIGHT
        return Level(cells, startX = 0, startY = 0)
    }
}

/** Решатель и правила движения. Один шаг может сработать цепочкой плит со стрелками. */
object GameSolver {
    /** Один резолв шага из (x, y) в направлении dir; null, если шаг запрещён. */
    fun step(level: GameLevelGenerator.Level, x: Int, y: Int, dir: GameDir): Pair<Int, Int>? {
        val nx = x + dir.dx
        val ny = y + dir.dy
        if (nx !in 0 until GameLevelGenerator.COLS || ny !in 0 until GameLevelGenerator.ROWS) return null
        return when (level.cellAt(nx, ny)) {
            GameCell.STONE, GameCell.FENCE, GameCell.GRASS, GameCell.PIT -> null
            else -> resolveArrow(level, nx, ny, dir, depth = 0)
        }
    }

    private fun resolveArrow(
        level: GameLevelGenerator.Level,
        x: Int,
        y: Int,
        incoming: GameDir,
        depth: Int,
    ): Pair<Int, Int>? {
        val push = level.cellAt(x, y).arrowDir() ?: return x to y
        if (depth > GameLevelGenerator.COLS * GameLevelGenerator.ROWS) return null
        if (push == incoming) return x to y
        val nx = x + push.dx
        val ny = y + push.dy
        if (nx !in 0 until GameLevelGenerator.COLS || ny !in 0 until GameLevelGenerator.ROWS) return null
        return when (level.cellAt(nx, ny)) {
            GameCell.STONE, GameCell.FENCE, GameCell.GRASS, GameCell.PIT -> null
            else -> resolveArrow(level, nx, ny, push, depth + 1) ?: (x to y)
        }
    }

    /** Проходим ли уровень: есть путь, собирающий все морковки и доходящий до выхода. */
    fun isSolvable(level: GameLevelGenerator.Level): Boolean = shortestSolution(level) != null

    /** Кратчайший путь решения (список направлений) или null, если решения нет. */
    fun shortestSolution(level: GameLevelGenerator.Level): List<GameDir>? {
        val carrots = level.cells.withIndex()
            .filter { it.value == GameCell.CARROT }
            .map { it.index }
        val goalIndex = level.cells.indexOf(GameCell.GOAL)
        if (goalIndex < 0) return null
        val start = level.startY * GameLevelGenerator.COLS + level.startX
        val startMask = maskAt(carrots, start)
        if (start == goalIndex && startMask == fullMask(carrots.size)) return emptyList()
        val seen = mutableSetOf(start to startMask)
        val parent = mutableMapOf<Pair<Int, Int>, Pair<Pair<Int, Int>, GameDir>>()
        val queue = ArrayDeque<Pair<Int, Int>>()
        queue.add(start to startMask)
        while (queue.isNotEmpty()) {
            val (index, mask) = queue.removeFirst()
            val x = index % GameLevelGenerator.COLS
            val y = index / GameLevelGenerator.COLS
            for (dir in GameDir.entries) {
                val landed = step(level, x, y, dir) ?: continue
                val nextIndex = landed.second * GameLevelGenerator.COLS + landed.first
                val nextMask = mask or maskAt(carrots, nextIndex)
                val key = nextIndex to nextMask
                if (!seen.add(key)) continue
                parent[key] = (index to mask) to dir
                if (nextIndex == goalIndex && nextMask == fullMask(carrots.size)) {
                    return reconstruct(parent, key)
                }
                queue.add(key)
            }
        }
        return null
    }

    /**
     * Есть ли достижимое состояние, из которого победа уже недостижима: тупик без выхода.
     * Состояние - позиция героя и набор собранных морковок; после победы ходов нет.
     */
    fun hasTrap(level: GameLevelGenerator.Level): Boolean {
        val cols = GameLevelGenerator.COLS
        val carrots = level.cells.withIndex()
            .filter { it.value == GameCell.CARROT }
            .map { it.index }
        val goalIndex = level.cells.indexOf(GameCell.GOAL)
        if (goalIndex < 0) return true
        val full = fullMask(carrots.size)
        val startIndex = level.startY * cols + level.startX
        val start = startIndex to maskAt(carrots, startIndex)
        val reverse = mutableMapOf<Pair<Int, Int>, MutableList<Pair<Int, Int>>>()
        val wins = mutableSetOf<Pair<Int, Int>>()
        val seen = mutableSetOf(start)
        val queue = ArrayDeque<Pair<Int, Int>>()
        queue.add(start)
        while (queue.isNotEmpty()) {
            val (index, mask) = queue.removeFirst()
            if (index == goalIndex && mask == full) {
                wins += index to mask
                continue
            }
            val x = index % cols
            val y = index / cols
            for (dir in GameDir.entries) {
                val landed = step(level, x, y, dir) ?: continue
                val nextIndex = landed.second * cols + landed.first
                val next = nextIndex to (mask or maskAt(carrots, nextIndex))
                reverse.getOrPut(next) { mutableListOf() } += index to mask
                if (seen.add(next)) queue.add(next)
            }
        }
        if (wins.isEmpty()) return true
        val good = mutableSetOf<Pair<Int, Int>>()
        val back = ArrayDeque<Pair<Int, Int>>()
        wins.forEach { state ->
            if (good.add(state)) back.add(state)
        }
        while (back.isNotEmpty()) {
            val state = back.removeFirst()
            reverse[state].orEmpty().forEach { previous ->
                if (good.add(previous)) back.add(previous)
            }
        }
        return seen.any { it !in good }
    }

    private fun reconstruct(
        parent: Map<Pair<Int, Int>, Pair<Pair<Int, Int>, GameDir>>,
        goal: Pair<Int, Int>,
    ): List<GameDir> {
        val path = mutableListOf<GameDir>()
        var cur = goal
        while (true) {
            val (prev, dir) = parent[cur] ?: break
            path += dir
            cur = prev
        }
        return path.reversed()
    }

    private fun maskAt(carrots: List<Int>, index: Int): Int {
        val pos = carrots.indexOf(index)
        return if (pos < 0) 0 else 1 shl pos
    }

    private fun fullMask(count: Int): Int = if (count == 0) 0 else (1 shl count) - 1
}

/** Игровой раунд: позиция, собранные морковки, таймер, лучший результат. */
data class GameRound(
    val level: GameLevelGenerator.Level,
    val x: Int,
    val y: Int,
    val carrotsGot: Int = 0,
    val collected: Set<Int> = emptySet(),
    val elapsedSec: Int = 0,
    val playing: Boolean = true,
    val won: Boolean = false,
    val best: Int = 0,
) {
    val goalOpen: Boolean get() = carrotsGot >= level.carrotTotal
}

object GameRules {
    fun start(seed: Long, best: Int): GameRound {
        val level = GameLevelGenerator.generate(seed)
        return GameRound(
            level = level,
            x = level.startX,
            y = level.startY,
            best = normalizedBestValue(best, level.carrotTotal),
        )
    }

    /** Шаг в направлении dir. Стены, ямы и граница блокируют; плиты ведут по цепочке. */
    fun move(round: GameRound, dir: GameDir): GameRound {
        if (!round.playing || round.won) return round
        val landed = GameSolver.step(round.level, round.x, round.y, dir) ?: return round
        val (nx, ny) = landed
        val index = ny * GameLevelGenerator.COLS + nx
        val isFreshCarrot = round.level.cells[index] == GameCell.CARROT && index !in round.collected
        val got = round.carrotsGot + if (isFreshCarrot) 1 else 0
        val won = round.level.cells[index] == GameCell.GOAL && got >= round.level.carrotTotal
        return round.copy(
            x = nx,
            y = ny,
            carrotsGot = got,
            collected = if (isFreshCarrot) round.collected + index else round.collected,
            won = won,
            playing = !won,
            best = if (won) maxOf(round.best, got) else round.best,
        )
    }

    fun tick(round: GameRound): GameRound =
        if (round.playing && !round.won) round.copy(elapsedSec = round.elapsedSec + 1) else round

    fun finish(round: GameRound): GameRound =
        if (!round.playing) round else round.copy(
            playing = false,
            best = maxOf(round.best, round.carrotsGot),
        )

    fun restart(round: GameRound, seed: Long): GameRound {
        val started = start(seed, round.best)
        return started.copy(best = maxOf(round.best, if (round.won) round.carrotsGot else 0))
    }
}
