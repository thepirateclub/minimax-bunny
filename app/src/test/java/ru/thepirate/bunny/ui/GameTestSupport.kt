package ru.thepirate.bunny.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import ru.thepirate.bunny.R
import ru.thepirate.bunny.data.ConversationState
import ru.thepirate.bunny.data.needsAnswerRefresh
import ru.thepirate.bunny.ui.theme.BunnyTheme

/** Seed первого уровня в поведенческих тестах: уровень детерминирован, путь решения известен решателю. */
internal const val GAME_SEED = 4242L

/**
 * Хост пасхалки с владельцем хода, как в ConversationScreen: открытие и закрытие игры, плашку прихода
 * и паузу держит TurnOwner, тесты игры проверяют рендер хоста по его решениям.
 */
@Composable
internal fun TurnOwnedGameHost(chatKey: String, state: ConversationState, enabled: Boolean = true) {
    var turnState by remember(chatKey) { mutableStateOf(TurnState()) }
    val turnInput = TurnInput(
        snapshots = state.messages.map {
            AnswerSnapshot(it.id, it.role, it.streaming, it.outcome, displayMessageText(it.content).isNotBlank())
        },
        sending = state.sending,
        // Чата с сессией в тестах нет: история готова сразу, как в ConversationScreen при sessionId == null.
        historySeedReady = true,
        latestId = state.messages.lastOrNull()?.id.orEmpty(),
        preparing = state.refreshingAnswer || state.needsAnswerRefresh(),
        nowMs = LocalBunnyTimeSource.current.nowMs(),
    )
    LaunchedEffect(chatKey, TurnOwner.effectKey(turnInput)) {
        turnState = TurnOwner.reduce(turnState, turnInput)
    }
    ChatGameEasterEgg(
        chatKey = chatKey,
        state = state,
        enabled = enabled,
        turnUi = TurnOwner.ui(turnState, turnInput),
        onGameOpenChange = { open, inWait ->
            turnState = if (open) TurnOwner.openGame(turnState, inWait) else TurnOwner.closeGame(turnState)
        },
    )
}

/** Сколько кадров тест добавляет после каждого действия: пересчёт и окно правил рисуются по кадру. */
private const val SETTLE_FRAMES = 2

/**
 * Запускает настоящую игру CarrotCatchGame с заданным seed и останавливает часы:
 * игровое время дальше двигает только тест. Хранилище рекорда по умолчанию очищается,
 * чтобы тесты не влияли друг на друга.
 */
internal fun ComposeHost.startGame(seed: Long = GAME_SEED, onClose: () -> Unit = {}, resetStats: Boolean = true) {
    if (resetStats) resetReplyStats()
    compose.mainClock.autoAdvance = false
    compose.setContent {
        BunnyTheme {
            CarrotCatchGame(onClose = onClose, modifier = Modifier, seed = seed)
        }
    }
    compose.waitForIdle()
    settle()
}

/**
 * Двигает виртуальные часы на целое число кадров и ждёт пересчёта.
 * Без продвижения часов пересчёт и окно правил не рисуются: кадр приходит из Choreographer с задержкой.
 */
internal fun ComposeHost.settle() {
    repeat(SETTLE_FRAMES) {
        compose.mainClock.advanceTimeByFrame()
        compose.waitForIdle()
    }
}

/** Двигает игровое время на ms миллисекунд. */
internal fun ComposeHost.advance(ms: Long) {
    compose.mainClock.advanceTimeBy(ms)
    compose.waitForIdle()
}

/** Строка ресурса на языке теста. */
internal fun ComposeHost.text(resId: Int, vararg args: Any): String = compose.activity.getString(resId, *args)

/** Секунды таймера в шапке игры: ищется текст chat_game_time для n = 0..600, -1 если таймера нет. */
internal fun ComposeHost.timerSeconds(): Int {
    for (seconds in 0..600) {
        val found = compose.onAllNodesWithText(text(R.string.chat_game_time, seconds)).fetchSemanticsNodes()
        if (found.isNotEmpty()) return seconds
    }
    return -1
}

internal fun ComposeHost.padLabel(dir: GameDir): String = text(
    when (dir) {
        GameDir.UP -> R.string.chat_game_up
        GameDir.DOWN -> R.string.chat_game_down
        GameDir.LEFT -> R.string.chat_game_left
        GameDir.RIGHT -> R.string.chat_game_right
    },
)

