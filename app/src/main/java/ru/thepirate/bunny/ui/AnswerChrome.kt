package ru.thepirate.bunny.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ru.thepirate.bunny.R

@Composable
internal fun formatAnswerTime(durationMs: Long): String {
    val seconds = (durationMs / 1000L).coerceAtLeast(1L).toInt()
    return if (seconds < 60) {
        stringResource(R.string.chat_answer_time_seconds, seconds)
    } else {
        stringResource(R.string.chat_answer_time_minutes, seconds / 60, seconds % 60)
    }
}

/** Компактная кнопка действия с видимой русской подписью и иконкой. */
@Composable
internal fun ActionChip(
    text: String,
    icon: ImageVector,
    container: Color,
    content: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 36.dp,
) {
    Row(
        modifier = modifier
            .height(height)
            .clip(RoundedCornerShape(BunnyRadius.Chip))
            .background(container)
            .bouncyClickable(scaleDown = 0.96f, onClick = onClick)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = ChatIcons.monoOf(icon),
            contentDescription = null,
            modifier = Modifier.size(BunnyIconSize.Small),
            tint = content,
        )
        Spacer(Modifier.width(5.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = content,
            maxLines = 1,
        )
    }
}
