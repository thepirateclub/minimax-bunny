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

/** Состояние уровня: клетка героя и маска собранных морковок. */
internal typealias LevelState = Pair<Int, Int>

private fun carrotIndices(level: GameLevelGenerator.Level): List<Int> =
    level.cells.mapIndexedNotNull { index, cell -> if (cell == GameCell.CARROT) index else null }

private fun maskOf(carrots: List<Int>, index: Int): Int {
    val position = carrots.indexOf(index)
    return if (position < 0) 0 else 1 shl position
}

/**
 * Независимый поиск в ширину по правилам игры: кратчайший путь до победы или null.
 * Переходы берёт у правил игры (GameSolver.step), а поиск и проверку победы ведёт сам,
 * поэтому ошибка в решателе генератора не останется незамеченной.
 */
internal fun solveLevel(level: GameLevelGenerator.Level): List<GameDir>? {
    val cols = GameLevelGenerator.COLS
    val carrots = carrotIndices(level)
    val goal = level.cells.indexOf(GameCell.GOAL)
    if (goal < 0) return null
    val full = if (carrots.isEmpty()) 0 else (1 shl carrots.size) - 1
    val start = level.startY * cols + level.startX
    val startState: LevelState = start to maskOf(carrots, start)
    if (start == goal && startState.second == full) return emptyList()
    val parent = mutableMapOf<LevelState, Pair<LevelState, GameDir>>()
    val seen = mutableSetOf(startState)
    val queue = ArrayDeque<LevelState>()
    queue.add(startState)
    while (queue.isNotEmpty()) {
        val state = queue.removeFirst()
        for (dir in GameDir.entries) {
            val landed = GameSolver.step(level, state.first % cols, state.first / cols, dir) ?: continue
            val nextIndex = landed.second * cols + landed.first
            val next: LevelState = nextIndex to (state.second or maskOf(carrots, nextIndex))
            if (!seen.add(next)) continue
            parent[next] = state to dir
            if (nextIndex == goal && next.second == full) {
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
 * Достижимые состояния, из которых победа уже недостижима: тупики без выхода.
 * Пустое множество означает, что уровень пройти можно из любого своего состояния.
 */
internal fun trapStates(level: GameLevelGenerator.Level): Set<LevelState> {
    val cols = GameLevelGenerator.COLS
    val carrots = carrotIndices(level)
    val goal = level.cells.indexOf(GameCell.GOAL)
    if (goal < 0) return setOf(level.startY * cols + level.startX to 0)
    val full = if (carrots.isEmpty()) 0 else (1 shl carrots.size) - 1
    val start = level.startY * cols + level.startX
    val startState: LevelState = start to maskOf(carrots, start)
    val reverse = mutableMapOf<LevelState, MutableList<LevelState>>()
    val wins = mutableSetOf<LevelState>()
    val seen = mutableSetOf(startState)
    val queue = ArrayDeque<LevelState>()
    queue.add(startState)
    while (queue.isNotEmpty()) {
        val state = queue.removeFirst()
        if (state.first == goal && state.second == full) {
            wins += state
            continue
        }
        for (dir in GameDir.entries) {
            val landed = GameSolver.step(level, state.first % cols, state.first / cols, dir) ?: continue
            val nextIndex = landed.second * cols + landed.first
            val next: LevelState = nextIndex to (state.second or maskOf(carrots, nextIndex))
            reverse.getOrPut(next) { mutableListOf() } += state
            if (seen.add(next)) queue.add(next)
        }
    }
    val good = mutableSetOf<LevelState>()
    val back = ArrayDeque<LevelState>()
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