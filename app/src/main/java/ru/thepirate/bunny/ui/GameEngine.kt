package ru.thepirate.bunny.ui

import ru.thepirate.bunny.data.normalizedBestValue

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
    KEY,
    GATE,
    BARRIER_UP,
    BARRIER_DOWN,
    BARRIER_LEFT,
    BARRIER_RIGHT,
    LEVER,
    BRIDGE_PIT,
    HOLE,
}

/** Направление шага по полю (в координатах сетки). */
enum class GameDir(val dx: Int, val dy: Int) {
    UP(0, -1),
    DOWN(0, 1),
    LEFT(-1, 0),
    RIGHT(1, 0),
}

/** Обратное направление: шаг обратно через шлагбаум запрещён. */
fun GameDir.opposite(): GameDir = when (this) {
    GameDir.UP -> GameDir.DOWN
    GameDir.DOWN -> GameDir.UP
    GameDir.LEFT -> GameDir.RIGHT
    GameDir.RIGHT -> GameDir.LEFT
}

/** Плиты со стрелками: вектор толчка, иначе null (обычный шаг). */
fun GameCell.arrowDir(): GameDir? = when (this) {
    GameCell.ARROW_UP -> GameDir.UP
    GameCell.ARROW_DOWN -> GameDir.DOWN
    GameCell.ARROW_LEFT -> GameDir.LEFT
    GameCell.ARROW_RIGHT -> GameDir.RIGHT
    else -> null
}

/** Шлагбаум: единственное направление, в котором через него можно пройти. */
fun GameCell.barrierDir(): GameDir? = when (this) {
    GameCell.BARRIER_UP -> GameDir.UP
    GameCell.BARRIER_DOWN -> GameDir.DOWN
    GameCell.BARRIER_LEFT -> GameDir.LEFT
    GameCell.BARRIER_RIGHT -> GameDir.RIGHT
    else -> null
}

/** Подсказка о новом элементе: почему шаг не сделан или что только что произошло. */
enum class GameHint {
    GATE_LOCKED,
    BARRIER_WRONG_WAY,
    BRIDGE_UP,
    KEY_TAKEN,
    BRIDGE_OPEN,
    TELEPORTED,
}

/** Состояние прохождения: клетка героя, маска собранных морковок, ключ в руках и открытый мост. */
data class GameState(
    val index: Int,
    val carrots: Int,
    val hasKey: Boolean = false,
    val bridgeOpen: Boolean = false,
)

/** Результат шага: новое состояние и признак переноса через норку. */
data class GameStep(val state: GameState, val teleported: Boolean)

/**
 * Решатель и правила движения. Один шаг может сработать цепочкой плит со стрелками.
 * Новые элементы зависят от состояния: ворота проходимы только с ключом, яма - только с мостом,
 * шлагбаум пускает только по своему направлению и не пускает обратно, норка переносит в парную.
 */
object GameSolver {
    private const val MAX_CHAIN: Int = GameLevelGenerator.COLS * GameLevelGenerator.ROWS

    /** Шаг из состояния state в направлении dir; null, если шаг запрещён. */
    fun step(level: GameLevelGenerator.Level, state: GameState, dir: GameDir): GameState? =
        resolve(level, state, dir)?.state

    /** Шаг вместе с признаком переноса через норку; null, если шаг запрещён. */
    fun resolve(level: GameLevelGenerator.Level, state: GameState, dir: GameDir): GameStep? {
        val x = state.index % GameLevelGenerator.COLS
        val y = state.index / GameLevelGenerator.COLS
        if (leavesAgainstBarrier(level.cellAt(x, y), dir)) return null
        val nx = x + dir.dx
        val ny = y + dir.dy
        if (nx !in 0 until GameLevelGenerator.COLS || ny !in 0 until GameLevelGenerator.ROWS) return null
        if (!canEnter(level.cellAt(nx, ny), state, dir)) return null
        val landed = resolveArrow(level, state, nx, ny, dir, depth = 0) ?: return null
        return settle(level, state, landed)
    }

