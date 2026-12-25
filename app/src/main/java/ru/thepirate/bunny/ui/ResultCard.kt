package ru.thepirate.bunny.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ru.thepirate.bunny.R
import ru.thepirate.bunny.data.MessageOutcome

private data class OutcomePalette(val container: Color, val content: Color)

/** Плашка неуспеха: ошибка, остановка или честное «Ответа нет». Успешный ответ сюда не попадает. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun OutcomeCard(
    outcome: MessageOutcome,
    modifier: Modifier = Modifier,
    timeText: String? = null,
    detail: String? = null,
    onCopy: (() -> Unit)? = null,
    onRepeat: (() -> Unit)? = null,
) {
    val palette = outcomePalette(outcome)
    val title = stringResource(outcomeTitleRes(outcome))
    val icon = outcomeIcon(outcome)
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(BunnyRadius.Card),
        color = palette.container,
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(palette.content.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = ChatIcons.monoOf(icon),
                        contentDescription = null,
                        modifier = Modifier.size(BunnyIconSize.Small),
                        tint = palette.content,
                    )
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = palette.content,
                    modifier = Modifier.weight(1f),
                )
                if (timeText != null) {
                    Text(
                        text = timeText,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.content,
                    )
                }
            }
            if (!detail.isNullOrBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.content.copy(alpha = 0.9f),
                    modifier = Modifier.padding(start = 34.dp),
                )
            }
            if (onRepeat != null || onCopy != null) {
                Spacer(Modifier.height(8.dp))
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (onRepeat != null) {
                        ResultChip(
                            text = stringResource(R.string.result_repeat),
                            icon = ChatIcons.Refresh,
                            primary = true,
                            palette = palette,
                            onClick = onRepeat,
                        )
                    }
                    if (onCopy != null) {
                        ResultChip(
                            text = stringResource(R.string.chat_action_copy),
                            icon = ChatIcons.Copy,
                            primary = false,
                            palette = palette,
                            onClick = onCopy,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ResultChip(
    text: String,
    icon: ImageVector,
    primary: Boolean,
    palette: OutcomePalette,
    onClick: () -> Unit,
) {
    val container = if (primary) palette.content else palette.content.copy(alpha = 0.12f)
    val content = if (primary) palette.container else palette.content
    ActionChip(
        text = text,
        icon = icon,
        container = container,
        content = content,
        onClick = onClick,
        height = 38.dp,
    )
}

@Composable
private fun outcomePalette(outcome: MessageOutcome): OutcomePalette = when (outcome) {
    MessageOutcome.DONE -> error("outcome_card_failed_only")

    MessageOutcome.FAILED -> OutcomePalette(
        MaterialTheme.colorScheme.errorContainer,
        MaterialTheme.colorScheme.onErrorContainer,
    )

    MessageOutcome.STOPPED -> OutcomePalette(
        MaterialTheme.colorScheme.tertiaryContainer,
        MaterialTheme.colorScheme.onTertiaryContainer,
    )

    MessageOutcome.NO_ANSWER -> OutcomePalette(
        MaterialTheme.colorScheme.surfaceVariant,
        MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

private fun outcomeTitleRes(outcome: MessageOutcome): Int = when (outcome) {
    MessageOutcome.DONE -> error("outcome_card_failed_only")
    MessageOutcome.FAILED -> R.string.result_failed
    MessageOutcome.STOPPED -> R.string.result_stopped
    MessageOutcome.NO_ANSWER -> R.string.result_no_answer
}

private fun outcomeIcon(outcome: MessageOutcome): ImageVector = when (outcome) {
    MessageOutcome.DONE -> error("outcome_card_failed_only")
    MessageOutcome.FAILED -> ChatIcons.Alert
    MessageOutcome.STOPPED -> ChatIcons.Stop
    MessageOutcome.NO_ANSWER -> ChatIcons.Alert
}

fun copyAnswer(context: Context, content: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    clipboard?.setPrimaryClip(ClipData.newPlainText(context.getString(R.string.clip_answer_label), content))
    Toast.makeText(context, R.string.chat_copied, Toast.LENGTH_SHORT).show()
}