/** Нажимает кнопку стрелки под полем. */
internal fun ComposeHost.tapPad(dir: GameDir) {
    compose.onNodeWithContentDescription(padLabel(dir)).performClick()
    settle()
}

internal fun ComposeHost.play(dirs: List<GameDir>) {
    dirs.forEach { tapPad(it) }
}

/** Открывает окно правил кнопкой панели цели. */
internal fun ComposeHost.openRules() {
    compose.onNodeWithText(text(R.string.chat_game_rules_show)).performClick()
    settle()
}

/** Закрывает окно правил кнопкой «Got it». */
internal fun ComposeHost.closeRules() {
    compose.onNodeWithText(text(R.string.chat_game_rules_got_it)).performClick()
    settle()
}

/** Закрывает игру крестиком в шапке. */
internal fun ComposeHost.closeGame() {
    compose.onNodeWithContentDescription(text(R.string.chat_game_close)).performClick()
    settle()
}

/** Кратчайшее решение уровня по seed. */
internal fun gameSolution(seed: Long = GAME_SEED): List<GameDir> =
    GameSolver.shortestSolution(GameLevelGenerator.generate(seed)).orEmpty()

/** Сколько шагов решения нужно сделать, чтобы собрать не меньше count морковок. */
internal fun movesUntilCarrots(count: Int, seed: Long = GAME_SEED): Int {
    val level = GameLevelGenerator.generate(seed)
    var round = GameRound(level = level, x = level.startX, y = level.startY)
    gameSolution(seed).forEachIndexed { index, dir ->
        round = GameRules.move(round, dir)
        if (round.carrotsGot >= count) return index + 1
    }
    return -1
}

/** Уровень из перечисленных клеток: остальное поле пустое. */
internal fun levelOf(startX: Int, startY: Int, vararg placed: Triple<Int, Int, GameCell>): GameLevelGenerator.Level {
    val cells = MutableList(GameLevelGenerator.COLS * GameLevelGenerator.ROWS) { GameCell.EMPTY }
    placed.forEach { (x, y, cell) -> cells[y * GameLevelGenerator.COLS + x] = cell }
    return GameLevelGenerator.Level(cells, startX, startY)
}

/** Состояние на клетке (x, y): маска собранных морковок, ключ и мост заданы явно. */
internal fun stateAt(
    level: GameLevelGenerator.Level,
    x: Int,
    y: Int,
    carrots: Int = 0,
    hasKey: Boolean = false,
    bridgeOpen: Boolean = false,
): GameState = GameState(y * GameLevelGenerator.COLS + x, carrots, hasKey, bridgeOpen)

/** Шаг из клетки (x, y) без ключа и моста: клетка, на которой окажется герой, или null. */
internal fun stepFrom(level: GameLevelGenerator.Level, x: Int, y: Int, dir: GameDir): Pair<Int, Int>? =
    oracleStep(level, stateAt(level, x, y), dir)?.let { it.index % GameLevelGenerator.COLS to it.index / GameLevelGenerator.COLS }

/** Раунд на клетке (x, y) без ключа, моста и собранных морковок. */
internal fun roundAt(level: GameLevelGenerator.Level, x: Int, y: Int): GameRound =
    GameRound(level = level, x = x, y = y)

/**
 * Уровень с выключенным элементом: клетки cell заменены стеной (яма с мостом - обычной ямой).
 * Стена и яма - уже проверенные препятствия, поэтому элемент в таком уровне ничего не решает.
 */
internal fun disabled(level: GameLevelGenerator.Level, cell: GameCell): GameLevelGenerator.Level {
    val wall = if (cell == GameCell.BRIDGE_PIT) GameCell.PIT else GameCell.STONE
    return level.copy(cells = level.cells.map { if (it == cell) wall else it })
}

/**
 * Кратчайший путь до победы независимым поиском в ширину или null. Правила шага - собственная копия
 * (oracleStep), поиск и проверку победы ведёт сам: ошибка в GameSolver.step или в поиске генератора
 * не останется незамеченной.
 */
