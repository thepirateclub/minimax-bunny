package ru.thepirate.bunny.data

import android.content.Context

/** Прикреплённый с телефона файл в виде вложения сообщения: адрес - документ на телефоне. */
internal fun LocalAttachment.toChatAttachment(): ChatAttachment = ChatAttachment(
    id = id,
    name = name,
    mimeType = mimeType,
    sizeBytes = sizeBytes.takeIf { it >= 0L },
    url = uri,
    isImage = isImageAttachment(null, null, mimeType, name),
)

/** Вложение сообщения, которое можно отправить снова: подходит только документ телефона. */
internal fun localAttachmentFromMessage(attachment: ChatAttachment): LocalAttachment? {
    val uri = attachment.url?.takeIf { it.startsWith("content://") } ?: return null
    return LocalAttachment(
        id = attachment.id,
        name = attachment.name,
        mimeType = attachment.mimeType,
        sizeBytes = attachment.sizeBytes ?: -1L,
        uri = uri,
    )
}

/** Добавление файла к отправке: дубликат пропускается, превышение лимитов ПК даёт понятную причину. */
internal fun ConversationState.withAddedAttachment(attachment: LocalAttachment): ConversationState {
    if (sending) return this
    if (pendingAttachments.any { it.id == attachment.id }) return copy(attachmentError = null)
    val size = attachment.sizeBytes.coerceAtLeast(0L)
    if (size > LocalAttachments.MAX_ATTACHMENT_BYTES) {
        return copy(attachmentError = UiError.AttachmentTooLarge)
    }
    val total = pendingAttachments.sumOf { it.sizeBytes.coerceAtLeast(0L) } + size
    if (total > LocalAttachments.MAX_TOTAL_BYTES) {
        return copy(attachmentError = UiError.AttachmentTotalTooLarge)
    }
    return copy(pendingAttachments = pendingAttachments + attachment, attachmentError = null)
}

/** Убирает файл из отправки и снимает причину отказа. */
internal fun ConversationState.withoutAttachment(id: String): ConversationState = copy(
    pendingAttachments = pendingAttachments.filterNot { it.id == id },
    attachmentError = null,
)

/**
 * Загрузка файлов на шлюз и сборка вложений в том виде, в котором их ждёт диалог ПК:
 * тип, имя, mime и ключ загруженного объекта.
 */
internal suspend fun uploadRcAttachments(
    context: Context,
    uploader: RcAttachmentUploader,
    token: String,
    attachments: List<LocalAttachment>,
): List<RcSendAttachment> = attachments.map { local ->
    val bytes = LocalAttachments.bytes(context, local)
    val objectKey = uploader.upload(token, local.name, local.mimeType, bytes)
    RcSendAttachment(
        type = if (isImageAttachment(null, null, local.mimeType, local.name)) "image" else "file",
        fileName = local.name,
        mimeType = local.mimeType,
        objectKey = objectKey,
    )
}
