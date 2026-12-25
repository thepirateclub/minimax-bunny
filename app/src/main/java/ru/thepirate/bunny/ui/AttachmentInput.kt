package ru.thepirate.bunny.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ru.thepirate.bunny.R
import ru.thepirate.bunny.data.LocalAttachment
import ru.thepirate.bunny.data.LocalAttachments
import ru.thepirate.bunny.data.isImageAttachment

/** Кнопка прикрепления файлов: системный выбор документов, несколько файлов за раз. */
@Composable
internal fun AttachButton(enabled: Boolean, onAttachment: (LocalAttachment) -> Unit) {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris: List<Uri> ->
        uris.forEach { uri ->
            val described = runCatching { LocalAttachments.describe(context, uri) }.getOrNull()
            if (described != null) onAttachment(described)
        }
    }
    val content = if (enabled) {
        MaterialTheme.colorScheme.onSecondaryContainer
    } else {
        MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.45f)
    }
    Box(
        modifier = Modifier
            .size(38.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.secondaryContainer.copy(alpha = if (enabled) 0.8f else 0.4f))
            .bouncyClickable(enabled = enabled, scaleDown = 0.88f) { launcher.launch(arrayOf("*/*")) },
        contentAlignment = Alignment.Center,
    ) {
        BunnyIcon(
            imageVector = ChatIcons.PaperclipMono,
            contentDescription = stringResource(R.string.attachment_attach),
            modifier = Modifier.size(BunnyIconSize.Medium),
            tint = content,
        )
    }
}

/** Файлы, выбранные для отправки: имя, размер и кнопка «убрать». */
@Composable
internal fun PendingAttachmentChips(
    attachments: List<LocalAttachment>,
    enabled: Boolean,
    onRemove: (String) -> Unit,
) {
    if (attachments.isEmpty()) return
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        attachments.forEach { attachment ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
                    .padding(start = 10.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val image = isImageAttachment(null, null, attachment.mimeType, attachment.name)
                BunnyIcon(
                    imageVector = if (image) ChatIcons.ImageMono else ChatIcons.FileMono,
                    contentDescription = null,
                    modifier = Modifier.size(BunnyIconSize.Small),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = attachment.name,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = attachmentSizeText(attachment.sizeBytes.takeIf { it >= 0L }),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .bouncyClickable(enabled = enabled, scaleDown = 0.88f) { onRemove(attachment.id) },
                    contentAlignment = Alignment.Center,
                ) {
                    BunnyIcon(
                        imageVector = ChatIcons.CloseMono,
                        contentDescription = stringResource(R.string.attachment_remove),
                        modifier = Modifier.size(BunnyIconSize.Small),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/** Честная строка ожидания, пока файлы загружаются на шлюз. */
@Composable
internal fun AttachmentUploadingRow(modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        TypingDots(dotSize = 5.dp)
        Spacer(Modifier.width(8.dp))
        Text(
            text = stringResource(R.string.attachment_uploading),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
