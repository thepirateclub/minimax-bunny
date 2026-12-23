package ru.thepirate.bunny.ui

import android.animation.ValueAnimator
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import ru.thepirate.bunny.R
import ru.thepirate.bunny.data.ReplyStats
import kotlin.math.abs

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

/** Уровень хранит свой seed для восстановления после поворота экрана. */
private val GameLevelGenerator.Level.seed: Long
    get() = seedOf(cells, startX, startY)

private fun seedOf(cells: List<GameCell>, startX: Int, startY: Int): Long {
    var hash = 1469598103934665603L
    cells.forEach { cell ->
        hash = hash xor cell.ordinal.toLong()
        hash *= 1099511628211L
    }
    hash = hash xor (startX * 31 + startY).toLong()
    return hash
}

/**
 * Мини-игра во время ожидания: клеточное поле, собрать морковки, дойти до выхода.
 * Точка запуска и рекорд те же, что у прежней игры: ReplyStats.bestScore/recordBest.
 */
@Composable
fun CarrotCatchGame(onClose: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val stats = remember { ReplyStats.get(context) }
    var round by rememberSaveable(stateSaver = GameRoundSaver) {
        mutableStateOf(GameRules.start(seed = System.nanoTime(), best = stats.bestScore()))
    }
    val animationsEnabled = remember { ValueAnimator.areAnimatorsEnabled() }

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

    Column(modifier = modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(R.string.chat_game_title),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
            Image(
                painter = painterResource(R.drawable.game_carrot),
                contentDescription = stringResource(R.string.chat_game_carrot),
                modifier = Modifier.size(22.dp),
                contentScale = ContentScale.Fit,
            )
            Spacer(Modifier.width(4.dp))
            Text(
                text = stringResource(
                    R.string.chat_game_carrots,
                    round.carrotsGot,
                    round.level.carrotTotal,
                ),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text = stringResource(R.string.chat_game_time, round.elapsedSec),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.width(4.dp))
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(androidx.compose.foundation.shape.CircleShape)
                    .bouncyClickable(onClick = closeAndSave),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = ChatIcons.Close,
                    contentDescription = stringResource(R.string.chat_game_close),
                    modifier = Modifier.size(16.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (!round.won && round.playing) {
            Spacer(Modifier.height(2.dp))
            Text(
                text = stringResource(
                    if (round.goalOpen) R.string.chat_game_hint_goal else R.string.chat_game_hint_collect,
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(8.dp))
        if (round.won) {
            GameWonPanel(
                round = round,
                onAgain = { round = GameRules.restart(round, seed = System.nanoTime()) },
                onClose = closeAndSave,
            )
        } else {
            GameBoard(
                round = round,
                onSwipe = move,
            )
            Spacer(Modifier.height(6.dp))
            GamePad(onMove = move)
        }
        if (!animationsEnabled && round.playing) {
            Spacer(Modifier.height(2.dp))
        }
    }
}

@Composable
private fun GameWonPanel(round: GameRound, onAgain: () -> Unit, onClose: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Image(
            painter = painterResource(R.drawable.game_hero),
            contentDescription = null,
            modifier = Modifier.size(64.dp),
            contentScale = ContentScale.Fit,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = stringResource(R.string.chat_game_finished, round.elapsedSec),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = stringResource(R.string.chat_game_best, round.best),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BunnyButton(
                text = stringResource(R.string.chat_game_again),
                onClick = onAgain,
                icon = ChatIcons.Play,
                compact = true,
            )
            BunnyButton(
                text = stringResource(R.string.chat_game_close),
                onClick = onClose,
                primary = false,
                compact = true,
            )
        }
    }
}

@Composable
private fun GameBoard(round: GameRound, onSwipe: (GameDir) -> Unit) {
    val dirt = MaterialTheme.colorScheme.surfaceVariant
    val dirtAlt = MaterialTheme.colorScheme.surfaceContainerLowest
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(dirt)
            .pointerInput(round.x, round.y, round.playing) {
                var totalX = 0f
                var totalY = 0f
                detectDragGestures(
                    onDragStart = { totalX = 0f; totalY = 0f },
                    onDragEnd = { totalX = 0f; totalY = 0f },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        totalX += dragAmount.x
                        totalY += dragAmount.y
                        val threshold = 48.dp.toPx()
                        if (abs(totalX) > threshold || abs(totalY) > threshold) {
                            val dir = if (abs(totalX) > abs(totalY)) {
                                if (totalX > 0) GameDir.RIGHT else GameDir.LEFT
                            } else {
                                if (totalY > 0) GameDir.DOWN else GameDir.UP
                            }
                            onSwipe(dir)
                            totalX = 0f
                            totalY = 0f
                        }
                    },
                )
            },
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            for (row in 0 until GameLevelGenerator.ROWS) {
                Row(modifier = Modifier.fillMaxWidth()) {
                    for (col in 0 until GameLevelGenerator.COLS) {
                        GameTile(
                            cell = round.level.cellAt(col, row),
                            index = row * GameLevelGenerator.COLS + col,
                            collected = indexOf(col, row) in round.collected,
                            isHero = col == round.x && row == round.y,
                            goalOpen = round.goalOpen,
                            checker = (col + row) % 2 == 0,
                            dirt = dirt,
                            dirtAlt = dirtAlt,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}

private fun indexOf(col: Int, row: Int): Int = row * GameLevelGenerator.COLS + col

@Composable
private fun GameTile(
    cell: GameCell,
    index: Int,
    collected: Boolean,
    isHero: Boolean,
    goalOpen: Boolean,
    checker: Boolean,
    dirt: androidx.compose.ui.graphics.Color,
    dirtAlt: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .aspectRatio(1f)
            .padding(1.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(if (checker) dirt else dirtAlt),
        contentAlignment = Alignment.Center,
    ) {
        when (cell) {
            GameCell.GRASS -> GameImage(R.drawable.game_grass, null, Modifier.fillMaxWidth())
            GameCell.STONE -> GameImage(R.drawable.game_stone, null, Modifier.fillMaxWidth().padding(2.dp))
            GameCell.FENCE -> GameImage(R.drawable.game_fence, null, Modifier.fillMaxWidth().padding(3.dp))
            GameCell.PIT -> GameImage(R.drawable.game_pit, null, Modifier.fillMaxWidth().padding(2.dp))
            GameCell.CARROT -> if (!collected) {
                GameImage(R.drawable.game_carrot, null, Modifier.fillMaxWidth().padding(3.dp))
            }
            GameCell.GOAL -> GameImage(
                R.drawable.game_goal,
                null,
                Modifier
                    .fillMaxWidth()
                    .padding(3.dp)
                    .graphicsLayer {
                        alpha = if (goalOpen) 1f else 0.45f
                    },
            )
            GameCell.ARROW_UP, GameCell.ARROW_DOWN, GameCell.ARROW_LEFT, GameCell.ARROW_RIGHT -> {
                val rotations = mapOf(
                    GameCell.ARROW_RIGHT to 0f,
                    GameCell.ARROW_DOWN to 90f,
                    GameCell.ARROW_LEFT to 180f,
                    GameCell.ARROW_UP to 270f,
                )
                GameImage(
                    R.drawable.game_arrow,
                    null,
                    Modifier
                        .fillMaxWidth()
                        .padding(3.dp)
                        .graphicsLayer { rotationZ = rotations.getValue(cell) },
                )
            }
            GameCell.EMPTY -> Unit
        }
        if (isHero) {
            GameImage(
                R.drawable.game_hero,
                null,
                Modifier.fillMaxWidth().padding(1.dp),
            )
        }
    }
}

@Composable
private fun GameImage(resId: Int, contentDescription: String?, modifier: Modifier = Modifier) {
    Image(
        painter = painterResource(resId),
        contentDescription = contentDescription,
        modifier = modifier,
        contentScale = ContentScale.Fit,
    )
}

@Composable
private fun GamePad(onMove: (GameDir) -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        PadButton(ChatIcons.ArrowUp, R.string.chat_game_up, onClick = { onMove(GameDir.UP) })
        Row(horizontalArrangement = Arrangement.spacedBy(36.dp)) {
            PadButton(ChatIcons.Back, R.string.chat_game_left, onClick = { onMove(GameDir.LEFT) })
            PadButton(ChatIcons.ChevronDown, R.string.chat_game_down, onClick = { onMove(GameDir.DOWN) })
            PadButton(ChatIcons.ChevronRight, R.string.chat_game_right, onClick = { onMove(GameDir.RIGHT) })
        }
    }
}

@Composable
private fun PadButton(icon: androidx.compose.ui.graphics.vector.ImageVector, labelRes: Int, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(44.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.primaryContainer)
            .bouncyClickable(scaleDown = 0.9f, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = stringResource(labelRes),
            modifier = Modifier.size(22.dp),
            tint = MaterialTheme.colorScheme.onPrimaryContainer,
        )
    }
}
