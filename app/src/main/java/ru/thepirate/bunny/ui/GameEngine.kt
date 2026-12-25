package ru.thepirate.bunny.ui

import ru.thepirate.bunny.data.normalizedBestValue
import kotlin.random.Random

/** Клетка игрового поля мини-игры во время ожидания ответа Bunny. */
enum class GameCell {
    /** Тропинка, по которой ходит герой. */
    DIRT,

    /** Живая изгородь: стена. */
    GRASS,

    /** Каменный блок на тропинке. */
    STONE,

    /** Забор на тропинке. */
    FENCE,

    /** Морковка на тропинке. */
    CARROT,
}

/** Направление шага по полю (в координатах сетки). */
enum class GameDir(val dx: Int, val dy: Int) {
    UP(0, -1),
    DOWN(0, 1),
    LEFT(-1, 0),
    RIGHT(1, 0),
}

/** Можно ли встать на клетку: тропинка и морковка проходимы, изгородь, камень и забор - нет. */
fun GameCell.isWalkable(): Boolean = this == GameCell.DIRT || this == GameCell.CARROT

/**
 * Упрощённый аналог Bobby Carrot: поле из тропинок и живой изгороди, на тропинках морковки,
 * камни и заборы. Уровень пройден, когда собраны все морковки.
 * Генератор детерминирован по seed и никогда не выдаёт непроходимый уровень: кандидат проверяется
 * решателем поиском в ширину по состоянию (позиция + собранные морковки).
 */
object GameLevelGenerator {
    const val COLS: Int = 7
    const val ROWS: Int = 6
    const val CARROT_COUNT: Int = 6
    const val STONE_COUNT: Int = 3
    const val FENCE_COUNT: Int = 3

    private const val DIRT_MIN = 22
    private const val DIRT_MAX = 28
    private const val MAX_ATTEMPTS = 200
    private const val CORRIDOR_PERCENT = 75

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

    /** Детерминированный уровень по seed. Непроходимые кандидаты отбрасываются решателем. */
    fun generate(seed: Long): Level {
        val rng = Random(seed)
        repeat(MAX_ATTEMPTS) {
            val level = candidate(rng)
            if (level != null && GameSolver.isSolvable(level)) return level
        }
        return fallbackLevel()
    }

    private fun candidate(rng: Random): Level? {
        val dirt = carve(rng) ?: return null
        val cells = MutableList(COLS * ROWS) { if (dirt[it]) GameCell.DIRT else GameCell.GRASS }
        val open = dirt.indices.filter { dirt[it] }.toMutableList()

        // Камень и забор ставятся только туда, где все проходимые клетки остаются связанными.
        fun place(cell: GameCell, count: Int): Boolean {
            var placed = 0
            var guard = 0
            while (placed < count && guard++ < 200 && open.isNotEmpty()) {
                val index = open[rng.nextInt(open.size)]
                cells[index] = cell
                if (cell == GameCell.CARROT || walkableConnected(cells)) {
                    open.removeAt(open.indexOf(index))
                    placed++
                } else {
                    cells[index] = GameCell.DIRT
                }
            }
            return placed == count
        }

        if (!place(GameCell.STONE, STONE_COUNT)) return null
        if (!place(GameCell.FENCE, FENCE_COUNT)) return null
        if (!place(GameCell.CARROT, CARROT_COUNT)) return null
        if (open.isEmpty()) return null
        val start = open[rng.nextInt(open.size)]
        return Level(cells, startX = start % COLS, startY = start / COLS)
    }

    /**
     * Тропинки растут от случайной клетки. В 75 % случаев выбирается клетка, у которой ровно один
     * сосед-тропинка: так получаются коридоры, а не открытая поляна.
     */
    private fun carve(rng: Random): BooleanArray? {
        val dirt = BooleanArray(COLS * ROWS)
        val target = rng.nextInt(DIRT_MIN, DIRT_MAX + 1)
        dirt[rng.nextInt(COLS * ROWS)] = true
        var count = 1
        var guard = 0
        while (count < target && guard++ < 2000) {
            val frontier = dirt.indices.filter { !dirt[it] && dirtNeighbors(dirt, it) > 0 }
            if (frontier.isEmpty()) break
            val corridors = frontier.filter { dirtNeighbors(dirt, it) == 1 }
            val pool = if (corridors.isNotEmpty() && rng.nextInt(100) < CORRIDOR_PERCENT) corridors else frontier
            dirt[pool[rng.nextInt(pool.size)]] = true
            count++
        }
        return if (count >= DIRT_MIN) dirt else null
    }

