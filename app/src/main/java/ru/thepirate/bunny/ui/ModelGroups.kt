package ru.thepirate.bunny.ui

import ru.thepirate.bunny.data.CloudModel

private const val UNGROUPED_KEY = "ungrouped"

/**
 * Название группы модели из реальных данных ПК: provider_name, если он пришёл,
 * иначе provider_id как есть. Пустая строка означает, что провайдер не указан.
 */
fun modelProviderLabel(model: CloudModel): String {
    val explicit = model.providerName?.trim().orEmpty()
    if (explicit.isNotEmpty()) return explicit
    return model.providerId.trim()
}

/** Секция списка моделей: одна группа провайдера из ответа ПК. */
data class ModelGroupSection(
    val key: String,
    val title: String,
    val ungrouped: Boolean,
    val models: List<CloudModel>,
)

/**
 * Разбивает список на группы по провайдеру ПК. Порядок групп - порядок первого появления
 * в ответе; модели внутри группы идут как пришли. Модели без провайдера идут в конце.
 */
fun groupModelsForDisplay(models: List<CloudModel>): List<ModelGroupSection> {
    val grouped = LinkedHashMap<String, GroupBuilder>()
    val ungrouped = ArrayList<CloudModel>()
    for (model in models) {
        val label = modelProviderLabel(model)
        if (label.isEmpty()) {
            ungrouped.add(model)
            continue
        }
        val key = model.providerId.trim().ifEmpty { "name:" + label }
        grouped.getOrPut(key) { GroupBuilder(key, label) }.add(model)
    }
    val sections = grouped.values.map { it.build() }.toMutableList()
    if (ungrouped.isNotEmpty()) {
        sections.add(
            ModelGroupSection(
                key = UNGROUPED_KEY,
                title = "",
                ungrouped = true,
                models = ungrouped,
            )
        )
    }
    return sections
}

private class GroupBuilder(
    private val key: String,
    private var title: String,
) {
    private val models = ArrayList<CloudModel>()
    private var hasExplicitTitle = false

    fun add(model: CloudModel) {
        val explicit = model.providerName?.trim().orEmpty()
        if (!hasExplicitTitle && explicit.isNotEmpty()) {
            title = explicit
            hasExplicitTitle = true
        }
        models.add(model)
    }

    fun build(): ModelGroupSection = ModelGroupSection(
        key = key,
        title = title,
        ungrouped = false,
        models = models.toList(),
    )
}
