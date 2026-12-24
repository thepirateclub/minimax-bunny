package ru.thepirate.bunny.ui

import ru.thepirate.bunny.data.CloudModel
import ru.thepirate.bunny.data.ModelOrigin

private const val CUSTOM_PROVIDER_PREFIX = "custom_provider:"
private const val UNGROUPED_KEY = "ungrouped"

/**
 * Название группы модели из реальных данных каталога: provider_name, если он пришёл,
 * иначе provider_id без префикса custom_provider: (как в ПК-версии MiniMax Code).
 * Пустая строка означает, что провайдер не указан и модель попадёт в группу «Другие».
 */
fun modelProviderLabel(model: CloudModel): String {
    val explicit = model.providerName?.trim().orEmpty()
    if (explicit.isNotEmpty()) return explicit
    val normalized = model.providerId.trim()
        .removePrefix(CUSTOM_PROVIDER_PREFIX)
        .trim()
    if (normalized.isEmpty()) return ""
    return if (normalized.equals("minimax", ignoreCase = true)) "MiniMax" else normalized
}

/** Секция списка моделей: одна группа провайдера из одного источника каталога. */
data class ModelGroupSection(
    val key: String,
    val title: String,
    val origin: ModelOrigin?,
    val ungrouped: Boolean,
    val models: List<CloudModel>,
)

/**
 * Разбивает список на группы: провайдер + источник (аккаунт или ПК), чтобы одинаковые
 * названия из разных источников стояли в своих группах, а не выглядели дублями. Порядок
 * групп - порядок первого появления в каталоге; модели без провайдера идут в конце.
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
        val providerKey = model.providerId.trim().ifEmpty { "name:" + label }
        val key = model.origin.name + "\u0000" + providerKey
        grouped.getOrPut(key) {
            GroupBuilder(key = key, origin = model.origin, title = label)
        }.add(model)
    }
    val sections = grouped.values.map { it.build() }.toMutableList()
    if (ungrouped.isNotEmpty()) {
        sections.add(
            ModelGroupSection(
                key = UNGROUPED_KEY,
                title = "",
                origin = null,
                ungrouped = true,
                models = ungrouped,
            )
        )
    }
    return sections
}

private class GroupBuilder(
    private val key: String,
    private val origin: ModelOrigin,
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
        origin = origin,
        ungrouped = false,
        models = models.toList(),
    )
}