internal fun solveLevel(level: GameLevelGenerator.Level): List<GameDir>? {
    val cols = GameLevelGenerator.COLS
    val goal = level.goalIndex
    if (goal < 0) return null
    val full = level.fullMask
    val startIndex = level.startY * cols + level.startX
    val start = GameState(startIndex, level.carrotBit(startIndex))
    if (startIndex == goal && start.carrots == full) return emptyList()
    val parent = mutableMapOf<GameState, Pair<GameState, GameDir>>()
    val seen = mutableSetOf(start)
    val queue = ArrayDeque<GameState>()
    queue.add(start)
    while (queue.isNotEmpty()) {
        val state = queue.removeFirst()
        for (dir in GameDir.entries) {
            val next = oracleStep(level, state, dir) ?: continue
            if (!seen.add(next)) continue
            parent[next] = state to dir
            if (next.index == goal && next.carrots == full) {
                val path = mutableListOf<GameDir>()
                var cursor = next
                while (parent.containsKey(cursor)) {
                    val (previous, step) = parent.getValue(cursor)
                    path += step
                    cursor = previous
                }
                return path.reversed()
            }
            queue.add(next)
        }
    }
    return null
}

/**
 * Достижимые состояния, из которых победа уже недостижима: тупики без выхода. Переходы даёт
 * независимая копия правил (oracleStep). Пустое множество означает, что уровень пройти можно
 * из любого своего состояния.
 */
internal fun trapStates(level: GameLevelGenerator.Level): Set<GameState> {
    val cols = GameLevelGenerator.COLS
    val goal = level.goalIndex
    if (goal < 0) return setOf(GameState(level.startY * cols + level.startX, 0))
    val full = level.fullMask
    val startIndex = level.startY * cols + level.startX
    val start = GameState(startIndex, level.carrotBit(startIndex))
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
            val next = oracleStep(level, state, dir) ?: continue
            reverse.getOrPut(next) { mutableListOf() } += state
            if (seen.add(next)) queue.add(next)
        }
    }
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
    return seen.filter { it !in good }.toSet()
}

/** Предел цепочки плит в независимой копии правил: столько же, сколько в движке. */
private const val ORACLE_CHAIN_LIMIT: Int = GameLevelGenerator.COLS * GameLevelGenerator.ROWS

/** Направление шлагбаума клетки в независимой копии правил. */
private fun oracleBarrier(cell: GameCell): GameDir? = when (cell) {
    GameCell.BARRIER_UP -> GameDir.UP
    GameCell.BARRIER_DOWN -> GameDir.DOWN
    GameCell.BARRIER_LEFT -> GameDir.LEFT
    GameCell.BARRIER_RIGHT -> GameDir.RIGHT
    else -> null
}

/** Направление плиты со стрелкой в независимой копии правил. */
private fun oracleArrow(cell: GameCell): GameDir? = when (cell) {
    GameCell.ARROW_UP -> GameDir.UP
    GameCell.ARROW_DOWN -> GameDir.DOWN
    GameCell.ARROW_LEFT -> GameDir.LEFT
    GameCell.ARROW_RIGHT -> GameDir.RIGHT
    else -> null
}

/** Обратное направление в независимой копии правил. */
private fun oracleOpposite(dir: GameDir): GameDir = when (dir) {
    GameDir.UP -> GameDir.DOWN
    GameDir.DOWN -> GameDir.UP
    GameDir.LEFT -> GameDir.RIGHT
    GameDir.RIGHT -> GameDir.LEFT
}

/** Можно ли войти в клетку cell, шагая в направлении dir. */
private fun oracleCanEnter(cell: GameCell, state: GameState, dir: GameDir): Boolean = when (cell) {
    GameCell.STONE, GameCell.FENCE, GameCell.GRASS, GameCell.PIT -> false
    GameCell.GATE -> state.hasKey
    GameCell.BRIDGE_PIT -> state.bridgeOpen
    else -> oracleBarrier(cell)?.let { it == dir } ?: true
}

/** Плита со стрелкой на клетке (x, y): куда уносит героя, вошедшего в направлении incoming. */
private fun oracleSlide(
    level: GameLevelGenerator.Level,
    state: GameState,
    x: Int,
    y: Int,
    incoming: GameDir,
    depth: Int,
): Pair<Int, Int>? {
    val push = oracleArrow(level.cellAt(x, y)) ?: return x to y
    if (depth > ORACLE_CHAIN_LIMIT) return null
    if (push == incoming) return x to y
    val nx = x + push.dx
    val ny = y + push.dy
    if (nx !in 0 until GameLevelGenerator.COLS || ny !in 0 until GameLevelGenerator.ROWS) return null
    if (!oracleCanEnter(level.cellAt(nx, ny), state, push)) return null
    return if (oracleArrow(level.cellAt(nx, ny)) != null) {
        oracleSlide(level, state, nx, ny, push, depth + 1) ?: (x to y)
    } else {
        nx to ny
    }
}

