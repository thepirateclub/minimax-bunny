package ru.thepirate.bunny.ui

import ru.thepirate.bunny.data.CloudModel

/** Имя модели ровно как в ответе ПК: display_name, иначе model_id, без переименований. */
fun modelDisplayName(model: CloudModel): String {
    val name = model.displayName.trim()
    if (name.isNotEmpty()) return name
    val id = model.modelId.trim()
    return id.ifEmpty { "Bunny" }
}
