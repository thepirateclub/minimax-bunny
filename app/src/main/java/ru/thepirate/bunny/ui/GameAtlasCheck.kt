package ru.thepirate.bunny.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import ru.thepirate.bunny.R

private val showcaseTiles = listOf(
    R.drawable.game_hero to R.string.chat_game_place_hero,
    R.drawable.game_carrot to R.string.chat_game_place_carrot,
    R.drawable.game_bed to R.string.chat_game_place_bed,
    R.drawable.game_stone to R.string.chat_game_place_stone,
    R.drawable.game_fence to R.string.chat_game_place_fence,
    R.drawable.game_arrow to R.string.chat_game_place_arrow,
    R.drawable.game_pit to R.string.chat_game_place_pit,
    R.drawable.game_goal to R.string.chat_game_place_goal_open,
    R.drawable.game_grass to R.string.chat_game_place_hedge,
)

/** Сцена проверки графики игры: герой против иконки, тайлы, морковка в клетке и все состояния поля. */
@Composable
fun GameAtlasShowcase() {
    HeroCompare()
    ShowcaseLabel(stringResource(R.string.icon_check_game_tiles_title))
    TileGrid()
    ShowcaseLabel(stringResource(R.string.icon_check_game_carrot_title))
    CarrotScaleRow()
    val startRound = remember { previewRound(carrotsWanted = 1) }
    val openRound = remember { previewOpenRound() }
    val wonRound = remember { previewWonRound() }
    ShowcaseLabel(stringResource(R.string.icon_check_game_preview_start))
    GamePreviewCard(round = startRound, initialRulesOpen = false)
    ShowcaseLabel(stringResource(R.string.icon_check_game_preview_open))
    GamePreviewCard(round = openRound, initialRulesOpen = false)
    ShowcaseLabel(stringResource(R.string.icon_check_game_preview_won))
    GamePreviewCard(round = wonRound, initialRulesOpen = false)
    Spacer(Modifier.height(4.dp))
}

@Composable
private fun ShowcaseLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp),
    )
}

/** Иконка приложения и игровой спрайт рядом, на одном фоне и в одном размере. */
@Composable
private fun HeroCompare() {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Surface(
            modifier = Modifier.weight(1f),
            shape = RoundedCornerShape(14.dp),
            color = Color(0xFFFAFAF8),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Column(
                modifier = Modifier.padding(vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Image(
                    painter = painterResource(R.drawable.game_icon_ref),
                    contentDescription = null,
                    modifier = Modifier.size(108.dp),
                    contentScale = ContentScale.Fit,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.icon_check_game_icon_title),
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFF5A5A55),
                )
            }
        }
        Surface(
            modifier = Modifier.weight(1f),
            shape = RoundedCornerShape(14.dp),
            color = Color(0xFFFAFAF8),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Column(
                modifier = Modifier.padding(vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(modifier = Modifier.size(108.dp), contentAlignment = Alignment.Center) {
                    Image(
                        painter = painterResource(R.drawable.game_hero),
                        contentDescription = stringResource(R.string.chat_game_place_hero),
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Fit,
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.icon_check_game_hero_title),
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFF5A5A55),
                )
            }
        }
    }
    Text(
        text = stringResource(R.string.icon_check_game_hero_note),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 4.dp),
    )
    Spacer(Modifier.height(4.dp))
    Row(
        modifier = Modifier.fillMaxWidth().height(72.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Surface(
            modifier = Modifier.weight(1f).fillMaxSize(),
            shape = RoundedCornerShape(14.dp),
            color = Color(0xFFFAFAF8),
        ) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Image(
                    painter = painterResource(R.drawable.game_hero),
                    contentDescription = null,
                    modifier = Modifier.size(56.dp),
                    contentScale = ContentScale.Fit,
                )
            }
        }
        Surface(
            modifier = Modifier.weight(1f).fillMaxSize(),
            shape = RoundedCornerShape(14.dp),
            color = Color(0xFF202020),
        ) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Image(
                    painter = painterResource(R.drawable.game_hero),
                    contentDescription = null,
                    modifier = Modifier.size(56.dp),
                    contentScale = ContentScale.Fit,
                )
            }
        }
    }
}

