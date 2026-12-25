package ru.thepirate.bunny.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ru.thepirate.bunny.R
import kotlin.math.abs

private const val BOARD_W = 1098f
private const val BOARD_H = 948f
private const val BOARD_BORDER = 24f
private const val BOARD_CELL = 150f

/** Высота поля в dp по его ширине: пропорции подложки 1098x948. */
internal fun gameBoardHeightDp(widthDp: Float): Float = widthDp * BOARD_H / BOARD_W

/** Ширина поля в dp по его высоте: пропорции подложки 1098x948. */
internal fun gameBoardWidthForHeightDp(heightDp: Float): Float = heightDp * BOARD_W / BOARD_H

/** Метка поля для поведенческого теста геометрии: размеры поля сверяются с PNG и сеткой генератора. */
internal const val GAME_BOARD_TAG = "game_board"

/** Игровое поле целиком: фоновая картинка огорода с сеткой и рамкой, поверх - объекты по клеткам. */
@Composable
internal fun GameBoard(
    round: GameRound,
    onSwipe: (GameDir) -> Unit,
    modifier: Modifier = Modifier,
    swipeEnabled: Boolean = true,
    boardWidth: Dp? = null,
) {
    val currentOnSwipe by rememberUpdatedState(onSwipe)
    val gesture = if (swipeEnabled) {
        Modifier.pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                down.consume()
                var totalX = 0f
                var totalY = 0f
                val pointerId = down.id
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val change = event.changes.firstOrNull { it.id == pointerId } ?: break
                    if (!change.pressed) {
                        change.consume()
                        break
                    }
                    val dx = change.position.x - change.previousPosition.x
                    val dy = change.position.y - change.previousPosition.y
                    change.consume()
                    totalX += dx
                    totalY += dy
                    val threshold = 48.dp.toPx()
                    if (abs(totalX) > threshold || abs(totalY) > threshold) {
                        val dir = if (abs(totalX) > abs(totalY)) {
                            if (totalX > 0) GameDir.RIGHT else GameDir.LEFT
                        } else {
                            if (totalY > 0) GameDir.DOWN else GameDir.UP
                        }
                        currentOnSwipe(dir)
                        totalX = 0f
                        totalY = 0f
                    }
                }
            }
        }
    } else {
        Modifier
    }
    BoxWithConstraints(
        modifier = modifier
            .then(if (boardWidth != null) Modifier.width(boardWidth) else Modifier.fillMaxWidth())
            .aspectRatio(BOARD_W / BOARD_H)
            .testTag(GAME_BOARD_TAG)
            .then(gesture),
    ) {
        val cell = maxWidth * BOARD_CELL / BOARD_W
        val border = maxWidth * BOARD_BORDER / BOARD_W
        Image(
            painter = painterResource(R.drawable.game_board_bg),
            contentDescription = null,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.FillBounds,
        )
        Column(modifier = Modifier.fillMaxSize().padding(border)) {
            for (row in 0 until GameLevelGenerator.ROWS) {
                Row {
                    for (col in 0 until GameLevelGenerator.COLS) {
                        val index = row * GameLevelGenerator.COLS + col
                        GameTile(
                            cell = round.level.cellAt(col, row),
                            collected = index in round.collected,
                            isHero = col == round.x && row == round.y,
                            goalOpen = round.goalOpen,
                            hasKey = round.hasKey,
                            bridgeOpen = round.bridgeOpen,
                            modifier = Modifier.size(cell),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun GameTile(
    cell: GameCell,
    collected: Boolean,
    isHero: Boolean,
    goalOpen: Boolean,
    hasKey: Boolean,
    bridgeOpen: Boolean,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        when (cell) {
            GameCell.GRASS -> GameImage(
                R.drawable.game_grass,
                stringResource(R.string.chat_game_place_hedge),
            )
            GameCell.STONE -> GameImage(
                R.drawable.game_stone,
                stringResource(R.string.chat_game_place_stone),
            )
            GameCell.FENCE -> GameImage(
                R.drawable.game_fence,
                stringResource(R.string.chat_game_place_fence),
            )
            GameCell.PIT -> GameImage(
                R.drawable.game_pit,
                stringResource(R.string.chat_game_place_pit),
            )
            GameCell.CARROT -> {
                GameImage(R.drawable.game_bed, stringResource(R.string.chat_game_place_bed))
                if (!collected) {
                    GameImage(R.drawable.game_carrot, stringResource(R.string.chat_game_place_carrot))
                }
            }
            GameCell.GOAL -> {
                if (goalOpen) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.94f)
                            .aspectRatio(1f)
                            .clip(CircleShape)
                            .background(Color(0x99FFE36B)),
                    )
                }
                GameImage(
                    resId = R.drawable.game_goal,
                    contentDescription = stringResource(
                        if (goalOpen) R.string.chat_game_place_goal_open else R.string.chat_game_place_goal_locked,
                    ),
                    modifier = Modifier.graphicsLayer { alpha = if (goalOpen) 1f else 0.45f },
                )
            }
            GameCell.KEY -> if (!hasKey) {
                GameImage(R.drawable.game_key, stringResource(R.string.chat_game_place_key))
            }
            GameCell.GATE -> GameImage(
                resId = if (hasKey) R.drawable.game_gate_open else R.drawable.game_gate,
                contentDescription = stringResource(
                    if (hasKey) R.string.chat_game_place_gate_open else R.string.chat_game_place_gate_locked,
                ),
            )
            GameCell.BARRIER_UP, GameCell.BARRIER_DOWN, GameCell.BARRIER_LEFT, GameCell.BARRIER_RIGHT -> {
                val rotation = when (cell) {
                    GameCell.BARRIER_RIGHT -> 0f
                    GameCell.BARRIER_DOWN -> 90f
                    GameCell.BARRIER_LEFT -> 180f
                    else -> 270f
                }
                GameImage(
                    resId = R.drawable.game_barrier,
                    contentDescription = stringResource(R.string.chat_game_place_barrier),
                    modifier = Modifier.graphicsLayer { rotationZ = rotation },
                )
            }
            GameCell.LEVER -> GameImage(
                resId = if (bridgeOpen) R.drawable.game_lever_on else R.drawable.game_lever,
                contentDescription = stringResource(
                    if (bridgeOpen) R.string.chat_game_place_lever_on else R.string.chat_game_place_lever_off,
                ),
            )
            GameCell.BRIDGE_PIT -> {
                GameImage(R.drawable.game_pit, stringResource(R.string.chat_game_place_pit))
                if (bridgeOpen) {
                    GameImage(R.drawable.game_bridge, stringResource(R.string.chat_game_place_bridge))
                }
            }
            GameCell.HOLE -> GameImage(R.drawable.game_hole, stringResource(R.string.chat_game_place_hole))
            GameCell.ARROW_UP, GameCell.ARROW_DOWN, GameCell.ARROW_LEFT, GameCell.ARROW_RIGHT -> {
                val rotation = when (cell) {
                    GameCell.ARROW_RIGHT -> 0f
                    GameCell.ARROW_DOWN -> 90f
                    GameCell.ARROW_LEFT -> 180f
                    else -> 270f
                }
                GameImage(
                    resId = R.drawable.game_arrow,
                    contentDescription = stringResource(R.string.chat_game_place_arrow),
                    modifier = Modifier.graphicsLayer { rotationZ = rotation },
                )
            }
            GameCell.EMPTY -> Unit
        }
        if (cell == GameCell.GOAL) {
            GoalBadge(
                open = goalOpen,
                modifier = Modifier.align(Alignment.BottomEnd).padding(1.dp),
            )
        }
        if (isHero) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 1.dp)
                    .fillMaxWidth(0.46f)
                    .aspectRatio(2.4f)
                    .clip(CircleShape)
                    .background(Color(0x33000000)),
            )
            GameImage(
                resId = R.drawable.game_hero,
                contentDescription = stringResource(R.string.chat_game_place_hero),
            )
        }
    }
}