/**
 * Независимая копия правил шага: тест не зовёт GameSolver.step, поэтому ошибка в движке или в поиске
 * генератора не останется незамеченной. Правила взяты из окна правил игры: стены, ямы и граница
 * блокируют; шлагбаум пускает только по своему направлению и не пускает обратно; ворота - с ключом,
 * яма - с мостом; плита уносит по стрелке цепочкой; норка переносит в парную; морковка, ключ и рычаг
 * срабатывают на клетке, где герой остановился.
 */
internal fun oracleStep(level: GameLevelGenerator.Level, state: GameState, dir: GameDir): GameState? {
    val cols = GameLevelGenerator.COLS
    val x = state.index % cols
    val y = state.index / cols
    val here = oracleBarrier(level.cellAt(x, y))
    if (here != null && oracleOpposite(here) == dir) return null
    val nx = x + dir.dx
    val ny = y + dir.dy
    if (nx !in 0 until cols || ny !in 0 until GameLevelGenerator.ROWS) return null
    if (!oracleCanEnter(level.cellAt(nx, ny), state, dir)) return null
    val landed = oracleSlide(level, state, nx, ny, dir, depth = 0) ?: return null
    var index = landed.second * cols + landed.first
    val pair = level.holePair(index)
    if (level.cells[index] == GameCell.HOLE && pair != null && pair != index) index = pair
    val cell = level.cells[index]
    return state.copy(
        index = index,
        carrots = state.carrots or level.carrotBit(index),
        hasKey = state.hasKey || cell == GameCell.KEY,
        bridgeOpen = state.bridgeOpen || cell == GameCell.LEVER,
    )
}

/** Кратчайшее решение независимой копией правил: длина (-1, если решения нет) и число кратчайших решений. */
internal fun oracleSolutions(level: GameLevelGenerator.Level): Pair<Int, Long> {
    val cols = GameLevelGenerator.COLS
    val goal = level.goalIndex
    if (goal < 0) return -1 to 0L
    val full = level.fullMask
    val startIndex = level.startY * cols + level.startX
    val start = GameState(startIndex, level.carrotBit(startIndex))
    if (startIndex == goal && start.carrots == full) return 0 to 1L
    val seen = mutableSetOf(start)
    var ways = mapOf(start to 1L)
    var depth = 0
    while (ways.isNotEmpty()) {
        depth++
        val next = mutableMapOf<GameState, Long>()
        var wins = 0L
        ways.forEach { (state, count) ->
            GameDir.entries.forEach step@{ dir ->
                val moved = oracleStep(level, state, dir) ?: return@step
                if (moved.index == goal && moved.carrots == full) {
                    wins += count
                    return@step
                }
                val known = next[moved]
                if (known != null) next[moved] = known + count else if (seen.add(moved)) next[moved] = count
            }
        }
        if (wins > 0L) return depth to wins
        ways = next
    }
    return -1 to 0L
}

/** Старые объекты мини-игры: камни, заборы, кусты, ямы и плиты со стрелками. */
private val OLD_OBJECTS = setOf(
    GameCell.STONE,
    GameCell.FENCE,
    GameCell.GRASS,
    GameCell.PIT,
    GameCell.ARROW_UP,
    GameCell.ARROW_DOWN,
    GameCell.ARROW_LEFT,
    GameCell.ARROW_RIGHT,
)

/**
 * Старые объекты без роли: без объекта уровень проходим, кратчайшее решение то же самое и ни один
 * новый элемент не перестал быть обязательным. Проверка ведётся независимой копией правил.
 */
internal fun idleOldObjects(level: GameLevelGenerator.Level): List<Int> {
    val base = oracleSolutions(level)
    if (base.first < 0) return emptyList()
    val elements = listOf(GameCell.GATE, GameCell.BRIDGE_PIT, GameCell.HOLE) +
        level.cells.filter { it.barrierDir() != null }.distinct()
    return level.cells.indices.filter { level.cells[it] in OLD_OBJECTS }.filter { index ->
        val without = level.withoutCell(index)
        val other = oracleSolutions(without)
        if (other.first < 0 || other.first != base.first || other.second != base.second) return@filter false
        elements.none { oracleSolutions(without.withWall(it)).first >= 0 }
    }
}
