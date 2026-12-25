package ru.thepirate.bunny.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.Image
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import kotlinx.coroutines.launch
import ru.thepirate.bunny.R
import ru.thepirate.bunny.data.AttachmentFiles
import ru.thepirate.bunny.data.AttachmentTooLargeException
import ru.thepirate.bunny.data.AttachmentUnreadableException
import ru.thepirate.bunny.data.ChatAttachment
import java.io.File

/** Вложения сообщения: картинки с пропорциями, карточки файлов и честные заглушки. */
@Composable
internal fun MessageAttachments(
    attachments: List<ChatAttachment>,
    modifier: Modifier = Modifier,
) {
    if (attachments.isEmpty()) return
    var opened by remember { mutableStateOf<ChatAttachment?>(null) }
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        attachments.forEach { attachment ->
            when {
                !attachment.isAvailable -> AttachmentPlaceholder(
                    attachment = attachment,
                    reason = stringResource(R.string.attachment_unavailable),
                )

                attachment.isImage -> AttachmentImageItem(attachment) { opened = attachment }
                else -> AttachmentFileCard(attachment)
            }
        }
    }
    opened?.let { attachment ->
        AttachmentViewerDialog(attachment = attachment) { opened = null }
    }
}

internal sealed interface AttachmentImageState {
    data object Loading : AttachmentImageState
    data class Ready(val bitmap: ImageBitmap, val width: Int, val height: Int) : AttachmentImageState
    data object Failed : AttachmentImageState
}

/** Картинка вложения: загружается один раз на адрес и размер. */
@Composable
internal fun rememberAttachmentImage(
    url: String?,
    maxDimension: Int = AttachmentFiles.PREVIEW_MAX_DIMENSION,
): AttachmentImageState {
    val context = LocalContext.current
    val state = produceState<AttachmentImageState>(AttachmentImageState.Loading, url, maxDimension) {
        value = AttachmentImageState.Loading
        if (url.isNullOrBlank()) {
            value = AttachmentImageState.Failed
            return@produceState
        }
        val bitmap = runCatching { AttachmentFiles.image(context, url, maxDimension) }.getOrNull()
        value = if (bitmap == null) {
            AttachmentImageState.Failed
        } else {
            AttachmentImageState.Ready(bitmap.asImageBitmap(), bitmap.width, bitmap.height)
        }
    }
    return state.value
}

/** Размер картинки в dp с сохранением пропорций и ограничением по обеим сторонам. */
internal fun attachmentImageSize(
    width: Int,
    height: Int,
    maxWidth: Dp = 280.dp,
    maxHeight: Dp = 360.dp,
): Pair<Dp, Dp> {
    if (width <= 0 || height <= 0) return maxWidth to maxHeight
    val ratio = width.toFloat() / height.toFloat()
    return if (ratio >= 1f) {
        val w = minOf(maxWidth, maxHeight * ratio)
        w to (w / ratio)
    } else {
        val h = minOf(maxHeight, maxWidth / ratio)
        (h * ratio) to h
    }
}

@Composable
private fun AttachmentImageItem(attachment: ChatAttachment, onOpen: () -> Unit) {
    val state = rememberAttachmentImage(attachment.url)
    when (state) {
        AttachmentImageState.Loading -> Box(
            modifier = Modifier
                .size(width = 220.dp, height = 140.dp)
                .clip(RoundedCornerShape(BunnyRadius.Card))
                .background(MaterialTheme.colorScheme.surfaceContainerLow),
            contentAlignment = Alignment.Center,
        ) {
            TypingDots(dotSize = 5.dp)
        }

        is AttachmentImageState.Ready -> {
            val (width, height) = attachmentImageSize(state.width, state.height)
            Image(
                bitmap = state.bitmap,
                contentDescription = attachment.displayName.ifBlank { stringResource(R.string.attachment_image) },
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .size(width = width, height = height)
                    .clip(RoundedCornerShape(BunnyRadius.Card))
                    .bouncyClickable(scaleDown = 0.97f, onClick = onOpen),
            )
        }

        AttachmentImageState.Failed -> AttachmentPlaceholder(
            attachment = attachment,
            reason = stringResource(R.string.attachment_load_failed),
        )
    }
}

private sealed interface FileOpenState {
    data object Idle : FileOpenState
    data object Downloading : FileOpenState
    data class Failed(val message: String) : FileOpenState
}

@Composable
private fun AttachmentFileCard(attachment: ChatAttachment) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var state by remember(attachment.id) { mutableStateOf<FileOpenState>(FileOpenState.Idle) }
    val tooLarge = stringResource(R.string.attachment_too_large)
    val unreadable = stringResource(R.string.error_attachment_unreadable)
    val downloadFailed = stringResource(R.string.attachment_load_failed)
    val noApp = stringResource(R.string.attachment_no_app)
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(BunnyRadius.Card),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = bunnyHairlineBorder(),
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
                    BunnyIcon(
                        imageVector = ChatIcons.File,
                        contentDescription = null,
                        modifier = Modifier.size(BunnyIconSize.Medium),
                    )
                }
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = attachment.displayName,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = attachmentSizeText(attachment.sizeBytes),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.width(8.dp))
                BunnyButton(
                    text = if (state is FileOpenState.Downloading) {
                        stringResource(R.string.attachment_downloading)
                    } else {
                        stringResource(R.string.attachment_open)
                    },
                    onClick = {
                        if (state is FileOpenState.Downloading) return@BunnyButton
                        scope.launch {
                            state = FileOpenState.Downloading
                            state = try {
                                val file = AttachmentFiles.downloadToCache(context, attachment)
                                if (openAttachmentFile(context, file, attachment.mimeType)) {
                                    FileOpenState.Idle
                                } else {
                                    FileOpenState.Failed(noApp)
                                }
                            } catch (e: AttachmentTooLargeException) {
                                FileOpenState.Failed(tooLarge)
                            } catch (e: AttachmentUnreadableException) {
                                FileOpenState.Failed(unreadable)
                            } catch (e: Exception) {
                                FileOpenState.Failed(downloadFailed)
                            }
                        }
                    },
                    primary = false,
                    compact = true,
                    enabled = state !is FileOpenState.Downloading,
                )
            }
            val failure = state as? FileOpenState.Failed
            if (failure != null) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = failure.message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}

@Composable
private fun AttachmentPlaceholder(attachment: ChatAttachment, reason: String) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(BunnyRadius.Card),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = bunnyHairlineBorder(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BunnyIcon(
                imageVector = if (attachment.isImage) ChatIcons.Image else ChatIcons.File,
                contentDescription = null,
                modifier = Modifier.size(BunnyIconSize.Medium),
            )
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = attachment.displayName,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = reason,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
internal fun attachmentSizeText(sizeBytes: Long?): String {
    val size = sizeBytes ?: return stringResource(R.string.attachment_size_unknown)
    return when {
        size < 1024L -> stringResource(R.string.attachment_size_bytes, size.toInt())
        size < 1024L * 1024L -> stringResource(R.string.attachment_size_kb, (size / 1024L).toInt())
        else -> stringResource(R.string.attachment_size_mb, size / (1024L * 1024L))
    }
}

/** Открывает скачанный файл системным просмотрщиком; false, если открывать нечем. */
internal fun openAttachmentFile(context: Context, file: File, mimeType: String): Boolean {
    val uri = FileProvider.getUriForFile(context, context.packageName + ".fileprovider", file)
    val intent = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(uri, mimeType.ifBlank { "*/*" })
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    return try {
        context.startActivity(intent)
        true
    } catch (e: ActivityNotFoundException) {
        false
    }
}
