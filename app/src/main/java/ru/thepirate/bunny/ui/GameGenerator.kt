package ru.thepirate.bunny.ui

import kotlin.random.Random

/**
 * Уровни «Морковного огорода»: собрать все морковки, потом на выход. Генератор детерминирован по seed
 * и никогда не выдаёт непроходимый уровень.
 *
 * Сначала заготовка: комнаты новых элементов (угол с норкой и шлагбаумом, комната с воротами, комната
 * с ямой под мостом), ключ, рычаг, вторая норка, мишень, морковки и старт. Затем на свободные клетки
 * по одному добавляются плиты со стрелками, ямы, камни, заборы и кусты; после каждого добавления
 * уровень проверяется поиском в ширину по состоянию (позиция, собранные морковки, ключ, мост).
 *
 * Роль каждого объекта проверяется на готовом уровне: без ворот, ямы с мостом, норок, шлагбаума, ключа
 * и рычага уровень пройти нельзя; без камня, забора, куста, ямы или плиты уровень непроходим либо
 * кратчайшее решение меняется (другая длина или другое число кратчайших решений); стены комнат и угла
 * держат комнату закрытой. Объект, который ничего не меняет, в уровень не попадает.
 */
object GameLevelGenerator {
    const val COLS: Int = 7
    const val ROWS: Int = 6
    const val CARROT_COUNT: Int = 4
    const val STONE_COUNT: Int = 4
    const val FENCE_COUNT: Int = 3
    const val GRASS_COUNT: Int = 3
    const val PIT_COUNT: Int = 2
    const val ARROW_COUNT: Int = 2
    const val KEY_COUNT: Int = 1
    const val GATE_COUNT: Int = 1
    const val BARRIER_COUNT: Int = 1
    const val LEVER_COUNT: Int = 1
    const val BRIDGE_PIT_COUNT: Int = 1
    const val HOLE_COUNT: Int = 2

    /** Сколько заготовок перебирается, прежде чем отдать запасной уровень. */
    private const val MAX_ATTEMPTS: Int = 120

    /** Сколько состояний прохождения помещается в номер: клетка, маска морковок, ключ и мост. */
    private const val STATE_SPACE: Int = COLS * ROWS * (1 shl CARROT_COUNT) * 4

    /** Предел счёта кратчайших решений: дальше число не растёт, чтобы не переполниться. */
    private const val WAYS_LIMIT: Long = 1L shl 62

    /** Заготовка уровня: комнаты и обязательные клетки без случайных препятствий. */
    private data class Skeleton(
        val level: Level,
        val arrows: Int,
        val stones: Int,
        val fences: Int,
        val grasses: Int,
        /** Стены комнат и угла: клетка и новый элемент, который без неё перестаёт быть обязательным. */
        val guards: Map<Int, GameCell>,
    )

    /** Почему добавление элемента отброшено. */
    private enum class Reject { UNSOLVABLE, TRAPPED, USELESS }

    /** Кратчайшее решение уровня: длина (-1, если решения нет) и число кратчайших решений. */
    internal data class Solutions(val length: Int, val count: Long)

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
            .withIndex().associate { it.value to it.index }

        /** Норки попарно: первая со второй, третья с четвёртой. */
        private val holePairs: Map<Int, Int> = cells
            .mapIndexedNotNull { index, cell -> if (cell == GameCell.HOLE) index else null }
            .let { holes -> holes.mapIndexedNotNull { position, index -> holes.getOrNull(position xor 1)?.let { index to it } } }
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
        fun withWall(cell: GameCell): Level = copy(
            cells = cells.map { if (it != cell) it else if (cell == GameCell.BRIDGE_PIT) GameCell.PIT else GameCell.STONE },
        )

