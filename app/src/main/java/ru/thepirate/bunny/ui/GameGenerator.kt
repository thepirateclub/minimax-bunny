package ru.thepirate.bunny.ui

import kotlin.random.Random

/**
 * Уровни «Морковного огорода»: собрать все морковки, потом на выход.
 * Генератор детерминирован по seed и никогда не выдаёт непроходимый уровень.
 *
 * Уровень собирается в два шага. Сначала заготовка: комнаты новых элементов, ключ, рычаг, вторая норка,
 * мишень, морковки и старт. Затем на свободные клетки по одному добавляются плиты со стрелками, ямы,
 * камни, заборы и кусты. После каждого добавления уровень проверяется решателем поиском в ширину
 * по состоянию (позиция, собранные морковки, ключ, мост): он обязан остаться проходимым и не получить
 * тупик - состояние, из которого победа уже недостижима. Если добавление ломает уровень, клетка
 * возвращается и берётся другая.
 *
 * Новые элементы ставятся комнатами, чтобы каждый из них что-то решал:
 * - угол с норкой: вход только через шлагбаум, за ним морковка, выход - плита со стрелкой; норка ведёт
 *   в карман с мишенью или морковкой, куда можно попасть только через вторую норку;
 * - комната с воротами: клетка на краю поля, закрытая со всех сторон, кроме ворот;
 * - комната с ямой: клетка на краю поля, закрытая со всех сторон, кроме ямы, которую закрывает мост.
 * Ключ и рычаг лежат на открытом поле. Роль каждого элемента проверяется отдельно:
 * с выключенным элементом уровень пройти нельзя.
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
    const val KEY_COUNT: Int = 1
    const val GATE_COUNT: Int = 1
    const val BARRIER_COUNT: Int = 1
    const val LEVER_COUNT: Int = 1
    const val BRIDGE_PIT_COUNT: Int = 1
    const val HOLE_COUNT: Int = 2

    /** Сколько заготовок перебирается, прежде чем отдать запасной уровень. */
    private const val MAX_ATTEMPTS: Int = 60

    /** Заготовка уровня: комнаты и обязательные элементы без случайных препятствий. */
    private data class Skeleton(val level: Level, val arrows: Int, val stones: Int, val fences: Int, val grasses: Int)

    /** Почему добавление элемента отброшено. */
    private enum class Reject { UNSOLVABLE, TRAPPED }

    /** Уровень вместе с начальной позицией героя. */
    data class Level(
        val cells: List<GameCell>,
        val startX: Int,
        val startY: Int,
    ) {
        val carrotTotal: Int = cells.count { it == GameCell.CARROT }
        val goalIndex: Int = cells.indexOf(GameCell.GOAL)
        val fullMask: Int = if (carrotTotal == 0) 0 else (1 shl carrotTotal) - 1
        val startState: GameState
            get() = GameState(startY * COLS + startX, carrotBit(startY * COLS + startX))

        private val carrotBits: Map<Int, Int> = cells
            .mapIndexedNotNull { index, cell -> if (cell == GameCell.CARROT) index else null }
            .withIndex()
            .associate { it.value to it.index }

        /** Норки попарно: первая со второй, третья с четвёртой. */
        private val holePairs: Map<Int, Int> = cells
            .mapIndexedNotNull { index, cell -> if (cell == GameCell.HOLE) index else null }
            .let { holes ->
                holes.mapIndexedNotNull { position, index -> holes.getOrNull(position xor 1)?.let { index to it } }
            }
            .toMap()

        fun cellAt(x: Int, y: Int): GameCell {
            if (x !in 0 until COLS || y !in 0 until ROWS) return GameCell.GRASS
            return cells[y * COLS + x]
        }

        /** Бит морковки на клетке index в маске собранных. */
        fun carrotBit(index: Int): Int = carrotBits[index]?.let { 1 shl it } ?: 0

        /** Клетка парной норки или null, если клетка не норка. */
        fun holePair(index: Int): Int? = holePairs[index]

        /** Маска собранных морковок по множеству их клеток. */
        fun maskOf(collected: Set<Int>): Int = collected.fold(0) { mask, index -> mask or carrotBit(index) }

        /** Уровень с выключенным элементом: клетки cell заменены стеной (яма с мостом - обычной ямой). */
        fun withWall(cell: GameCell): Level {
            val wall = if (cell == GameCell.BRIDGE_PIT) GameCell.PIT else GameCell.STONE
            return copy(cells = cells.map { if (it == cell) wall else it })
        }
    }

    /** Отчёт генерации: сколько заготовок перебрано и сколько добавлений отброшено и почему. */
    data class Report(
        val level: Level,
        /** Сколько заготовок уровня перебрано. */
        val attempts: Int,
        /** Сколько раз добавление элемента делало уровень непроходимым. */
        val unsolvable: Int,
        /** Сколько раз добавление элемента создавало тупик. */
        val trapped: Int,
        /** Сколько раз элемент переставал что-то решать. */
        val roleFailed: Int,
        val fallback: Boolean,
    )

    /** Детерминированный уровень по seed: проходимый, без тупиков, каждый элемент что-то решает. */
    fun generate(seed: Long): Level = generateReport(seed).level

    /** Тот же уровень вместе со статистикой перебора. */
    fun generateReport(seed: Long): Report {
        val rng = Random(seed)
        var attempts = 0
        var unsolvable = 0
        var trapped = 0
        var roleFailed = 0
        repeat(MAX_ATTEMPTS) {
            val draft = skeleton(rng) ?: return@repeat
            attempts++
            if (!GameSolver.isSolvable(draft.level)) {
                unsolvable++
                return@repeat
            }
            if (GameSolver.hasTrap(draft.level)) {
                trapped++
                return@repeat
            }
            val level = decorate(draft, rng) { reject ->
                when (reject) {
                    Reject.UNSOLVABLE -> unsolvable++
                    Reject.TRAPPED -> trapped++
                }
            } ?: return@repeat
            if (!everyElementDecides(level)) {
                roleFailed++
                return@repeat
            }
            return Report(level, attempts, unsolvable, trapped, roleFailed, fallback = false)
        }
        return Report(fallbackLevel(), attempts, unsolvable, trapped, roleFailed, fallback = true)
    }

    /** Клетка шлагбаума, пропускающего в направлении dir. */
    private fun barrierCell(dir: GameDir): GameCell = when (dir) {
        GameDir.UP -> GameCell.BARRIER_UP
        GameDir.DOWN -> GameCell.BARRIER_DOWN
        GameDir.LEFT -> GameCell.BARRIER_LEFT
        GameDir.RIGHT -> GameCell.BARRIER_RIGHT
    }

    /** Клетка плиты со стрелкой, смотрящей в направлении dir. */
    private fun arrowCell(dir: GameDir): GameCell = when (dir) {
        GameDir.UP -> GameCell.ARROW_UP
        GameDir.DOWN -> GameCell.ARROW_DOWN
        GameDir.LEFT -> GameCell.ARROW_LEFT
        GameDir.RIGHT -> GameCell.ARROW_RIGHT
    }

    /** Все ли элементы что-то решают: с выключенным элементом уровень пройти нельзя. */
    private fun everyElementDecides(level: Level): Boolean {
        val elements = listOf(GameCell.GATE, GameCell.BRIDGE_PIT, GameCell.HOLE) +
            level.cells.filter { it.barrierDir() != null }.distinct()
        return elements.all { !GameSolver.isSolvable(level.withWall(it)) }
    }

    /** Заготовка: комнаты новых элементов и обязательные клетки на открытом поле, без случайных препятствий. */
    private fun skeleton(rng: Random): Skeleton? {
        val cells = MutableList(COLS * ROWS) { GameCell.EMPTY }
        val free = MutableList(COLS * ROWS) { it }.toMutableSet()
        var stones = STONE_COUNT
        var fences = FENCE_COUNT
        var grasses = GRASS_COUNT
        var carrots = 0

        fun index(x: Int, y: Int): Int = y * COLS + x
        fun inside(x: Int, y: Int): Boolean = x in 0 until COLS && y in 0 until ROWS
        fun put(x: Int, y: Int, cell: GameCell): Boolean {
            val i = index(x, y)
            if (!free.remove(i)) return false
            cells[i] = cell
            if (cell == GameCell.CARROT) carrots++
            return true
        }
        fun takeSolid(): GameCell? {
            val left = buildList {
                if (stones > 0) add(GameCell.STONE)
                if (fences > 0) add(GameCell.FENCE)
                if (grasses > 0) add(GameCell.GRASS)
            }
            val cell = left.randomOrNull(rng) ?: return null
            when (cell) {
                GameCell.STONE -> stones--
                GameCell.FENCE -> fences--
                else -> grasses--
            }
            return cell
        }
        fun place(cell: GameCell): Boolean {
            val i = free.randomOrNull(rng) ?: return false
            free.remove(i)
            cells[i] = cell
            if (cell == GameCell.CARROT) carrots++
            return true
        }

        // Угол с норкой: вход только через шлагбаум, за ним морковка, выход - плита со стрелкой.
        // Норка ведёт в карман с мишенью или морковкой: туда можно попасть только через вторую норку.
        val goalRoom = rng.nextInt(3)
        val cornerX = if (rng.nextBoolean()) 0 else COLS - 1
        val cornerY = if (rng.nextBoolean()) 0 else ROWS - 1
        val inX = if (cornerX == 0) 1 else -1
        val inY = if (cornerY == 0) 1 else -1
        val dir = if (cornerY == 0) GameDir.UP else GameDir.DOWN
        val exitDir = if (inX == 1) GameDir.LEFT else GameDir.RIGHT
        val wallCells = listOf(
            cornerX + 2 * inX to cornerY,
            cornerX to cornerY + inY,
            cornerX + 3 * inX to cornerY + inY,
            cornerX + 3 * inX to cornerY + 2 * inY,
        )
        val walls = wallCells.map { takeSolid() ?: return null }
        put(cornerX, cornerY, if (goalRoom == 2) GameCell.GOAL else GameCell.CARROT)
        put(cornerX + inX, cornerY, GameCell.HOLE)
        put(cornerX + inX, cornerY + inY, barrierCell(dir))
        put(cornerX + 2 * inX, cornerY + inY, GameCell.CARROT)
        put(cornerX + 2 * inX, cornerY + 2 * inY, arrowCell(exitDir))
        wallCells.forEachIndexed { position, wall -> put(wall.first, wall.second, walls[position]) }

        // Комната на краю поля: клетка закрыта со всех сторон, кроме входа через access.
        fun seal(target: GameCell, access: GameCell): Boolean {
            repeat(60) {
                val x = rng.nextInt(COLS)
                val y = rng.nextInt(ROWS)
                if (x != 0 && x != COLS - 1 && y != 0 && y != ROWS - 1) return@repeat
                val neighbors = GameDir.entries.map { x + it.dx to y + it.dy }.filter { inside(it.first, it.second) }
                val entry = neighbors.random(rng)
                val walls = neighbors - entry
                val needed = listOf(x to y, entry) + walls
                if (needed.any { index(it.first, it.second) !in free }) return@repeat
                val solids = walls.map { takeSolid() ?: return false }
                put(x, y, target)
                put(entry.first, entry.second, access)
                walls.forEachIndexed { position, wall -> put(wall.first, wall.second, solids[position]) }
                return true
            }
            return false
        }

        if (!seal(if (goalRoom == 0) GameCell.GOAL else GameCell.CARROT, GameCell.GATE)) return null
        if (!seal(if (goalRoom == 1) GameCell.GOAL else GameCell.CARROT, GameCell.BRIDGE_PIT)) return null

        val start = free.randomOrNull(rng) ?: return null
        free.remove(start)
        if (!place(GameCell.KEY)) return null
        if (!place(GameCell.LEVER)) return null
        if (!place(GameCell.HOLE)) return null
        while (carrots < CARROT_COUNT) if (!place(GameCell.CARROT)) return null
        val level = Level(cells, startX = start % COLS, startY = start / COLS)
        return Skeleton(level, ARROW_COUNT - 1, stones, fences, grasses)
    }

    /**
     * Добавляет на свободные клетки плиты со стрелками, ямы, камни, заборы и кусты по одному.
     * Клетка берётся только та, после которой уровень остаётся проходимым и без тупиков; остальные
     * перебираются в случайном порядке, а причины отказа считаются в onReject.
     * null - на уровень не поместился какой-то обязательный элемент.
     */
    private fun decorate(skeleton: Skeleton, rng: Random, onReject: (Reject) -> Unit): Level? {
        val start = skeleton.level.startY * COLS + skeleton.level.startX
        val cells = skeleton.level.cells.toMutableList()
        val free = (0 until COLS * ROWS).filter { it != start && cells[it] == GameCell.EMPTY }.toMutableSet()

        fun place(cell: GameCell): Boolean {
            for (index in free.shuffled(rng)) {
                cells[index] = cell
                val level = Level(cells.toList(), skeleton.level.startX, skeleton.level.startY)
                when {
                    !GameSolver.isSolvable(level) -> onReject(Reject.UNSOLVABLE)
                    GameSolver.hasTrap(level) -> onReject(Reject.TRAPPED)
                    else -> {
                        free.remove(index)
                        return true
                    }
                }
                cells[index] = GameCell.EMPTY
            }
            return false
        }

        repeat(skeleton.arrows) {
            if (!GameDir.entries.shuffled(rng).any { dir -> place(arrowCell(dir)) }) return null
        }
        repeat(PIT_COUNT) { if (!place(GameCell.PIT)) return null }
        repeat(skeleton.stones) { if (!place(GameCell.STONE)) return null }
        repeat(skeleton.fences) { if (!place(GameCell.FENCE)) return null }
        repeat(skeleton.grasses) { if (!place(GameCell.GRASS)) return null }
        return Level(cells.toList(), skeleton.level.startX, skeleton.level.startY)
    }

    /**
     * Запасной уровень, если перебор заготовок по какой-то причине не дал решения.
     * Счётчики как у обычного уровня, тупиков нет, каждый элемент что-то решает:
     * за воротами морковка, за ямой с мостом - морковка, за шлагбаумом - морковка, из которой
     * выводит плита, а мишень в кармане достать можно только через норку.
     */
    internal fun fallbackLevel(): Level {
        val rows = listOf(
            listOf(GameCell.GOAL, GameCell.HOLE, GameCell.STONE, GameCell.EMPTY, GameCell.GRASS, GameCell.GATE, GameCell.CARROT),
            listOf(GameCell.FENCE, GameCell.BARRIER_UP, GameCell.CARROT, GameCell.FENCE, GameCell.EMPTY, GameCell.EMPTY, GameCell.STONE),
            listOf(GameCell.EMPTY, GameCell.EMPTY, GameCell.ARROW_LEFT, GameCell.STONE, GameCell.LEVER, GameCell.EMPTY, GameCell.EMPTY),
            listOf(GameCell.STONE, GameCell.EMPTY, GameCell.EMPTY, GameCell.EMPTY, GameCell.ARROW_RIGHT, GameCell.KEY, GameCell.STONE),
            listOf(GameCell.BRIDGE_PIT, GameCell.EMPTY, GameCell.FENCE, GameCell.EMPTY, GameCell.HOLE, GameCell.CARROT, GameCell.PIT),
            listOf(GameCell.CARROT, GameCell.FENCE, GameCell.PIT, GameCell.GRASS, GameCell.EMPTY, GameCell.GRASS, GameCell.GRASS),
        )
        require(rows.size == ROWS && rows.all { it.size == COLS })
        return Level(rows.flatten(), startX = 3, startY = 3)
    }
}
