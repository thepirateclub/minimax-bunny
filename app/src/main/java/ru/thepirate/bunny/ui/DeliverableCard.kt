package ru.thepirate.bunny.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ru.thepirate.bunny.R

/** Сегменты сообщения в порядке ответа: текст и карточки выдачи файлов. */
@Composable
internal fun MessageSegmentsView(
    segments: List<MessageSegment>,
    modifier: Modifier = Modifier,
    textColor: Color = MaterialTheme.colorScheme.onSurface,
    onChatLinkClick: (String) -> Unit = {},
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        segments.forEach { segment ->
            when (segment) {
                is MessageSegment.TextPart -> SelectionContainer {
                    InlineCodeMessageText(
                        part = segment,
                        textColor = textColor,
                        onChatLinkClick = onChatLinkClick,
                    )
                }
                is MessageSegment.Assets -> Column(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    segment.items.forEach { item ->
                        DeliverableCard(item = item, modifier = Modifier.fillMaxWidth())
                    }
                }
                is ServiceQuote -> QuoteBlock(
                    quote = segment,
                    textColor = textColor,
                    onChatLinkClick = onChatLinkClick,
                )
                is ServiceAnswer -> AnswerPlate(answer = segment)
                is ServiceNotice -> ServiceNoticePlate(
                    notice = segment,
                    textColor = textColor,
                    onChatLinkClick = onChatLinkClick,
                )
            }
        }
    }
}

/** Карточка элемента блока <deliver-assets>: имя, подпись, тип и честная доступность файла. */
@Composable
internal fun DeliverableCard(item: DeliverableItem, modifier: Modifier = Modifier) {
    val typeLabel = stringResource(deliverableTypeRes(item.type))
    val icon = deliverableIcon(item.type)
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.displayName,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(Modifier.height(4.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        DeliverableTag(typeLabel)
                        if (item.isEvidence) {
                            DeliverableTag(stringResource(R.string.deliver_role_evidence))
                        }
                    }
                }
            }
            if (item.caption.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = item.caption,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = stringResource(R.string.deliver_unavailable),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (item.src.isNotBlank()) {
                Text(
                    text = stringResource(R.string.deliver_path, item.src),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun DeliverableTag(text: String) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}

private fun deliverableTypeRes(type: DeliverableType): Int = when (type) {
    DeliverableType.FILE -> R.string.deliver_type_file
    DeliverableType.IMAGE -> R.string.deliver_type_image
    DeliverableType.LINK -> R.string.deliver_type_link
    DeliverableType.OTHER -> R.string.deliver_type_other
}

private fun deliverableIcon(type: DeliverableType) = when (type) {
    DeliverableType.FILE -> ChatIcons.File
    DeliverableType.IMAGE -> ChatIcons.Image
    DeliverableType.LINK -> ChatIcons.Link
    DeliverableType.OTHER -> ChatIcons.File
}
