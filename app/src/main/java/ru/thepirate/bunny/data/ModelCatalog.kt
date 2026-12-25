package ru.thepirate.bunny.data

import org.json.JSONArray
import org.json.JSONObject

internal fun sameModel(a: CloudModel, b: CloudModel): Boolean =
    a.providerId == b.providerId && a.modelId == b.modelId

/** Сохранённая модель в списке: сначала запись с тем же variant и усилием, затем с тем же variant, затем любая с тем же provider и model. */
private fun findStored(stored: CloudModel?, models: List<CloudModel>): CloudModel? {
    if (stored == null) return null
    return models.firstOrNull {
        sameModel(it, stored) && it.variant == stored.variant && it.thinkingEffort == stored.thinkingEffort
    }
        ?: models.firstOrNull { sameModel(it, stored) && it.variant == stored.variant }
        ?: models.firstOrNull { sameModel(it, stored) }
}

/** Модель ПК нельзя молча подменить моделью облака в чате без ПК. */
internal fun cloudChatBlockedModel(model: CloudModel?): CloudModel? =
    model?.takeIf { it.origin == ModelOrigin.PC }

/**
 * Разбор ответа ПК GET /remote-control/models: массив models из model_provider.ModelInfo.
 * Читаются только реальные поля ответа: provider_id, model_id, display_name, selected, variant,
 * supported_variants, thinking_config, provider_name, effort_options, default_effort и thinking.effort.
 * Отключённые записи (enabled = false) пропускаются, порядок ответа сохраняется.
 */
internal fun parsePcModelList(body: JSONObject): List<CloudModel> {
    val raw = modelArray(body)
    val result = ArrayList<CloudModel>(raw.length())
    for (index in 0 until raw.length()) {
        val item = raw.optJSONObject(index) ?: continue
        if (item.opt("enabled") == false) continue
        val modelId = (item.str("model_id") ?: item.str("modelId"))?.trim().orEmpty()
        val providerId = (item.str("provider_id") ?: item.str("providerId"))?.trim().orEmpty()
        if (providerId.isEmpty() || modelId.isEmpty()) continue
        val displayName = (item.str("display_name") ?: item.str("displayName"))
            ?.trim()
            .orEmpty()
            .ifEmpty { modelId }
        val variant = when {
            !item.has("variant") || item.isNull("variant") -> null
            else -> item.str("variant")?.trim()
        }
        val providerName = (item.str("provider_name") ?: item.str("providerName"))
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
        val thinking = item.obj("thinking_config") ?: item.obj("thinkingConfig")
        val thinkingMode = thinking?.str("mode")?.trim()?.takeIf { it.isNotEmpty() }
        val thinkingDefault = (thinking?.str("default_value") ?: thinking?.str("defaultValue"))?.trim()
        val currentThinking = item.obj("thinking")
        result.add(
            CloudModel(
                providerId = providerId,
                modelId = modelId,
                displayName = displayName,
                selected = item.opt("selected") == true,
                variant = variant,
                origin = ModelOrigin.PC,
                providerName = providerName,
                supportedVariants = rawVariantList(item, "supported_variants", "supportedVariants"),
                thinkingMode = thinkingMode,
                thinkingDefault = thinkingDefault,
                effortOptions = stringList(item, "effort_options", "effortOptions"),
                defaultEffort = (item.str("default_effort") ?: item.str("defaultEffort"))?.trim()?.takeIf { it.isNotEmpty() },
                thinkingEffort = currentThinking?.str("effort")?.trim()?.takeIf { it.isNotEmpty() },
            )
        )
    }
    return result
}

private fun modelArray(body: JSONObject): JSONArray {
    if (!body.has("models") || body.isNull("models")) return JSONArray()
    return body.optJSONArray("models") ?: throw InvalidResponseException()
}

private fun rawVariantList(item: JSONObject, vararg keys: String): List<String> {
    val raw = arrayValue(item, keys) ?: return emptyList()
    val result = ArrayList<String>(raw.length())
    for (index in 0 until raw.length()) {
        val value = raw.opt(index)
        if (value is String) result.add(value.trim())
    }
    return result
}

private fun stringList(item: JSONObject, vararg keys: String): List<String> {
    val raw = arrayValue(item, keys) ?: return emptyList()
    val result = ArrayList<String>(raw.length())
    for (index in 0 until raw.length()) {
        val value = raw.opt(index)
        val text = when (value) {
            is String -> value.trim()
            is Number -> value.toString()
            else -> null
        }
        if (!text.isNullOrEmpty()) result.add(text)
    }
    return result
}

private fun arrayValue(item: JSONObject, keys: Array<out String>): JSONArray? {
    for (key in keys) {
        val value = item.opt(key)
        if (value is JSONArray) return value
    }
    return null
}

/** Выбор ПК: запись каталога ПК, отмеченная выбранной для главного диалога. */
internal fun pcSelection(models: List<CloudModel>): CloudModel? =
    models.firstOrNull { it.selected }

/**
 * Выбор модели Bunny для assistant по списку только с ПК. Когда список ПК загружен, истина на ПК:
 * выбранная запись каталога ПК, иначе сохранённая модель из списка, иначе первая запись.
 * Когда список ПК не загружен, сохраняется только ранее выбранная модель ПК, другой список не подставляется.
 */
internal fun resolveAssistantSelection(
    stored: CloudModel?,
    models: List<CloudModel>,
    pcAvailable: Boolean,
): CloudModel? {
    if (!pcAvailable) return stored?.takeIf { it.origin == ModelOrigin.PC }
    pcSelection(models)?.let { return it }
    findStored(stored, models)?.let { return it }
    return models.firstOrNull() ?: stored?.takeIf { it.origin == ModelOrigin.PC }
}

/**
 * Выбор модели задач: только сохранённая модель, если она пришла с ПК и есть в списке ПК
 * (или ПК временно недоступен). Модель главного диалога за модель задач не выдаётся.
 */
internal fun resolveTaskSelection(
    stored: CloudModel?,
    models: List<CloudModel>,
    pcAvailable: Boolean,
): CloudModel? {
    if (!pcAvailable) return stored?.takeIf { it.origin == ModelOrigin.PC }
    return findStored(stored, models)
}
