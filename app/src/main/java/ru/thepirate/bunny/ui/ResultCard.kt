package ru.thepirate.bunny.ui

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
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

/** Понятный итог ответа: заметный статус, время и следующие действия. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OutcomeCard(
    outcome: MessageOutcome,
    modifier: Modifier = Modifier,
    timeText: String? = null,
    detail: String? = null,
    onCopy: (() -> Unit)? = null,
    onRegenerate: (() -> Unit)? = null,
    onRepeat: (() -> Unit)? = null,
    onWriteMore: (() -> Unit)? = null,
    onOpenResult: (() -> Unit)? = null,
) {
    val palette = outcomePalette(outcome)
    val title = stringResource(outcomeTitleRes(outcome))
    val icon = outcomeIcon(outcome)
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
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
                        imageVector = icon,
                        contentDescription = null,
                        modifier = Modifier.size(15.dp),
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
            if (onRepeat != null || onWriteMore != null || onOpenResult != null ||
                onCopy != null || onRegenerate != null
            ) {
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
                    if (onOpenResult != null) {
                        ResultChip(
                            text = stringResource(R.string.result_open),
                            icon = ChatIcons.OpenLink,
                            primary = true,
                            palette = palette,
                            onClick = onOpenResult,
                        )
                    }
                    if (onWriteMore != null) {
                        ResultChip(
                            text = stringResource(R.string.result_write_more),
                            icon = ChatIcons.Edit,
                            primary = onRepeat == null && onOpenResult == null,
                            palette = palette,
                            onClick = onWriteMore,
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
                    if (onRegenerate != null) {
                        ResultChip(
                            text = stringResource(R.string.chat_action_regenerate),
                            icon = ChatIcons.Refresh,
                            primary = false,
                            palette = palette,
                            onClick = onRegenerate,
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
    MessageOutcome.DONE -> if (isSystemInDarkTheme()) {
        OutcomePalette(Color(0xFF1E3A2A), Color(0xFF9FE8B4))
    } else {
        OutcomePalette(Color(0xFFE3F6E9), Color(0xFF156E38))
    }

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
    MessageOutcome.DONE -> R.string.result_done
    MessageOutcome.FAILED -> R.string.result_failed
    MessageOutcome.STOPPED -> R.string.result_stopped
    MessageOutcome.NO_ANSWER -> R.string.result_no_answer
}

private fun outcomeIcon(outcome: MessageOutcome): ImageVector = when (outcome) {
    MessageOutcome.DONE -> ChatIcons.Check
    MessageOutcome.FAILED -> ChatIcons.Alert
    MessageOutcome.STOPPED -> ChatIcons.Stop
    MessageOutcome.NO_ANSWER -> ChatIcons.Alert
}

private val URL_REGEX = Regex("https?://[^\\s<>\"')\\]]+")

/** Первая доступная ссылка в ответе для кнопки «Открыть результат». */
fun firstResultLink(content: String): String? =
    URL_REGEX.find(content)?.value?.trimEnd('.', ',', ';', ':', '!', '?', ')', ']', '"', '\'')

fun copyAnswer(context: Context, content: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    clipboard?.setPrimaryClip(ClipData.newPlainText(context.getString(R.string.clip_answer_label), content))
    Toast.makeText(context, R.string.chat_copied, Toast.LENGTH_SHORT).show()
}

fun openResultLink(context: Context, url: String) {
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, R.string.result_link_failed, Toast.LENGTH_LONG).show()
    }
}
