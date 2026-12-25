package ru.thepirate.bunny.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ru.thepirate.bunny.R
import ru.thepirate.bunny.data.PcStatus

/** Визуальное состояние статуса: одинаковое на всех экранах. */
enum class PcStatusTone { Neutral, Progress, Positive, Warning, Error }

/** Одно следующее действие, полезное для статуса; показывается там, где уместно. */
enum class PcStatusAction { None, OpenRemoteControl, Retry }

data class PcStatusUi(
    @param:StringRes val labelRes: Int,
    @param:StringRes val explanationRes: Int,
    val tone: PcStatusTone,
)

fun pcStatusUi(status: PcStatus): PcStatusUi = when (status) {
    PcStatus.NotPaired -> PcStatusUi(
        R.string.pc_status_not_paired_label,
        R.string.pc_status_not_paired_text,
        PcStatusTone.Neutral,
    )
    PcStatus.Checking -> PcStatusUi(
        R.string.pc_status_checking_label,
        R.string.pc_status_checking_text,
        PcStatusTone.Progress,
    )
    PcStatus.Connected -> PcStatusUi(
        R.string.pc_status_connected_label,
        R.string.pc_status_connected_text,
        PcStatusTone.Positive,
    )
    PcStatus.Offline -> PcStatusUi(
        R.string.pc_status_offline_label,
        R.string.pc_status_offline_text,
        PcStatusTone.Error,
    )
    PcStatus.NoMainChat -> PcStatusUi(
        R.string.pc_status_no_main_label,
        R.string.pc_status_no_main_text,
        PcStatusTone.Warning,
    )
    PcStatus.Unknown -> PcStatusUi(
        R.string.pc_status_unknown_label,
        R.string.pc_status_unknown_text,
        PcStatusTone.Neutral,
    )
}

fun pcStatusAction(status: PcStatus): PcStatusAction = when (status) {
    PcStatus.NotPaired, PcStatus.NoMainChat -> PcStatusAction.OpenRemoteControl
    PcStatus.Offline, PcStatus.Unknown -> PcStatusAction.Retry
    PcStatus.Checking, PcStatus.Connected -> PcStatusAction.None
}

@Composable
private fun indicatorColor(tone: PcStatusTone): Color = when (tone) {
    PcStatusTone.Positive, PcStatusTone.Progress -> MaterialTheme.colorScheme.primary
    PcStatusTone.Error -> MaterialTheme.colorScheme.error
    PcStatusTone.Warning -> MaterialTheme.colorScheme.tertiary
    PcStatusTone.Neutral -> MaterialTheme.colorScheme.outline
}

@Composable
private fun labelColor(tone: PcStatusTone): Color = when (tone) {
    PcStatusTone.Positive, PcStatusTone.Progress -> MaterialTheme.colorScheme.primary
    PcStatusTone.Error -> MaterialTheme.colorScheme.error
    PcStatusTone.Warning -> MaterialTheme.colorScheme.tertiary
    PcStatusTone.Neutral -> MaterialTheme.colorScheme.onSurfaceVariant
}

@Composable
private fun badgeBackground(tone: PcStatusTone): Color = when (tone) {
    PcStatusTone.Positive, PcStatusTone.Progress -> MaterialTheme.colorScheme.primaryContainer
    PcStatusTone.Error -> MaterialTheme.colorScheme.errorContainer
    PcStatusTone.Warning -> MaterialTheme.colorScheme.tertiaryContainer
    PcStatusTone.Neutral -> MaterialTheme.colorScheme.surfaceVariant
}

@Composable
private fun badgeTint(tone: PcStatusTone): Color = when (tone) {
    PcStatusTone.Positive, PcStatusTone.Progress -> MaterialTheme.colorScheme.onPrimaryContainer
    PcStatusTone.Error -> MaterialTheme.colorScheme.onErrorContainer
    PcStatusTone.Warning -> MaterialTheme.colorScheme.onTertiaryContainer
    PcStatusTone.Neutral -> MaterialTheme.colorScheme.onSurfaceVariant
}

@Composable
private fun cardBorder(tone: PcStatusTone): Color = when (tone) {
    PcStatusTone.Error -> MaterialTheme.colorScheme.error.copy(alpha = 0.4f)
    PcStatusTone.Warning -> MaterialTheme.colorScheme.tertiary.copy(alpha = 0.4f)
    else -> MaterialTheme.colorScheme.outlineVariant
}

@Composable
fun PcStatusIndicator(status: PcStatus, modifier: Modifier = Modifier, dotSize: Dp = 8.dp) {
    val tone = pcStatusUi(status).tone
    if (tone == PcStatusTone.Progress) {
        CircularProgressIndicator(
            modifier = modifier.size(dotSize + 4.dp),
            strokeWidth = 2.dp,
            color = indicatorColor(tone),
        )
    } else {
        Box(
            modifier = modifier
                .size(dotSize)
                .background(indicatorColor(tone), CircleShape),
        )
    }
}

/** Короткая подпись статуса с цветной точкой или индикатором проверки. */
@Composable
fun PcStatusInline(
    status: PcStatus,
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.bodySmall,
) {
    val ui = pcStatusUi(status)
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        PcStatusIndicator(status)
        Spacer(Modifier.width(6.dp))
        Text(
            text = stringResource(ui.labelRes),
            style = style,
            color = labelColor(ui.tone),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Карточка статуса: подпись, человеческое объяснение и одно следующее действие. */
@Composable
fun PcStatusCard(
    status: PcStatus,
    modifier: Modifier = Modifier,
    subject: String? = null,
    onAction: ((PcStatusAction) -> Unit)? = null,
) {
    val ui = pcStatusUi(status)
    val action = if (onAction != null) pcStatusAction(status) else PcStatusAction.None
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(BunnyRadius.Card),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, cardBorder(ui.tone)),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconBadge(
                icon = ChatIcons.MonitorMono,
                size = BunnyBadgeSize.Medium,
                iconSize = BunnyIconSize.Medium,
                background = badgeBackground(ui.tone),
                tint = badgeTint(ui.tone),
            )
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                if (subject != null) {
                    Text(
                        text = subject,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(2.dp))
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PcStatusIndicator(status)
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = stringResource(ui.labelRes),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = labelColor(ui.tone),
                    )
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    text = stringResource(ui.explanationRes),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (action != PcStatusAction.None && onAction != null) {
                    Spacer(Modifier.height(8.dp))
                    BunnyButton(
                        text = stringResource(actionLabelRes(action)),
                        onClick = { onAction(action) },
                        icon = actionIcon(action),
                        primary = false,
                        compact = true,
                    )
                }
            }
        }
    }
}

@StringRes
private fun actionLabelRes(action: PcStatusAction): Int = when (action) {
    PcStatusAction.OpenRemoteControl -> R.string.pc_status_action_open
    PcStatusAction.Retry -> R.string.pc_status_action_retry
    PcStatusAction.None -> R.string.pc_status_action_retry
}

private fun actionIcon(action: PcStatusAction) = when (action) {
    PcStatusAction.OpenRemoteControl -> ChatIcons.OpenLink
    PcStatusAction.Retry -> ChatIcons.Refresh
    PcStatusAction.None -> null
}
