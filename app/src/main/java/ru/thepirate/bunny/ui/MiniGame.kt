package ru.thepirate.bunny.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import ru.thepirate.bunny.data.ReplyStats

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
        ) + round.level.cells.map { it.ordinal } + round.collected.sorted()
    },
    restore = { values ->
        val startX = values[0]
        val startY = values[1]
        val cellCount = values.getOrElse(10) { GameLevelGenerator.COLS * GameLevelGenerator.ROWS }
        val ordinals = values.subList(11, 11 + cellCount)
        val cells = ordinals.map { ordinal -> GameCell.entries.getOrElse(ordinal) { GameCell.EMPTY } }
        val collectedCount = values.getOrElse(9) { 0 }
        val collected = values.drop(11 + cellCount).take(collectedCount).toSet()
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
            elapsedSec = values[5],
            playing = values[6] == 1,
            won = values[7] == 1,
            best = values[8],
        )
    },
)

/**
 * Мини-игра во время ожидания: клеточное поле, собрать морковки, потом встать на мишень.
 * Рекорд читается из ReplyStats.bestScore и при старте нормализуется в том же хранилище.
 */
@Composable
fun CarrotCatchGame(onClose: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val stats = remember { ReplyStats.get(context) }
    var round by rememberSaveable(stateSaver = GameRoundSaver) {
        mutableStateOf(GameRules.start(seed = System.nanoTime(), best = stats.normalizeBestInPlace(GameLevelGenerator.CARROT_COUNT)))
    }

    LaunchedEffect(round.playing, round.won) {
        if (!round.playing) {
            stats.recordBest(round.best)
            return@LaunchedEffect
        }
        while (round.playing && !round.won) {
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

    GameContent(
        round = round,
        onMove = move,
        onClose = closeAndSave,
        onAgain = { round = GameRules.restart(round, seed = System.nanoTime()) },
        modifier = modifier,
    )
}

/**
 * Отрисовка раунда без таймера и записи рекорда: используется в игре и в превью экрана проверки иконок.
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
) {
    var rulesOpen by rememberSaveable { mutableStateOf(initialRulesOpen) }
    Column(modifier = modifier) {
        GameHeader(round = round, onClose = onClose)
        if (round.won) {
            Spacer(Modifier.height(8.dp))
            GameWonPanel(round = round, onAgain = onAgain, onClose = onClose)
        } else {
            Spacer(Modifier.height(6.dp))
            GameGoalPanel(
                round = round,
                onOpenRules = { rulesOpen = true },
            )
            Spacer(Modifier.height(8.dp))
            GameBoard(round = round, onSwipe = onMove, swipeEnabled = swipeEnabled)
            Spacer(Modifier.height(6.dp))
            GamePad(onMove = onMove)
        }
    }
    if (rulesOpen && !round.won) {
        GameRulesDialog(onDismiss = { rulesOpen = false })
    }
}
