package ru.thepirate.bunny.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ru.thepirate.bunny.R

/** Цитата того, на что отвечает пользователь: полоса слева и реальный текст внутри. */
@Composable
internal fun QuoteBlock(
    quote: ServiceQuote,
    textColor: Color,
    onChatLinkClick: (String) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val segments = remember(quote.text) { messageSegments(quote.text) }
    if (segments.isEmpty()) return
    Row(modifier = modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
        Box(
            modifier = Modifier
                .width(3.dp)
                .fillMaxHeight()
                .clip(RoundedCornerShape(2.dp))
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)),
        )
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.quote_label),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.height(4.dp))
            MessageSegmentsView(
                segments = segments,
                textColor = textColor,
                onChatLinkClick = onChatLinkClick,
            )
        }
    }
}

/** Компактная плашка уже данного ответа: вопрос и выбранный вариант. */
@Composable
internal fun AnswerPlate(answer: ServiceAnswer, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = ChatIcons.Check,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = MaterialTheme.colorScheme.primary,
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = stringResource(
                        if (answer.readable) R.string.answer_plate_label else R.string.answer_plate_unreadable,
                    ),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (answer.readable) {
                answer.entries.forEach { entry ->
                    Spacer(Modifier.height(6.dp))
                    if (entry.question.isNotBlank()) {
                        Text(
                            text = entry.question,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(
                        text = if (entry.skipped || entry.answer.isBlank()) {
                            stringResource(R.string.answer_no_answer)
                        } else {
                            entry.answer
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
    }
}

/** Свёрнутая плашка служебного блока: подпись и реальное содержимое только при раскрытии. */
@Composable
internal fun ServiceNoticePlate(
    notice: ServiceNotice,
    textColor: Color,
    onChatLinkClick: (String) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    var expanded by rememberSaveable(notice.tagName, notice.kind.name, notice.body.length, notice.body.hashCode()) {
        mutableStateOf(false)
    }
    val preview = remember(notice.body) { noticePreview(notice.body) }
    val bodySegments = remember(notice.body, expanded) {
        if (expanded) messageSegments(stripBareServiceTags(notice.body)) else emptyList()
    }
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .bouncyClickable(scaleDown = 0.985f) { expanded = !expanded },
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = noticeIcon(notice.kind),
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(noticeLabelRes(notice.kind)),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (!expanded && preview.isNotEmpty()) {
                        Text(
                            text = preview,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Icon(
                    imageVector = if (expanded) ChatIcons.ChevronDown else ChatIcons.ChevronRight,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (expanded && bodySegments.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                MessageSegmentsView(
                    segments = bodySegments,
                    textColor = textColor,
                    onChatLinkClick = onChatLinkClick,
                )
            }
        }
    }
}

private fun noticePreview(body: String): String =
    displayMessageText(body)
        .replace(Regex("<[^>]*>"), " ")
        .replace(Regex("\\s+"), " ")
        .trim()
        .take(120)

private fun noticeLabelRes(kind: ServiceNoticeKind): Int = when (kind) {
    ServiceNoticeKind.SYSTEM_REMINDER -> R.string.service_notice_system_reminder
    ServiceNoticeKind.TASK_ATTENTION -> R.string.service_notice_task_attention
    ServiceNoticeKind.BACKGROUND_TASK_FINISHED -> R.string.service_notice_background_task
    ServiceNoticeKind.OTHER -> R.string.service_notice_unknown
}

private fun noticeIcon(kind: ServiceNoticeKind) = when (kind) {
    ServiceNoticeKind.SYSTEM_REMINDER -> ChatIcons.Inbox
    ServiceNoticeKind.TASK_ATTENTION -> ChatIcons.Alert
    ServiceNoticeKind.BACKGROUND_TASK_FINISHED -> ChatIcons.Tasks
    ServiceNoticeKind.OTHER -> ChatIcons.Tool
}
