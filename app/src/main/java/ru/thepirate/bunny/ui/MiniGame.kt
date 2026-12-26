package ru.thepirate.bunny.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import ru.thepirate.bunny.data.ReplyStats
import kotlin.math.max
import kotlin.math.min

private val GameRoundSaver = listSaver<GameRound, Int>(
    save = { round ->
        listOf(
            round.level.startX,
            round.level.startY,
            round.x,
            round.y,
            round.carrotsGot,
            round.elapsedSec,
            if (round.playing) 1 else 0,
            if (round.won) 1 else 0,
            round.best,
            round.collected.size,
            round.level.cells.size,
        ) + round.level.cells.map { it.ordinal } + round.collected.sorted() +
            listOf(if (round.hasKey) 1 else 0, if (round.bridgeOpen) 1 else 0)
    },
    restore = { values ->
        val startX = values[0]
        val startY = values[1]
        val cellCount = values.getOrElse(10) { GameLevelGenerator.COLS * GameLevelGenerator.ROWS }
        val ordinals = values.subList(11, 11 + cellCount)
        val cells = ordinals.map { ordinal -> GameCell.entries.getOrElse(ordinal) { GameCell.EMPTY } }
        val collectedCount = values.getOrElse(9) { 0 }
        val collected = values.drop(11 + cellCount).take(collectedCount).toSet()
        val tail = 11 + cellCount + collectedCount
        val hasKey = values.getOrElse(tail) { 0 } == 1
        val bridgeOpen = values.getOrElse(tail + 1) { 0 } == 1
        GameRound(
            level = GameLevelGenerator.Level(
                cells = cells,
                startX = startX,
                startY = startY,
            ),
            x = values[2],
            y = values[3],
            carrotsGot = values[4],
            collected = collected,
            hasKey = hasKey,
            bridgeOpen = bridgeOpen,
            elapsedSec = values[5],
            playing = values[6] == 1,
            won = values[7] == 1,
            best = values[8],
        )
    },
)

/** Тестовый шов: наблюдатель уровня игры; приложение оставляет null и не меняет поведение. */
internal val LocalGameLevelObserver = staticCompositionLocalOf<((GameLevelGenerator.Level) -> Unit)?> { null }

/** Предел высоты карточки игры в dp: на коротком экране карточка прокручивается и помещается над полем ввода. */
internal fun gameCardMaxHeightDp(screenHeightDp: Int): Int = (screenHeightDp - 240).coerceAtLeast(260)

private const val PAD_GAP_DP = 6f
private const val PAD_CROSS_HEIGHT_DP = 92f
private const val PAD_ROW_HEIGHT_DP = 44f
private const val BOARD_TOP_MARGIN_DP = 6f
private const val MIN_BOARD_WIDTH_FRACTION = 0.6f

/**
 * Короткая ли карточка для блока стрелок: если поле и блок крестом (92 dp) не помещаются
 * в доступную высоту, стрелки встают в один ряд (44 dp), и после прокрутки видны и всё поле, и все четыре кнопки.
 */
internal fun gamePadCompact(availableHeightDp: Float, boardWidthDp: Float): Boolean =
    availableHeightDp < gameBoardHeightDp(boardWidthDp) + PAD_GAP_DP + PAD_CROSS_HEIGHT_DP

/**
 * Ширина поля в dp. Не шире карточки; а когда стрелки стоят в ряд, ещё и не шире, чем нужно, чтобы после
 * прокрутки карточки до низа поле целиком было над кнопками. Ниже 60 % ширины карточки поле не сжимается.
 */
internal fun gameBoardWidthDp(availableHeightDp: Float, cardWidthDp: Float, padCompact: Boolean): Float {
    if (!padCompact) return cardWidthDp
    val budget = availableHeightDp - PAD_GAP_DP - PAD_ROW_HEIGHT_DP - BOARD_TOP_MARGIN_DP
    return min(cardWidthDp, max(gameBoardWidthForHeightDp(budget), cardWidthDp * MIN_BOARD_WIDTH_FRACTION))
}

/** Идёт ли время раунда: на открытом окне правил и после победы таймер стоит. */
internal fun gameTimerTicks(playing: Boolean, won: Boolean, rulesOpen: Boolean): Boolean =
    playing && !won && !rulesOpen

/**
 * Мини-игра во время ожидания: клеточное поле, собрать морковки, потом встать на мишень.
 * Рекорд читается из ReplyStats.bestScore и при старте нормализуется в том же хранилище.
 */
@Composable
fun CarrotCatchGame(onClose: () -> Unit, modifier: Modifier = Modifier) {
    CarrotCatchGame(onClose = onClose, modifier = modifier, seed = System.nanoTime())
}

/**
 * Та же игра с заданным seed первого уровня: уровень детерминирован, поэтому поведенческий тест
 * проходит его решателем по кнопкам. В приложении seed случайный, поведение не меняется.
 */
