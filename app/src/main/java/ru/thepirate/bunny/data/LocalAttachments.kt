package ru.thepirate.bunny.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.IOException

/** Прикреплённый с телефона файл: до отправки лежит в выбранном документе. */
data class LocalAttachment(
    val id: String,
    val name: String,
    val mimeType: String,
    val sizeBytes: Long,
    val uri: String,
)

/** Выбранный документ не удалось прочитать: файл удалён, закрыт доступ или его нет на телефоне. */
internal class AttachmentUnreadableException : IOException("attachment_unreadable")

/** Чтение выбранного на телефоне документа: имя, тип и размер берутся из системы. */
internal object LocalAttachments {
    /** Лимиты ПК: 20 МиБ на файл и 50 МиБ на всю отправку. */
    const val MAX_ATTACHMENT_BYTES = 20L * 1024L * 1024L
    const val MAX_TOTAL_BYTES = 50L * 1024L * 1024L

    fun describe(context: Context, uri: Uri): LocalAttachment {
        val resolver = context.contentResolver
        var name = uri.lastPathSegment?.substringAfterLast('/').orEmpty()
        var size = -1L
        resolver.query(
            uri,
            arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
            null,
            null,
            null,
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (nameIndex >= 0 && !cursor.isNull(nameIndex)) name = cursor.getString(nameIndex)
                val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) size = cursor.getLong(sizeIndex)
            }
        }
        val mime = resolver.getType(uri)
            ?.substringBefore(';')
            ?.trim()
            ?.lowercase()
            ?.takeIf { it.contains('/') }
            ?: mimeFromName(name)
        return LocalAttachment(
            id = uri.toString(),
            name = name.ifBlank { "attachment" },
            mimeType = mime,
            sizeBytes = size,
            uri = uri.toString(),
        )
    }

    suspend fun bytes(context: Context, attachment: LocalAttachment): ByteArray =
        withContext(Dispatchers.IO) { readContent(context, attachment.uri, MAX_ATTACHMENT_BYTES) }

    internal fun readContent(context: Context, uri: String, maxBytes: Long): ByteArray {
        val input = try {
            context.contentResolver.openInputStream(Uri.parse(uri))
        } catch (e: Exception) {
            throw AttachmentUnreadableException()
        } ?: throw AttachmentUnreadableException()
        return try {
            input.use { stream ->
                val out = ByteArrayOutputStream()
                val buffer = ByteArray(32 * 1024)
                var total = 0L
                while (true) {
                    val read = stream.read(buffer)
                    if (read < 0) break
                    total += read
                    if (total > maxBytes) throw AttachmentTooLargeException()
                    out.write(buffer, 0, read)
                }
                out.toByteArray()
            }
        } catch (e: AttachmentTooLargeException) {
            throw e
        } catch (e: Exception) {
            throw AttachmentUnreadableException()
        }
    }
}