    /** Чем помешал новый элемент; null - обычное препятствие, граница или свободный шаг. */
    fun blockReason(level: GameLevelGenerator.Level, state: GameState, dir: GameDir): GameHint? {
        val x = state.index % GameLevelGenerator.COLS
        val y = state.index / GameLevelGenerator.COLS
        if (leavesAgainstBarrier(level.cellAt(x, y), dir)) return GameHint.BARRIER_WRONG_WAY
        val nx = x + dir.dx
        val ny = y + dir.dy
        if (nx !in 0 until GameLevelGenerator.COLS || ny !in 0 until GameLevelGenerator.ROWS) return null
        val cell = level.cellAt(nx, ny)
        return when {
            cell == GameCell.GATE && !state.hasKey -> GameHint.GATE_LOCKED
            cell == GameCell.BRIDGE_PIT && !state.bridgeOpen -> GameHint.BRIDGE_UP
            cell.barrierDir() != null && cell.barrierDir() != dir -> GameHint.BARRIER_WRONG_WAY
            else -> null
        }
    }

    private fun leavesAgainstBarrier(cell: GameCell, dir: GameDir): Boolean =
        cell.barrierDir()?.opposite() == dir

    private fun canEnter(cell: GameCell, state: GameState, dir: GameDir): Boolean = when (cell) {
        GameCell.STONE, GameCell.FENCE, GameCell.GRASS, GameCell.PIT -> false
        GameCell.GATE -> state.hasKey
        GameCell.BRIDGE_PIT -> state.bridgeOpen
        else -> cell.barrierDir() == null || cell.barrierDir() == dir
    }

    private fun resolveArrow(
        level: GameLevelGenerator.Level,
        state: GameState,
        x: Int,
        y: Int,
        incoming: GameDir,
        depth: Int,
    ): Pair<Int, Int>? {
        val push = level.cellAt(x, y).arrowDir() ?: return x to y
        if (depth > MAX_CHAIN) return null
        if (push == incoming) return x to y
        val nx = x + push.dx
        val ny = y + push.dy
        if (nx !in 0 until GameLevelGenerator.COLS || ny !in 0 until GameLevelGenerator.ROWS) return null
        if (!canEnter(level.cellAt(nx, ny), state, push)) return null
        // Шлагбаум, норка, ключ, рычаг и мишень - не плиты: на них герой останавливается.
        return if (level.cellAt(nx, ny).arrowDir() != null) {
            resolveArrow(level, state, nx, ny, push, depth + 1) ?: (x to y)
        } else {
            nx to ny
        }
    }

    /** Клетка, на которой герой остановился: сбор морковки, ключ, рычаг и перенос через норку. */
    private fun settle(level: GameLevelGenerator.Level, state: GameState, landed: Pair<Int, Int>): GameStep {
        var index = landed.second * GameLevelGenerator.COLS + landed.first
        var teleported = false
        if (level.cells[index] == GameCell.HOLE) {
            val pair = level.holePair(index)
            if (pair != null && pair != index) {
                index = pair
                teleported = true
            }
        }
        val cell = level.cells[index]
        return GameStep(
            state.copy(
                index = index,
                carrots = state.carrots or level.carrotBit(index),
                hasKey = state.hasKey || cell == GameCell.KEY,
                bridgeOpen = state.bridgeOpen || cell == GameCell.LEVER,
            ),
            teleported,
        )
    }

    /** Проходим ли уровень: есть путь, собирающий все морковки и доходящий до выхода. */
    fun isSolvable(level: GameLevelGenerator.Level): Boolean = shortestSolution(level) != null

