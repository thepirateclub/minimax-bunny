package ru.thepirate.bunny.data

import org.json.JSONObject
import java.util.Base64

/** Папка и имя файла для чтения через шлюз: шлюз требует непустую папку. */
internal data class RcFileRef(val workspace: String, val name: String)

/** Путь файла на компьютере делится на папку и имя; чужой адрес или имя без папки не читаются. */
internal fun rcFileRef(path: String): RcFileRef? {
    val trimmed = path.trim()
    if (!isLocalFilePath(trimmed)) return null
    val cut = trimmed.lastIndexOfAny(charArrayOf('/', '\\'))
    if (cut <= 0) return null
    val workspace = trimmed.substring(0, cut)
    val name = trimmed.substring(cut + 1)
    if (workspace.isBlank() || name.isBlank() || name == "." || name == "..") return null
    // Файл в корне диска не читается: папки у такого пути нет.
    if (workspace.length == 2 && workspace[1] == ':') return null
    return RcFileRef(workspace, name)
}

/**
 * Байты файла из ответа шлюза: текст отдаётся как есть, двоичный файл приходит в base64.
 * Пустой ответ означает, что файла на компьютере нет.
 */
internal fun parseRcFileContent(body: JSONObject, maxBytes: Long): ByteArray? {
    val base = body.obj("base_resp")
    if ((base?.int("status_code") ?: 0) != 0) return null
    val content = body.str("content") ?: return null
    val raw = when (body.str("type")?.trim()?.lowercase()) {
        "binary" -> runCatching { Base64.getMimeDecoder().decode(content) }.getOrNull() ?: return null
        "text" -> content.toByteArray(Charsets.UTF_8)
        else -> return null
    }
    if (raw.isEmpty()) return null
    if (raw.size.toLong() > maxBytes) throw AttachmentTooLargeException()
    return raw
}