/** Все тайлы атласа на светлом фоне, в сетке по три. */
@Composable
private fun TileGrid() {
    showcaseTiles.chunked(3).forEach { rowItems ->
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            rowItems.forEach { (resId, labelRes) ->
                Column(modifier = Modifier.weight(1f)) {
                    Surface(
                        modifier = Modifier.fillMaxWidth().height(86.dp),
                        shape = RoundedCornerShape(14.dp),
                        color = Color(0xFFFAFAF8),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    ) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Image(
                                painter = painterResource(resId),
                                contentDescription = null,
                                modifier = Modifier.fillMaxSize().padding(5.dp),
                                contentScale = ContentScale.Fit,
                            )
                        }
                    }
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = stringResource(labelRes),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            repeat(3 - rowItems.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

/** Новая морковка: крупно, на грядке и в реальном размере клетки 44 dp. */
@Composable
private fun CarrotScaleRow() {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Surface(
            modifier = Modifier.weight(1f),
            shape = RoundedCornerShape(14.dp),
            color = Color(0xFFFAFAF8),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Column(
                modifier = Modifier.padding(vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Image(
                    painter = painterResource(R.drawable.game_carrot),
                    contentDescription = stringResource(R.string.chat_game_place_carrot),
                    modifier = Modifier.size(96.dp),
                    contentScale = ContentScale.Fit,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.icon_check_game_carrot_big),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Surface(
            modifier = Modifier.weight(1f),
            shape = RoundedCornerShape(14.dp),
            color = Color(0xFFFAFAF8),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Column(
                modifier = Modifier.padding(vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(modifier = Modifier.size(96.dp)) {
                    Image(
                        painter = painterResource(R.drawable.game_bed),
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Fit,
                    )
                    Image(
                        painter = painterResource(R.drawable.game_carrot),
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Fit,
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.icon_check_game_carrot_bed),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Surface(
            modifier = Modifier.weight(1f),
            shape = RoundedCornerShape(14.dp),
            color = Color(0xFFFAFAF8),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Column(
                modifier = Modifier.height(140.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(modifier = Modifier.size(44.dp).background(Color(0xFF7DBF4B))) {
                    Image(
                        painter = painterResource(R.drawable.game_bed),
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Fit,
                    )
                    Image(
                        painter = painterResource(R.drawable.game_carrot),
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Fit,
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.icon_check_game_carrot_cell),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** Превью реального экрана игры в карточке, как в чате. */
@Composable
private fun GamePreviewCard(round: GameRound, initialRulesOpen: Boolean) {
    BunnyCard(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        padding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
    ) {
        GameContent(
            round = round,
            onMove = {},
            onClose = {},
            onAgain = {},
            modifier = Modifier.fillMaxWidth(),
            initialRulesOpen = initialRulesOpen,
            swipeEnabled = false,
        )
    }
}

private fun previewLevel(): GameLevelGenerator.Level = GameLevelGenerator.fallbackLevel()

private fun playUntil(round: GameRound, stop: (GameRound) -> Boolean): GameRound {
    var current = round
    val path = GameSolver.shortestSolution(current.level).orEmpty()
    for (dir in path) {
        if (stop(current)) break
        current = GameRules.move(current, dir)
    }
    return current
}

private fun previewRound(carrotsWanted: Int): GameRound {
    val level = previewLevel()
    val start = GameRound(level = level, x = level.startX, y = level.startY)
    return playUntil(start) { it.carrotsGot >= carrotsWanted }.copy(elapsedSec = 9)
}

private fun previewOpenRound(): GameRound {
    val level = previewLevel()
    val start = GameRound(level = level, x = level.startX, y = level.startY)
    return playUntil(start) { it.goalOpen && !it.won }.copy(elapsedSec = 21)
}

private fun previewWonRound(): GameRound {
    val level = previewLevel()
    val start = GameRound(level = level, x = level.startX, y = level.startY)
    val won = playUntil(start) { it.won }
    return won.copy(elapsedSec = 24, best = level.carrotTotal)
}
