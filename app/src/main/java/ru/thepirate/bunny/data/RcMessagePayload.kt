package ru.thepirate.bunny.data

import org.json.JSONArray
import org.json.JSONObject

/**
 * Тело сообщения в диалог ПК: вложения передаются ключом загруженного объекта,
 * адрес для ПК строит шлюз. Пустой список вложений в тело не попадает.
 */
internal fun rcSendPayload(content: String, attachments: List<RcSendAttachment>): String {
    val payload = JSONObject().apply { put("content", content) }
    if (attachments.isNotEmpty()) {
        val array = JSONArray()
        attachments.forEach { attachment ->
            array.put(
                JSONObject().apply {
                    put("type", attachment.type)
                    put("file_path", attachment.fileName)
                    put("file_name", attachment.fileName)
                    put("mime_type", attachment.mimeType)
                    put("object_key", attachment.objectKey)
                },
            )
        }
        payload.put("attachments", array)
    }
    return payload.toString()
}
