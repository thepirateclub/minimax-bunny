package ru.thepirate.bunny.ui

import ru.thepirate.bunny.data.CloudModel

private val MODEL_SEPARATORS = Regex("[-_]+")
private val MULTI_SPACES = Regex("\\s+")

/** Человеческое имя модели: без provider_id, служебного пути и лишних разделителей. */
fun humanModelName(model: CloudModel): String {
    val fromId = model.modelId.substringAfterLast('/').trim()
    val raw = fromId.ifBlank { model.displayName.substringAfterLast('/').trim() }
    if (raw.isBlank()) return "Bunny"
    return raw.replace(MODEL_SEPARATORS, " ")
        .replace(MULTI_SPACES, " ")
        .trim()
        .replaceFirstChar { it.uppercase() }
}
