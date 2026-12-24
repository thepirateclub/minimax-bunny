package ru.thepirate.bunny.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import ru.thepirate.bunny.R

private val GoalLockedBg = Color(0xFFFFF4DE)
private val GoalLockedBorder = Color(0xFFE6C98D)
private val GoalText = Color(0xFF4A3317)
private val GoalLink = Color(0xFF9A5A12)
private val GoalOpenBg = Color(0xFFE4F6D8)
private val GoalOpenBorder = Color(0xFF7CBF5E)
private val GoalOpenText = Color(0xFF1E4B16)
private val OpenGreen = Color(0xFF2E7D1E)
private val RulesBg = Color(0xFFFFFBF2)
private val RulesText = Color(0xFF4F3F28)
private val WinCardTop = Color(0xFFE9F9DF)
private val WinCardBottom = Color(0xFFC8ECC0)
private val WinBorder = Color(0xFF6DBA58)
private val WinText = Color(0xFF1D4517)
private val WinStatBorder = Color(0xFF9AD189)

/** Шапка игры: название, счётчик морковок, таймер и закрытие. */
@Composable
internal fun GameHeader(round: GameRound, onClose: () -> Unit, modifier: Modifier = Modifier) {
    Row(modifier = modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = stringResource(R.string.chat_game_title),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            modifier = Modifier.weight(1f),
        )
        Surface(
            shape = RoundedCornerShape(50),
            color = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        ) {
            Row(
                modifier = Modifier.padding(start = 6.dp, end = 8.dp, top = 3.dp, bottom = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Image(
                    painter = painterResource(R.drawable.game_carrot),
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                    contentScale = ContentScale.Fit,
                )
                Spacer(Modifier.width(3.dp))
                Text(
                    text = stringResource(R.string.chat_game_carrots, round.carrotsGot, round.level.carrotTotal),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                )
            }
        }
        Spacer(Modifier.width(6.dp))
        Surface(
            shape = RoundedCornerShape(50),
            color = MaterialTheme.colorScheme.surfaceVariant,
            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        ) {
            Text(
                text = stringResource(R.string.chat_game_time, round.elapsedSec),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                maxLines = 1,
            )
        }
        Spacer(Modifier.width(2.dp))
        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(CircleShape)
                .bouncyClickable(onClick = onClose),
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
}

/** Панель цели: что собрать, сколько осталось, открыта ли мишень и как играть. */
@Composable
internal fun GameGoalPanel(
    round: GameRound,
    onOpenRules: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val open = round.goalOpen
    val textColor = if (open) GoalOpenText else GoalText
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = if (open) GoalOpenBg else GoalLockedBg,
        border = BorderStroke(1.5.dp, if (open) GoalOpenBorder else GoalLockedBorder),
    ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                StepBadge(number = 1, done = open, active = !open)
                Spacer(Modifier.width(7.dp))
                Image(
                    painter = painterResource(R.drawable.game_carrot),
                    contentDescription = null,
                    modifier = Modifier.size(24.dp),
                    contentScale = ContentScale.Fit,
                )
                Spacer(Modifier.width(6.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.chat_game_goal_step_carrots),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = textColor,
                        maxLines = 1,
                    )
                    Spacer(Modifier.height(3.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(1.dp)) {
                        for (i in 0 until round.level.carrotTotal) {
                            Image(
                                painter = painterResource(R.drawable.game_carrot),
                                contentDescription = null,
                                modifier = Modifier
                                    .size(15.dp)
                                    .graphicsLayer { alpha = if (i < round.carrotsGot) 1f else 0.25f },
                                contentScale = ContentScale.Fit,
                            )
                        }
                    }
                }
                Spacer(Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.chat_game_carrots, round.carrotsGot, round.level.carrotTotal),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = textColor,
                    maxLines = 1,
                )
            }
            Spacer(Modifier.height(6.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(textColor.copy(alpha = 0.14f)),
            )
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                StepBadge(number = 2, done = false, active = open)
                Spacer(Modifier.width(7.dp))
                Image(
                    painter = painterResource(R.drawable.game_goal),
                    contentDescription = null,
                    modifier = Modifier
                        .size(22.dp)
                        .graphicsLayer { alpha = if (open) 1f else 0.45f },
                    contentScale = ContentScale.Fit,
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = stringResource(
                        if (open) R.string.chat_game_goal_open_hint else R.string.chat_game_goal_step_target,
                    ),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = textColor,
                    modifier = Modifier.weight(1f),
                    maxLines = 2,
                )
                Spacer(Modifier.width(6.dp))
                GoalStatusPill(open = open)
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                horizontalArrangement = Arrangement.End,
            ) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .bouncyClickable(scaleDown = 0.96f, onClick = onOpenRules)
                        .padding(horizontal = 4.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = ChatIcons.Help,
                        contentDescription = null,
                        modifier = Modifier.size(15.dp),
                        tint = if (open) GoalOpenText else GoalLink,
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = stringResource(R.string.chat_game_rules_show),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = if (open) GoalOpenText else GoalLink,
                    )
                }
            }
        }
    }
}