@Composable
internal fun CarrotCatchGame(onClose: () -> Unit, modifier: Modifier, seed: Long) {
    val context = LocalContext.current
    val stats = remember { ReplyStats.get(context) }
    var round by rememberSaveable(stateSaver = GameRoundSaver) {
        mutableStateOf(GameRules.start(seed = seed, best = stats.normalizeBestInPlace(GameLevelGenerator.CARROT_COUNT)))
    }
    val levelObserver = LocalGameLevelObserver.current
    LaunchedEffect(round.level) {
        levelObserver?.invoke(round.level)
    }
    var rulesOpen by rememberSaveable { mutableStateOf(false) }
    val rulesOpenNow by rememberUpdatedState(rulesOpen)

    LaunchedEffect(round.playing, round.won, rulesOpen) {
        if (!round.playing) {
            stats.recordBest(round.best)
            return@LaunchedEffect
        }
        // Ключ эффекта содержит rulesOpen, поэтому при открытии и закрытии окна эффект перезапускается.
        while (gameTimerTicks(round.playing, round.won, rulesOpenNow)) {
            delay(1000)
            round = GameRules.tick(round)
        }
    }
    val latestRound by rememberUpdatedState(round)
    DisposableEffect(Unit) {
        onDispose {
            val finished = GameRules.finish(latestRound)
            stats.recordBest(finished.best)
        }
    }
    val closeAndSave: () -> Unit = {
        val finished = GameRules.finish(round)
        round = finished
        stats.recordBest(finished.best)
        onClose()
    }
    val move: (GameDir) -> Unit = { dir ->
        if (round.playing) round = GameRules.move(round, dir)
    }
    val heightCap = gameCardMaxHeightDp(LocalConfiguration.current.screenHeightDp).dp

    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        // Доступная высота карточки: не больше предела и не больше места, которое дал чат.
        val available = if (maxHeight < heightCap) maxHeight else heightCap
        val padCompact = gamePadCompact(available.value, maxWidth.value)
        val boardWidth = gameBoardWidthDp(available.value, maxWidth.value, padCompact).dp
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = available)
                .verticalScroll(rememberScrollState()),
        ) {
            GameContent(
                round = round,
                onMove = move,
                onClose = closeAndSave,
                onAgain = { round = GameRules.restart(round, seed = System.nanoTime()) },
                modifier = Modifier.fillMaxWidth(),
                padCompact = padCompact,
                boardMaxWidth = boardWidth,
                rulesOpen = rulesOpen,
                onRulesOpenChange = { rulesOpen = it },
            )
        }
    }
}

/**
 * Отрисовка раунда без таймера и записи рекорда: используется в игре и в превью экрана проверки иконок.
 * Правила можно держать снаружи через rulesOpen/onRulesOpenChange, чтобы владелец таймера знал о паузе.
 */
@Composable
internal fun GameContent(
    round: GameRound,
    onMove: (GameDir) -> Unit,
    onClose: () -> Unit,
    onAgain: () -> Unit,
    modifier: Modifier = Modifier,
    initialRulesOpen: Boolean = false,
    swipeEnabled: Boolean = true,
    padCompact: Boolean = false,
    boardMaxWidth: Dp? = null,
    rulesOpen: Boolean? = null,
    onRulesOpenChange: ((Boolean) -> Unit)? = null,
) {
    var localRulesOpen by rememberSaveable { mutableStateOf(initialRulesOpen) }
    val dialogOpen = rulesOpen ?: localRulesOpen
    // Пока владелец не передал rulesOpen, окно живёт внутри и владельца не оповещает:
    // пауза таймера держится на переданном состоянии, без него она не наступит.
    val setDialogOpen: (Boolean) -> Unit = { open ->
        if (rulesOpen == null) {
            localRulesOpen = open
        } else {
            onRulesOpenChange?.invoke(open)
        }
    }
    Column(modifier = modifier) {
        GameHeader(round = round, onClose = onClose)
        if (round.won) {
            Spacer(Modifier.height(8.dp))
            GameWonPanel(round = round, onAgain = onAgain, onClose = onClose)
        } else {
            Spacer(Modifier.height(6.dp))
            GameGoalPanel(
                round = round,
                onOpenRules = { setDialogOpen(true) },
            )
            Spacer(Modifier.height(8.dp))
            GameBoard(
                round = round,
                onSwipe = onMove,
                swipeEnabled = swipeEnabled,
                boardWidth = boardMaxWidth,
                modifier = Modifier.align(Alignment.CenterHorizontally),
            )
            Spacer(Modifier.height(6.dp))
            GamePad(onMove = onMove, compact = padCompact)
        }
    }
    if (dialogOpen && !round.won) {
        GameRulesDialog(onDismiss = { setDialogOpen(false) })
    }
}
