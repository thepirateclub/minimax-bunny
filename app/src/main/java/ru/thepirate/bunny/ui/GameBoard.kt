package ru.thepirate.bunny.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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

/** Деревянная рамка поля. */
private val BoardFrame = Color(0xFF6B4A2B)
private const val FRAME_DP = 3
/** Запас морковки относительно клетки: у картинки прозрачные поля, видимая часть занимает 65 x 74 % клетки. */
internal const val CARROT_SCALE = 1.2f

/** Высота поля в dp по его ширине: сетка 7x6 клеток. */
internal fun gameBoardHeightDp(widthDp: Float): Float = widthDp * GameLevelGenerator.ROWS / GameLevelGenerator.COLS

/** Ширина поля в dp по его высоте: сетка 7x6 клеток. */
internal fun gameBoardWidthForHeightDp(heightDp: Float): Float = heightDp * GameLevelGenerator.COLS / GameLevelGenerator.ROWS

/** Метка сетки поля для поведенческого теста геометрии: размеры и положение клеток сверяются с генератором. */
internal const val GAME_BOARD_TAG = "game_board"

/**
 * Игровое поле: сетка клеток в деревянной рамке. Клетка - либо живая изгородь, либо тропинка,
 * на которой лежат морковка, камень или забор. Герой стоит на своей клетке.
 */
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
    Box(
        modifier = modifier
            .then(if (boardWidth != null) Modifier.width(boardWidth) else Modifier.fillMaxWidth())
            .aspectRatio(GameLevelGenerator.COLS.toFloat() / GameLevelGenerator.ROWS.toFloat())
            .then(gesture),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .border(BorderStroke(FRAME_DP.dp, BoardFrame), RoundedCornerShape(12.dp))
                .padding(FRAME_DP.dp)
                .clip(RoundedCornerShape(9.dp))
                .testTag(GAME_BOARD_TAG),
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                for (row in 0 until GameLevelGenerator.ROWS) {
                    Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        for (col in 0 until GameLevelGenerator.COLS) {
                            val index = row * GameLevelGenerator.COLS + col
                            GameTile(
                                cell = round.level.cellAt(col, row),
                                collected = index in round.collected,
                                isHero = col == round.x && row == round.y,
                                modifier = Modifier.weight(1f).fillMaxHeight(),
                            )
                        }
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
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        val hedge = cell == GameCell.GRASS
        Image(
            painter = painterResource(if (hedge) R.drawable.game_grass else R.drawable.game_dirt),
            contentDescription = stringResource(
                if (hedge) R.string.chat_game_place_hedge else R.string.chat_game_place_path,
            ),
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop,
        )
        when (cell) {
            GameCell.STONE -> {
                GroundShadow()
                GameObject(R.drawable.game_stone, stringResource(R.string.chat_game_place_stone))
            }
            GameCell.FENCE -> {
                GroundShadow()
                GameObject(R.drawable.game_fence, stringResource(R.string.chat_game_place_fence))
            }
            GameCell.CARROT -> {
                if (!collected) {
                    GameObject(
                        resId = R.drawable.game_carrot,
                        contentDescription = stringResource(R.string.chat_game_place_carrot),
                        modifier = Modifier.graphicsLayer {
                            scaleX = CARROT_SCALE
                            scaleY = CARROT_SCALE
                        },
                    )
                }
            }
            GameCell.DIRT, GameCell.GRASS -> Unit
        }
        if (isHero) {
            GroundShadow()
            GameObject(R.drawable.game_hero, stringResource(R.string.chat_game_place_hero))
        }
    }
}

/** Мягкая тень под предметом: он стоит на тропинке, а не висит над ней. */
@Composable
private fun BoxScope.GroundShadow() {
    Box(
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .padding(bottom = 2.dp)
            .fillMaxWidth(0.62f)
            .height(7.dp)
            .clip(CircleShape)
            .background(Color(0x38000000)),
    )
}

@Composable
private fun GameObject(resId: Int, contentDescription: String?, modifier: Modifier = Modifier) {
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
