package ru.thepirate.bunny.ui

import ru.thepirate.bunny.data.CloudModel

private val MODEL_SEPARATORS = Regex("[-_]+")
private val MULTI_SPACES = Regex("\\s+")

/** Человеческое имя модели: из display_name без служебного пути, иначе из model_id. */
fun humanModelName(model: CloudModel): String {
    val fromName = model.displayName.substringAfterLast('/').trim()
    val fromId = model.modelId.substringAfterLast('/').trim()
    val raw = fromName.ifBlank { fromId }
    if (raw.isBlank()) return "Bunny"
    return raw.replace(MODEL_SEPARATORS, " ")
        .replace(MULTI_SPACES, " ")
        .trim()
        .replaceFirstChar { it.uppercase() }
}