        /** Уровень с пустой клеткой вместо объекта в клетке index. */
        fun withoutCell(index: Int): Level =
            copy(cells = cells.mapIndexed { position, cell -> if (position == index) GameCell.EMPTY else cell })
    }

    /** Отчёт генерации: сколько заготовок перебрано и сколько добавлений отброшено и почему. */
    data class Report(
        val level: Level,
        val attempts: Int, // сколько заготовок уровня перебрано
        val unsolvable: Int, // сколько раз добавление делало уровень непроходимым
        val trapped: Int, // сколько раз добавление создавало тупик
        val useless: Int, // сколько раз добавление не меняло кратчайшее решение или лишало роли стену комнаты
        val roleFailed: Int, // сколько раз уровень отброшен из-за объекта, который ничего не решал
        val fallback: Boolean,
    )

    /** Детерминированный уровень по seed: проходимый, без тупиков, каждый объект что-то решает. */
    fun generate(seed: Long): Level = generateReport(seed).level

    /** Тот же уровень вместе со статистикой перебора. */
    fun generateReport(seed: Long): Report {
        val rng = Random(seed)
        var attempts = 0
        var unsolvable = 0
        var trapped = 0
        var useless = 0
        var roleFailed = 0
        repeat(MAX_ATTEMPTS) {
            val draft = skeleton(rng) ?: return@repeat
            attempts++
            if (solutions(draft.level).length < 0) { unsolvable++; return@repeat }
            if (hasDeadEnd(draft.level)) { trapped++; return@repeat }
            val level = decorate(draft, rng) { reject ->
                if (reject == Reject.UNSOLVABLE) unsolvable++ else if (reject == Reject.TRAPPED) trapped++ else useless++
            } ?: return@repeat
            if (!everyObjectDecides(level, draft.guards)) {
                roleFailed++
                return@repeat
            }
            return Report(level, attempts, unsolvable, trapped, useless, roleFailed, fallback = false)
        }
        return Report(fallbackLevel(), attempts, unsolvable, trapped, useless, roleFailed, fallback = true)
    }

    /** Клетка шлагбаума или плиты со стрелкой, смотрящая в направлении dir. */
    private fun oriented(dir: GameDir, arrow: Boolean): GameCell = when (dir) {
        GameDir.UP -> if (arrow) GameCell.ARROW_UP else GameCell.BARRIER_UP
        GameDir.DOWN -> if (arrow) GameCell.ARROW_DOWN else GameCell.BARRIER_DOWN
        GameDir.LEFT -> if (arrow) GameCell.ARROW_LEFT else GameCell.BARRIER_LEFT
        GameDir.RIGHT -> if (arrow) GameCell.ARROW_RIGHT else GameCell.BARRIER_RIGHT
    }

    /** Все ли объекты что-то решают: новые элементы обязательны, камень, забор, куст, яма и плита меняют
     * кратчайшее решение, а стены комнат и угла держат охраняемый элемент обязательным. */
    private fun everyObjectDecides(level: Level, guards: Map<Int, GameCell>): Boolean {
        val base = solutions(level)
        if (base.length < 0 || !everyNewElementIsRequired(level)) return false
        return level.cells.indices.all { index ->
            val guard = guards[index]
            when {
                !level.cells[index].changesRoute() -> true
                guard != null -> keepsRequired(level, index, guard) || decides(level, index, base)
                else -> decides(level, index, base)
            }
        }
    }

    /** Обязательны ли новые элементы: без ворот, ямы с мостом, норок, шлагбаума, ключа и рычага уровень не пройти. */
    private fun everyNewElementIsRequired(level: Level): Boolean {
        val required = listOf(GameCell.GATE, GameCell.BRIDGE_PIT, GameCell.HOLE) +
            level.cells.filter { it.barrierDir() != null }.distinct()
        if (!required.all { solutions(level.withWall(it)).length < 0 }) return false
        val withoutItems = level.copy(cells = level.cells.map { if (it == GameCell.KEY || it == GameCell.LEVER) GameCell.EMPTY else it })
        return solutions(withoutItems).length < 0
    }

    /** Препятствие или плита со стрелкой: такой объект проверяется по кратчайшему решению. */
    private fun GameCell.changesRoute(): Boolean = when (this) {
        GameCell.STONE, GameCell.FENCE, GameCell.GRASS, GameCell.PIT,
        GameCell.ARROW_UP, GameCell.ARROW_DOWN, GameCell.ARROW_LEFT, GameCell.ARROW_RIGHT,
        -> true
        else -> false
    }

    /** Клетка внутри комнаты: вход, норка, шлагбаум, морковка или мишень. */
    private fun GameCell.insideRoom(): Boolean = when (this) {
        GameCell.GATE, GameCell.BRIDGE_PIT, GameCell.HOLE, GameCell.CARROT, GameCell.GOAL -> true
        else -> barrierDir() != null
    }

    /** Меняет ли объект в клетке index кратчайшее решение: без него уровень непроходим, решение другой длины или новое. */
    private fun decides(level: Level, index: Int, base: Solutions): Boolean {
        val without = solutions(level.withoutCell(index))
        return without.length < 0 || without.length != base.length || without.count != base.count
    }

    /** Держит ли стена комнату закрытой: без неё охраняемый элемент перестаёт быть обязательным. */
    private fun keepsRequired(level: Level, index: Int, guard: GameCell): Boolean =
        solutions(level.withoutCell(index).withWall(guard)).length >= 0

    private fun pack(state: GameState): Int =
        (((state.index shl CARROT_COUNT) + state.carrots) shl 2) +
            (if (state.hasKey) 2 else 0) + (if (state.bridgeOpen) 1 else 0)

    private fun unpack(id: Int): GameState = GameState(
        index = id shr (CARROT_COUNT + 2),
        carrots = (id shr 2) and ((1 shl CARROT_COUNT) - 1),
        hasKey = (id and 2) != 0,
        bridgeOpen = (id and 1) != 0,
    )

    private fun addWays(first: Long, second: Long): Long =
        if (first > WAYS_LIMIT - second) WAYS_LIMIT else first + second

    /** Кратчайшее решение: длина и число кратчайших решений; длина -1, если уровень непроходим. */
    internal fun solutions(level: Level): Solutions {
        val goal = level.goalIndex
        if (goal < 0) return Solutions(-1, 0)
        val full = level.fullMask
        val startState = level.startState
        if (startState.index == goal && startState.carrots == full) return Solutions(0, 1)
        val ways = LongArray(STATE_SPACE)
        val seen = BooleanArray(STATE_SPACE)
        val layerOf = IntArray(STATE_SPACE)
        val queue = IntArray(STATE_SPACE)
        var head = 0
        var tail = 0
        val start = pack(startState)
        seen[start] = true
        ways[start] = 1
        queue[tail++] = start
        var depth = 0
        var found = -1
        var wins = 0L
        while (head < tail && found < 0) {
            val layerEnd = tail
            depth++
            while (head < layerEnd) {
                val id = queue[head++]
                val state = unpack(id)
                for (dir in GameDir.entries) {
                    val next = GameSolver.step(level, state, dir) ?: continue
                    if (next.index == goal && next.carrots == full) {
                        found = depth
                        wins = addWays(wins, ways[id])
                        continue
                    }
                    val nextId = pack(next)
                    if (!seen[nextId]) {
                        seen[nextId] = true
                        layerOf[nextId] = depth
                        ways[nextId] = ways[id]
                        queue[tail++] = nextId
                    } else if (layerOf[nextId] == depth) {
                        // в состояние ведут кратчайшие пути только из предыдущего слоя
                        ways[nextId] = addWays(ways[nextId], ways[id])
                    }
                }
            }
        }
        return if (found < 0) Solutions(-1, 0) else Solutions(found, wins)
    }

    /** Есть ли достижимое состояние, из которого победа уже недостижима: то же, что GameSolver.hasTrap. */
    internal fun hasDeadEnd(level: Level): Boolean {
        val goal = level.goalIndex
        if (goal < 0) return true
        val full = level.fullMask
        val seen = BooleanArray(STATE_SPACE)
        val good = BooleanArray(STATE_SPACE)
        val queue = IntArray(STATE_SPACE)
        val back = IntArray(STATE_SPACE)
        val from = IntArray(STATE_SPACE * 4)
        val to = IntArray(STATE_SPACE * 4)
        var head = 0
        var tail = 0
        var edges = 0
        var backTail = 0
        val start = pack(level.startState)
        seen[start] = true
        queue[tail++] = start
        while (head < tail) {
            val id = queue[head++]
            val state = unpack(id)
            if (state.index == goal && state.carrots == full) {
                if (!good[id]) {
                    good[id] = true
                    back[backTail++] = id
                }
                continue
            }
            for (dir in GameDir.entries) {
                val next = GameSolver.step(level, state, dir) ?: continue
                val nextId = pack(next)
                from[edges] = id
                to[edges++] = nextId
                if (!seen[nextId]) {
                    seen[nextId] = true
                    queue[tail++] = nextId
                }
            }
        }
        if (backTail == 0) return true
        val first = IntArray(STATE_SPACE + 1)
        for (edge in 0 until edges) first[to[edge] + 1]++
        for (id in 1..STATE_SPACE) first[id] += first[id - 1]
        val incoming = IntArray(edges)
        val cursor = first.copyOf()
        for (edge in 0 until edges) incoming[cursor[to[edge]]++] = from[edge]
        var backHead = 0
        while (backHead < backTail) {
            val id = back[backHead++]
            for (edge in first[id] until first[id + 1]) {
                val previous = incoming[edge]
                if (!good[previous]) {
                    good[previous] = true
                    back[backTail++] = previous
                }
            }
        }
        for (position in 0 until tail) if (!good[queue[position]]) return true
        return false
    }

    /** Заготовка: комнаты новых элементов и обязательные клетки на открытом поле, без случайных препятствий. */
    private fun skeleton(rng: Random): Skeleton? {
        val cells = MutableList(COLS * ROWS) { GameCell.EMPTY }
        val free = MutableList(COLS * ROWS) { it }.toMutableSet()
        val guards = mutableMapOf<Int, GameCell>()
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
        fun place(cell: GameCell): Boolean {
            val i = free.randomOrNull(rng) ?: return false
            return put(i % COLS, i / COLS, cell)
        }
        fun takeSolid(): GameCell? {
            val left = listOfNotNull(
                GameCell.STONE.takeIf { stones > 0 },
                GameCell.FENCE.takeIf { fences > 0 },
                GameCell.GRASS.takeIf { grasses > 0 },
            )
            val cell = left.randomOrNull(rng) ?: return null
            if (cell == GameCell.STONE) stones-- else if (cell == GameCell.FENCE) fences-- else grasses--
            return cell
        }

        // Угол с норкой: вход только через шлагбаум, за ним морковка, выход - плита со стрелкой, а норка
        // ведёт в карман с мишенью или морковкой, куда можно попасть только через вторую норку.
        val goalRoom = rng.nextInt(3)
        val cornerX = if (rng.nextBoolean()) 0 else COLS - 1
        val cornerY = if (rng.nextBoolean()) 0 else ROWS - 1
        val inX = if (cornerX == 0) 1 else -1
        val inY = if (cornerY == 0) 1 else -1
        val dir = if (cornerY == 0) GameDir.UP else GameDir.DOWN
        val exitDir = if (inX == 1) GameDir.LEFT else GameDir.RIGHT
        val barrier = oriented(dir, arrow = false)
        val wallCells = listOf(
            cornerX + 2 * inX to cornerY,
            cornerX to cornerY + inY,
            cornerX + 3 * inX to cornerY + inY,
            cornerX + 3 * inX to cornerY + 2 * inY,
        )
        val wallGuards = listOf(barrier, GameCell.HOLE, barrier, barrier)
        val walls = wallCells.map { takeSolid() ?: return null }
        put(cornerX, cornerY, if (goalRoom == 2) GameCell.GOAL else GameCell.CARROT)
        put(cornerX + inX, cornerY, GameCell.HOLE)
        put(cornerX + inX, cornerY + inY, barrier)
        put(cornerX + 2 * inX, cornerY + inY, GameCell.CARROT)
        put(cornerX + 2 * inX, cornerY + 2 * inY, oriented(exitDir, arrow = true))
        guards[index(cornerX + 2 * inX, cornerY + 2 * inY)] = barrier
        wallCells.forEachIndexed { position, wall ->
            put(wall.first, wall.second, walls[position])
            guards[index(wall.first, wall.second)] = wallGuards[position]
        }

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
                walls.forEachIndexed { position, wall ->
                    put(wall.first, wall.second, solids[position])
                    guards[index(wall.first, wall.second)] = access
                }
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
        return Skeleton(level, ARROW_COUNT - 1, stones, fences, grasses, guards)
    }

    /** Добавляет на свободные клетки плиты со стрелками, ямы, камни, заборы и кусты по одному. Клетка берётся
     * только та, после которой уровень остаётся проходимым, без тупиков и с другим кратчайшим решением;
     * причины отказа считаются в onReject. null - на уровень не поместился обязательный элемент. */
    private fun decorate(skeleton: Skeleton, rng: Random, onReject: (Reject) -> Unit): Level? {
        val start = skeleton.level.startY * COLS + skeleton.level.startX
        val cells = skeleton.level.cells.toMutableList()
        val free = (0 until COLS * ROWS).filter { it != start && cells[it] == GameCell.EMPTY }.toMutableSet()

        val placed = mutableListOf<Int>()
        // Клетки снаружи у каждой стены комнаты: последнюю из них закрывать нельзя, иначе стена останется без роли.
        val outside = skeleton.guards.keys.associateWith { wall ->
            GameDir.entries.mapNotNull { dir ->
                val x = wall % COLS + dir.dx
                val y = wall / COLS + dir.dy
                if (x in 0 until COLS && y in 0 until ROWS) y * COLS + x else null
            }.filter { neighbor -> neighbor !in skeleton.guards && !cells[neighbor].insideRoom() }
        }
        fun closesRoom(index: Int): Boolean = outside.any { (_, neighbors) ->
            index in neighbors && neighbors.count { !cells[it].changesRoute() } == 1
        }
        fun place(cell: GameCell): Boolean {
            val base = solutions(Level(cells.toList(), skeleton.level.startX, skeleton.level.startY))
            if (base.length < 0) return false
            for (index in free.shuffled(rng)) {
                if (closesRoom(index)) {
                    onReject(Reject.USELESS)
                    continue
                }
                cells[index] = cell
                val level = Level(cells.toList(), skeleton.level.startX, skeleton.level.startY)
                val candidate = solutions(level)
                when {
                    candidate.length < 0 -> onReject(Reject.UNSOLVABLE)
                    candidate == base -> onReject(Reject.USELESS)
                    hasDeadEnd(level) -> onReject(Reject.TRAPPED)
                    // новый объект не должен лишать роли те, что уже стоят
                    !placed.all { earlier -> decides(level, earlier, candidate) } -> onReject(Reject.USELESS)
                    else -> {
                        free.remove(index)
                        placed += index
                        return true
                    }
                }
                cells[index] = GameCell.EMPTY
            }
            return false
        }

        repeat(skeleton.arrows) {
            if (!GameDir.entries.shuffled(rng).any { dir -> place(oriented(dir, arrow = true)) }) return null
        }
        repeat(PIT_COUNT) { if (!place(GameCell.PIT)) return null }
        repeat(skeleton.stones) { if (!place(GameCell.STONE)) return null }
        repeat(skeleton.fences) { if (!place(GameCell.FENCE)) return null }
        repeat(skeleton.grasses) { if (!place(GameCell.GRASS)) return null }
        return Level(cells.toList(), skeleton.level.startX, skeleton.level.startY)
    }

    /** Запасной уровень, если перебор заготовок не дал решения: готовая раскладка из строк вручную заданной
     * карты, старт с клетки (0, 3), без участия генератора и без зависимости от удачи перебора. Счётчики как
     * у обычного уровня, тупиков нет, каждый объект что-то решает. */
    internal fun fallbackLevel(): Level {
        val rows = listOf(
            listOf(GameCell.CARROT, GameCell.HOLE, GameCell.STONE, GameCell.EMPTY, GameCell.EMPTY, GameCell.FENCE, GameCell.GOAL),
            listOf(GameCell.STONE, GameCell.BARRIER_UP, GameCell.CARROT, GameCell.GRASS, GameCell.EMPTY, GameCell.STONE, GameCell.GATE),
            listOf(GameCell.EMPTY, GameCell.EMPTY, GameCell.ARROW_LEFT, GameCell.FENCE, GameCell.EMPTY, GameCell.HOLE, GameCell.EMPTY),
            listOf(GameCell.EMPTY, GameCell.STONE, GameCell.KEY, GameCell.ARROW_LEFT, GameCell.EMPTY, GameCell.LEVER, GameCell.GRASS),
            listOf(GameCell.EMPTY, GameCell.EMPTY, GameCell.PIT, GameCell.EMPTY, GameCell.EMPTY, GameCell.BRIDGE_PIT, GameCell.CARROT),
            listOf(GameCell.PIT, GameCell.CARROT, GameCell.EMPTY, GameCell.FENCE, GameCell.EMPTY, GameCell.EMPTY, GameCell.GRASS),
        )
        require(rows.size == ROWS && rows.all { it.size == COLS })
        return Level(rows.flatten(), startX = 0, startY = 3)
    }
}
