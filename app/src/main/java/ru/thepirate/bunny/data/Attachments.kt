package ru.thepirate.bunny.data

import org.json.JSONObject

/**
 * Вложение сообщения в том виде, в котором его отдаёт шлюз: картинка или файл.
 * Адрес берётся только из ответа шлюза; вложение без адреса показывается заглушкой.
 * У вложения, загруженного на ПК, адреса нет, но есть путь к файлу на компьютере:
 * такой файл телефон читает через шлюз.
 */
data class ChatAttachment(
    val id: String,
    val name: String,
    val mimeType: String,
    val sizeBytes: Long?,
    val url: String?,
    val isImage: Boolean,
    val localPath: String? = null,
) {
    val isAvailable: Boolean get() = !url.isNullOrBlank()

    /** Файл лежит на компьютере: адреса нет, байты читаются через шлюз. */
    val hasLocalFile: Boolean get() = !localPath.isNullOrBlank()

    val displayName: String get() = name.ifBlank { id }
}

private val IMAGE_EXTENSIONS = setOf(
    "png", "jpg", "jpeg", "gif", "webp", "bmp", "heic", "heif", "avif", "svg",
)

private val MIME_BY_EXTENSION = mapOf(
    "png" to "image/png",
    "jpg" to "image/jpeg",
    "jpeg" to "image/jpeg",
    "gif" to "image/gif",
    "webp" to "image/webp",
    "bmp" to "image/bmp",
    "heic" to "image/heic",
    "heif" to "image/heif",
    "avif" to "image/avif",
    "svg" to "image/svg+xml",
    "pdf" to "application/pdf",
    "txt" to "text/plain",
    "md" to "text/markdown",
    "json" to "application/json",
    "csv" to "text/csv",
    "zip" to "application/zip",
    "doc" to "application/msword",
    "docx" to "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
    "xls" to "application/vnd.ms-excel",
    "xlsx" to "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
    "ppt" to "application/vnd.ms-powerpoint",
    "pptx" to "application/vnd.openxmlformats-officedocument.presentationml.presentation",
)

internal const val DEFAULT_ATTACHMENT_MIME = "application/octet-stream"

/** Вложения сообщения из ответа шлюза: массив attachments с полями attachment_type, attachment и file. */
internal fun parseMessageAttachments(item: JSONObject, msgId: String): List<ChatAttachment> {
    val array = item.optJSONArray("attachments") ?: return emptyList()
    val result = ArrayList<ChatAttachment>(array.length())
    for (index in 0 until array.length()) {
        val entry = array.optJSONObject(index) ?: continue
        parseAttachment(entry, "$msgId-$index")?.let { result.add(it) }
    }
    return result
}

internal fun parseAttachment(entry: JSONObject, fallbackId: String): ChatAttachment? {
    val file = entry.obj("file")
    val cloud = entry.obj("cloud")
    val meta = entry.obj("meta")
    val local = entry.obj("local")
    val localPath = firstText(local, "file_path", "filePath", "path")
        ?.takeIf(::isLocalFilePath)
        ?: firstText(file, "file_path", "filePath")?.takeIf(::isLocalFilePath)
        ?: firstText(entry, "file_path", "filePath")?.takeIf(::isLocalFilePath)
    val url = firstUrl(file, "file_url", "fileUrl", "url", "data_url", "dataUrl")
        ?: firstUrl(cloud, "url", "file_url", "data_url", "dataUrl")
        ?: firstUrl(entry, "attachment", "url", "data_url", "dataUrl")
    val objectKey = firstText(file, "object_key", "objectKey")
        ?: firstText(cloud, "object_key", "objectKey")
        ?: firstText(entry, "object_key", "objectKey")
    val name = firstText(file, "file_name", "fileName", "name")
        ?: firstText(meta, "file_name", "fileName", "name")
        ?: firstText(entry, "file_name", "fileName", "name")
        ?: url?.let(::attachmentNameFromUrl)
        ?: objectKey?.substringAfterLast('/')
        ?: ""
    if (name.isBlank() && url.isNullOrBlank()) return null
    val mime = firstText(entry, "mime_type", "mimeType")
        ?: firstText(file, "mime_type", "mimeType")
        ?: firstText(meta, "mime_type", "mimeType")
    val resolvedMime = mime?.takeIf { it.contains('/') } ?: mimeFromName(name)
    val typeNumber = firstNumber(entry, "attachment_type", "attachmentType")
        ?: firstNumber(meta, "attachment_type", "attachmentType")
    val typeText = firstText(entry, "attachment_type", "attachmentType", "type")
        ?: firstText(meta, "attachment_type", "attachmentType", "type")
    val size = firstNumber(entry, "size_bytes", "sizeBytes", "size")
        ?: firstNumber(file, "size_bytes", "sizeBytes", "size")
        ?: firstNumber(meta, "size_bytes", "sizeBytes", "size")
    val id = firstText(entry, "id", "attachment_id", "attachmentId")?.takeIf { it.isNotBlank() }
        ?: "att-$fallbackId"
    return ChatAttachment(
        id = id,
        name = name,
        mimeType = resolvedMime,
        sizeBytes = size?.takeIf { it >= 0L },
        url = url,
        isImage = isImageAttachment(typeNumber, typeText, resolvedMime, name),
        localPath = localPath,
    )
}