@Composable
private fun GoalBadge(open: Boolean, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .size(15.dp)
            .clip(CircleShape)
            .background(if (open) Color(0xFF2E7D1E) else Color(0xCC3A2A16)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = if (open) ChatIcons.CheckMono else ChatIcons.LockMono,
            contentDescription = null,
            modifier = Modifier.size(9.dp),
            tint = Color.White,
        )
    }
}

@Composable
private fun GameImage(resId: Int, contentDescription: String?, modifier: Modifier = Modifier) {
    Image(
        painter = painterResource(resId),
        contentDescription = contentDescription,
        modifier = modifier.fillMaxSize(),
        contentScale = ContentScale.Fit,
    )
}

/**
 * Блок стрелок: крестом на высоком экране, в один ряд на коротком.
 * В один ряд блок занимает 44 dp вместо 92 dp, поэтому поле и все четыре кнопки видны вместе.
 */
@Composable
internal fun GamePad(onMove: (GameDir) -> Unit, compact: Boolean, modifier: Modifier = Modifier) {
    if (compact) {
        Row(
            modifier = modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
        ) {
            PadButton(ChatIcons.Back, R.string.chat_game_left, onClick = { onMove(GameDir.LEFT) })
            PadButton(ChatIcons.ArrowUp, R.string.chat_game_up, onClick = { onMove(GameDir.UP) })
            PadButton(ChatIcons.ChevronDown, R.string.chat_game_down, onClick = { onMove(GameDir.DOWN) })
            PadButton(ChatIcons.ChevronRight, R.string.chat_game_right, onClick = { onMove(GameDir.RIGHT) })
        }
        return
    }
    Column(
        modifier = modifier.fillMaxWidth(),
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
        BunnyIcon(
            imageVector = icon,
            contentDescription = stringResource(labelRes),
            modifier = Modifier.size(BunnyIconSize.Large),
        )
    }
}
