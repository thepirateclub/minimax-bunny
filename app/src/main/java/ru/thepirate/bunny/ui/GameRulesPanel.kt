package ru.thepirate.bunny.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ru.thepirate.bunny.R

/**
 * Окно правил: движение, сбор, препятствия, четыре новых элемента и условие победы.
 * Список прокручивается, поэтому окно помещается и на коротком экране.
 */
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
                    imageVector = ChatIcons.HelpMono,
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
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                RuleLine(R.drawable.game_hero, stringResource(R.string.chat_game_rule_move))
                RuleLine(R.drawable.game_carrot, stringResource(R.string.chat_game_rule_collect))
                RuleLine(R.drawable.game_stone, stringResource(R.string.chat_game_rule_block))
                RuleLine(R.drawable.game_arrow, stringResource(R.string.chat_game_rule_arrow))
                RuleLine(R.drawable.game_key, stringResource(R.string.chat_game_rule_key))
                RuleLine(R.drawable.game_barrier, stringResource(R.string.chat_game_rule_barrier))
                RuleLine(R.drawable.game_lever, stringResource(R.string.chat_game_rule_bridge))
                RuleLine(R.drawable.game_hole, stringResource(R.string.chat_game_rule_hole))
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

/** Строка подсказки о новом элементе: почему шаг не сделан или что только что произошло. */
internal fun gameHintRes(hint: GameHint): Int = when (hint) {
    GameHint.GATE_LOCKED -> R.string.chat_game_hint_gate_locked
    GameHint.BARRIER_WRONG_WAY -> R.string.chat_game_hint_barrier
    GameHint.BRIDGE_UP -> R.string.chat_game_hint_bridge_up
    GameHint.KEY_TAKEN -> R.string.chat_game_hint_key_taken
    GameHint.BRIDGE_OPEN -> R.string.chat_game_hint_bridge_open
    GameHint.TELEPORTED -> R.string.chat_game_hint_teleport
}
