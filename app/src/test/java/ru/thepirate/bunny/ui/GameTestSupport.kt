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