package ru.thepirate.bunny.ui

import ru.thepirate.bunny.data.CloudModel

private val MODEL_SEPARATORS = Regex("[-_]+")
private val MULTI_SPACES = Regex("\\s+")

private fun humanize(raw: String): String = raw
    .replace(MODEL_SEPARATORS, " ")
    .replace(MULTI_SPACES, " ")
    .trim()
    .replaceFirstChar { it.uppercase() }

/** Человеческое имя модели: из display_name без служебного пути, иначе из model_id. */
fun humanModelName(model: CloudModel): String {
    val fromName = model.displayName.substringAfterLast('/').trim()
    val fromId = model.modelId.substringAfterLast('/').trim()
    val raw = fromName.ifBlank { fromId }
    if (raw.isBlank()) return "Bunny"
    return humanize(raw)
}

/** Подпись варианта модели из каталога: thinking -> Thinking; пустой вариант не подписывается. */
fun humanModelVariant(variant: String?): String? {
    val raw = variant?.trim().orEmpty()
    if (raw.isEmpty() || raw == "none-thinking") return null
    return humanize(raw)
}