@Composable
private fun StepBadge(number: Int, done: Boolean, active: Boolean) {
    val background = if (done || active) OpenGreen else Color(0xFFE8D9BC)
    val content = if (done || active) Color.White else Color(0xFF5A4528)
    Box(
        modifier = Modifier.size(20.dp).clip(CircleShape).background(background),
        contentAlignment = Alignment.Center,
    ) {
        if (done) {
            Icon(
                imageVector = ChatIcons.Check,
                contentDescription = null,
                modifier = Modifier.size(12.dp),
                tint = content,
            )
        } else {
            Text(
                text = number.toString(),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = content,
            )
        }
    }
}

@Composable
private fun GoalStatusPill(open: Boolean) {
    val background = if (open) OpenGreen else Color(0xFFEFE0C2)
    val content = if (open) Color.White else Color(0xFF6A5330)
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(background)
            .padding(horizontal = 6.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = if (open) ChatIcons.Check else ChatIcons.Lock,
            contentDescription = null,
            modifier = Modifier.size(11.dp),
            tint = content,
        )
        Spacer(Modifier.width(3.dp))
        Text(
            text = stringResource(if (open) R.string.chat_game_goal_open else R.string.chat_game_goal_locked),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = content,
            maxLines = 1,
        )
    }
}

/** Окно правил: движение, сбор, препятствия и условие победы. Не увеличивает высоту карточки игры. */
@Composable
internal fun GameRulesDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(20.dp),
        containerColor = RulesBg,
        titleContentColor = GoalText,
        textContentColor = RulesText,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = ChatIcons.Help,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                    tint = GoalLink,
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.chat_game_rules_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = GoalText,
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                RuleLine(R.drawable.game_hero, stringResource(R.string.chat_game_rule_move))
                RuleLine(R.drawable.game_carrot, stringResource(R.string.chat_game_rule_collect))
                RuleLine(R.drawable.game_stone, stringResource(R.string.chat_game_rule_block))
                RuleLine(R.drawable.game_arrow, stringResource(R.string.chat_game_rule_arrow))
                RuleLine(R.drawable.game_goal, stringResource(R.string.chat_game_rule_target))
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(
                    text = stringResource(R.string.chat_game_rules_got_it),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = GoalLink,
                )
            }
        },
    )
}

@Composable
private fun RuleLine(iconRes: Int, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Image(
            painter = painterResource(iconRes),
            contentDescription = null,
            modifier = Modifier.size(20.dp),
            contentScale = ContentScale.Fit,
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = RulesText,
        )
    }
}

/** Экран победы: подтверждает, что все морковки собраны и мишень достигнута. */
@Composable
internal fun GameWonPanel(
    round: GameRound,
    onAgain: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(Brush.verticalGradient(listOf(WinCardTop, WinCardBottom)))
            .border(BorderStroke(2.dp, WinBorder), RoundedCornerShape(20.dp))
            .padding(horizontal = 14.dp, vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(modifier = Modifier.size(92.dp), contentAlignment = Alignment.Center) {
            Box(modifier = Modifier.size(88.dp).clip(CircleShape).background(Color(0xCCFFFFFF)))
            Image(
                painter = painterResource(R.drawable.game_hero),
                contentDescription = null,
                modifier = Modifier.size(78.dp),
                contentScale = ContentScale.Fit,
            )
            Icon(
                imageVector = ChatIcons.Sparkle,
                contentDescription = null,
                modifier = Modifier.align(Alignment.TopStart).size(18.dp),
                tint = Color(0xFFF2A51A),
            )
            Icon(
                imageVector = ChatIcons.Sparkle,
                contentDescription = null,
                modifier = Modifier.align(Alignment.BottomEnd).size(16.dp),
                tint = Color(0xFFF2A51A),
            )
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = stringResource(R.string.chat_game_won_title),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = WinText,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = stringResource(R.string.chat_game_won_subtitle),
            style = MaterialTheme.typography.bodySmall,
            color = WinText.copy(alpha = 0.82f),
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(10.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            WinStat(
                modifier = Modifier.weight(1f),
                iconRes = R.drawable.game_carrot,
                label = stringResource(R.string.chat_game_won_carrots),
                value = stringResource(R.string.chat_game_carrots, round.carrotsGot, round.level.carrotTotal),
            )
            WinStat(
                modifier = Modifier.weight(1f),
                iconRes = R.drawable.game_goal,
                label = stringResource(R.string.chat_game_won_time),
                value = stringResource(R.string.chat_game_time, round.elapsedSec),
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = stringResource(R.string.chat_game_best, round.best),
            style = MaterialTheme.typography.labelSmall,
            color = WinText.copy(alpha = 0.72f),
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
private fun WinStat(modifier: Modifier = Modifier, iconRes: Int, label: String, value: String) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = Color(0xB3FFFFFF),
        border = BorderStroke(1.dp, WinStatBorder),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Image(
                painter = painterResource(iconRes),
                contentDescription = null,
                modifier = Modifier.size(24.dp),
                contentScale = ContentScale.Fit,
            )
            Spacer(Modifier.width(6.dp))
            Column {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = WinText.copy(alpha = 0.72f),
                    maxLines = 1,
                )
                Text(
                    text = value,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = WinText,
                    maxLines = 1,
                )
            }
        }
    }
}