    /** Кратчайший путь решения (список направлений) или null, если решения нет. */
    fun shortestSolution(level: GameLevelGenerator.Level): List<GameDir>? {
        val goal = level.goalIndex
        if (goal < 0) return null
        val full = level.fullMask
        val start = level.startState
        if (start.index == goal && start.carrots == full) return emptyList()
        val seen = mutableSetOf(start)
        val parent = mutableMapOf<GameState, Pair<GameState, GameDir>>()
        val queue = ArrayDeque<GameState>()
        queue.add(start)
        while (queue.isNotEmpty()) {
            val state = queue.removeFirst()
            for (dir in GameDir.entries) {
                val next = step(level, state, dir) ?: continue
                if (!seen.add(next)) continue
                parent[next] = state to dir
                if (next.index == goal && next.carrots == full) return reconstruct(parent, next)
                queue.add(next)
            }
        }
        return null
    }

    /**
     * Есть ли достижимое состояние, из которого победа уже недостижима: тупик без выхода.
     * Состояние - позиция героя, набор собранных морковок, ключ и мост; после победы ходов нет.
     */
    fun hasTrap(level: GameLevelGenerator.Level): Boolean {
        val goal = level.goalIndex
        if (goal < 0) return true
        val full = level.fullMask
        val start = level.startState
        val reverse = mutableMapOf<GameState, MutableList<GameState>>()
        val wins = mutableSetOf<GameState>()
        val seen = mutableSetOf(start)
        val queue = ArrayDeque<GameState>()
        queue.add(start)
        while (queue.isNotEmpty()) {
            val state = queue.removeFirst()
            if (state.index == goal && state.carrots == full) {
                wins += state
                continue
            }
            for (dir in GameDir.entries) {
                val next = step(level, state, dir) ?: continue
                reverse.getOrPut(next) { mutableListOf() } += state
                if (seen.add(next)) queue.add(next)
            }
        }
        if (wins.isEmpty()) return true
        val good = mutableSetOf<GameState>()
        val back = ArrayDeque<GameState>()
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
        parent: Map<GameState, Pair<GameState, GameDir>>,
        goal: GameState,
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
}

/** Игровой раунд: позиция, собранные морковки, ключ, мост, подсказка, таймер, лучший результат. */
data class GameRound(
    val level: GameLevelGenerator.Level,
    val x: Int,
    val y: Int,
    val carrotsGot: Int = 0,
    val collected: Set<Int> = emptySet(),
    val hasKey: Boolean = false,
    val bridgeOpen: Boolean = false,
    val hint: GameHint? = null,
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

    /**
     * Шаг в направлении dir. Стены, ямы и граница блокируют; плиты ведут по цепочке; ворота, мост,
     * шлагбаум и норки работают по своему состоянию. Запрещённый шаг оставляет героя на месте
     * и кладёт в раунд подсказку, если помешал новый элемент.
     */
    fun move(round: GameRound, dir: GameDir): GameRound {
        if (!round.playing || round.won) return round
        val cols = GameLevelGenerator.COLS
        val before = GameState(round.y * cols + round.x, round.level.maskOf(round.collected), round.hasKey, round.bridgeOpen)
        val step = GameSolver.resolve(round.level, before, dir)
            ?: return round.copy(hint = GameSolver.blockReason(round.level, before, dir))
        val after = step.state
        val isFreshCarrot = round.level.cells[after.index] == GameCell.CARROT && after.index !in round.collected
        val got = round.carrotsGot + if (isFreshCarrot) 1 else 0
        val won = round.level.cells[after.index] == GameCell.GOAL && got >= round.level.carrotTotal
        val hint = when {
            step.teleported -> GameHint.TELEPORTED
            after.hasKey && !before.hasKey -> GameHint.KEY_TAKEN
            after.bridgeOpen && !before.bridgeOpen -> GameHint.BRIDGE_OPEN
            else -> null
        }
        return round.copy(
            x = after.index % cols,
            y = after.index / cols,
            carrotsGot = got,
            collected = if (isFreshCarrot) round.collected + after.index else round.collected,
            hasKey = after.hasKey,
            bridgeOpen = after.bridgeOpen,
            hint = hint,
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