    private fun dirtNeighbors(dirt: BooleanArray, index: Int): Int {
        val x = index % COLS
        val y = index / COLS
        var count = 0
        for (dir in GameDir.entries) {
            val nx = x + dir.dx
            val ny = y + dir.dy
            if (nx in 0 until COLS && ny in 0 until ROWS && dirt[ny * COLS + nx]) count++
        }
        return count
    }

    /** Все проходимые клетки связаны между собой. */
    private fun walkableConnected(cells: List<GameCell>): Boolean {
        val first = cells.indexOfFirst { it.isWalkable() }
        if (first < 0) return false
        val seen = BooleanArray(cells.size)
        val queue = ArrayDeque<Int>()
        queue.add(first)
        seen[first] = true
        var visited = 0
        while (queue.isNotEmpty()) {
            val index = queue.removeFirst()
            visited++
            val x = index % COLS
            val y = index / COLS
            for (dir in GameDir.entries) {
                val nx = x + dir.dx
                val ny = y + dir.dy
                if (nx !in 0 until COLS || ny !in 0 until ROWS) continue
                val next = ny * COLS + nx
                if (!seen[next] && cells[next].isWalkable()) {
                    seen[next] = true
                    queue.add(next)
                }
            }
        }
        return visited == cells.count { it.isWalkable() }
    }

    /**
     * Запасной уровень, если перебор кандидатов по какой-то причине не дал решения.
     * G - изгородь, D - тропинка, C - морковка, S - камень, F - забор.
     */
    internal fun fallbackLevel(): Level {
        val rows = listOf(
            "GCFSCDG",
            "GDGGGDG",
            "GCDDGCS",
            "GGGCGDF",
            "GFSDDCG",
            "GGGGGGG",
        )
        val cells = rows.flatMap { row ->
            row.map { mark ->
                when (mark) {
                    'D' -> GameCell.DIRT
                    'C' -> GameCell.CARROT
                    'S' -> GameCell.STONE
                    'F' -> GameCell.FENCE
                    else -> GameCell.GRASS
                }
            }
        }
        return Level(cells, startX = 3, startY = 4)
    }
}

/** Решатель: один шаг героя и поиск кратчайшего пути, собирающего все морковки. */
object GameSolver {
    /** Один шаг из (x, y) в направлении dir; null, если шаг запрещён. */
    fun step(level: GameLevelGenerator.Level, x: Int, y: Int, dir: GameDir): Pair<Int, Int>? {
        val nx = x + dir.dx
        val ny = y + dir.dy
        if (nx !in 0 until GameLevelGenerator.COLS || ny !in 0 until GameLevelGenerator.ROWS) return null
        return if (level.cellAt(nx, ny).isWalkable()) nx to ny else null
    }

    /** Проходим ли уровень: есть путь, собирающий все морковки. */
    fun isSolvable(level: GameLevelGenerator.Level): Boolean = shortestSolution(level) != null

    /** Кратчайший путь решения (список направлений) или null, если решения нет. */
    fun shortestSolution(level: GameLevelGenerator.Level): List<GameDir>? {
        val carrots = level.cells.withIndex()
            .filter { it.value == GameCell.CARROT }
            .map { it.index }
        val start = level.startY * GameLevelGenerator.COLS + level.startX
        val startMask = maskAt(carrots, start)
        if (startMask == fullMask(carrots.size)) return emptyList()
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
                if (nextMask == fullMask(carrots.size)) return reconstruct(parent, key)
                queue.add(key)
            }
        }
        return null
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
    val carrotsLeft: Int get() = (level.carrotTotal - carrotsGot).coerceAtLeast(0)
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

    /** Шаг в направлении dir. Изгородь, камни, заборы и граница блокируют; морковка собирается. */
    fun move(round: GameRound, dir: GameDir): GameRound {
        if (!round.playing || round.won) return round
        val landed = GameSolver.step(round.level, round.x, round.y, dir) ?: return round
        val (nx, ny) = landed
        val index = ny * GameLevelGenerator.COLS + nx
        val isFreshCarrot = round.level.cells[index] == GameCell.CARROT && index !in round.collected
        val got = round.carrotsGot + if (isFreshCarrot) 1 else 0
        val won = got >= round.level.carrotTotal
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