/**
 * Путь к файлу на компьютере: диск Windows, сетевая папка или путь от корня.
 * Имена файлов, относительные адреса и ссылки путём не считаются.
 */
internal fun isLocalFilePath(value: String?): Boolean {
    val path = value?.trim() ?: return false
    if (path.isEmpty() || path.length > 1024) return false
    if (path.any { it.code < 0x20 || it.code == 0x7f }) return false
    // Относительный адрес предпросмотра с параметрами и любой адрес со схемой путём не являются.
    if (path.any { it == '?' || it == '#' }) return false
    if (path.contains("://")) return false
    if (path.startsWith("\\\\")) return path.length > 2
    if (WINDOWS_DRIVE.containsMatchIn(path)) return true
    return path.startsWith("/") && path.indexOf('/', 1) > 1
}

private val WINDOWS_DRIVE = Regex("^[A-Za-z]:[\\\\/]")

/** Картинкой считается тип 1, слово image, mime картинки или расширение имени файла. */
internal fun isImageAttachment(
    typeNumber: Long?,
    typeText: String?,
    mimeType: String,
    name: String,
): Boolean {
    if (typeNumber != null && typeNumber == 1L) return true
    if (typeText != null && typeText.equals("image", ignoreCase = true)) return true
    if (mimeType.startsWith("image/")) return true
    return attachmentExtension(name) in IMAGE_EXTENSIONS
}

internal fun attachmentExtension(name: String): String {
    val clean = name.substringBefore('?').substringBefore('#').trim()
    val dot = clean.lastIndexOf('.')
    if (dot < 0 || dot == clean.lastIndex) return ""
    return clean.substring(dot + 1).lowercase()
}

internal fun mimeFromName(name: String): String =
    MIME_BY_EXTENSION[attachmentExtension(name)] ?: DEFAULT_ATTACHMENT_MIME

/** Имя файла из адреса: последний сегмент пути без параметров. */
internal fun attachmentNameFromUrl(url: String): String {
    if (url.startsWith("data:")) return ""
    val withoutQuery = url.substringBefore('?').substringBefore('#').trimEnd('/')
    return withoutQuery.substringAfterLast('/').trim()
}

/** Принимаются только http(s) и data: адреса: всё остальное не является ссылкой на файл. */
internal fun isUsableAttachmentUrl(value: String?): Boolean {
    if (value.isNullOrBlank()) return false
    val lower = value.trim().lowercase()
    return lower.startsWith("https://") || lower.startsWith("http://") || lower.startsWith("data:")
}

private fun firstText(source: JSONObject?, vararg keys: String): String? {
    if (source == null) return null
    for (key in keys) {
        val value = source.str(key)?.trim()
        if (!value.isNullOrEmpty()) return value
    }
    return null
}

private fun firstNumber(source: JSONObject?, vararg keys: String): Long? {
    if (source == null) return null
    for (key in keys) {
        val value = source.long(key)
        if (value != null) return value
    }
    return null
}

private fun firstUrl(source: JSONObject?, vararg keys: String): String? {
    if (source == null) return null
    for (key in keys) {
        val value = source.str(key)?.trim()
        if (isUsableAttachmentUrl(value)) return value
    }
    return null
}
