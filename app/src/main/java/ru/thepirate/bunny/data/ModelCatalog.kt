package ru.thepirate.bunny.data

import org.json.JSONArray
import org.json.JSONObject

internal fun sameModel(a: CloudModel, b: CloudModel): Boolean =
    a.providerId == b.providerId && a.modelId == b.modelId

/** Модель ПК нельзя молча подменить моделью облака в чате без ПК. */
internal fun cloudChatBlockedModel(model: CloudModel?): CloudModel? =
    model?.takeIf { it.origin == ModelOrigin.PC }

/** Разбор массива models из облачного config и из /remote-control/models. */
internal fun parseModelList(body: JSONObject, origin: ModelOrigin): List<CloudModel> {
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
        val variant = item.str("variant")
            ?.trim()
            ?.takeIf { it.isNotEmpty() && it != "none-thinking" }
        result.add(
            CloudModel(
                providerId = providerId,
                modelId = modelId,
                displayName = displayName,
                selected = item.opt("selected") == true,
                variant = variant,
                origin = origin,
                fromPcCatalog = origin == ModelOrigin.PC,
            )
        )
    }
    return result
}

private fun modelArray(body: JSONObject): JSONArray {
    if (!body.has("models") || body.isNull("models")) return JSONArray()
    return body.optJSONArray("models") ?: throw InvalidResponseException()
}

/**
 * Модели аккаунта идут первыми. При совпадении provider/model запись аккаунта
 * получает истину каталога ПК: selected и variant записи ПК, включая null.
 */
internal fun mergeModelLists(account: List<CloudModel>, pc: List<CloudModel>): List<CloudModel> {
    val merged = LinkedHashMap<String, CloudModel>()
    for (model in account) merged[modelKey(model)] = model
    for (model in pc) {
        val pcModel = model.copy(fromPcCatalog = true)
        val key = modelKey(pcModel)
        val current = merged[key]
        merged[key] = if (current == null) {
            pcModel
        } else {
            current.copy(
                selected = pcModel.selected,
                variant = pcModel.variant,
                fromPcCatalog = true,
            )
        }
    }
    return merged.values.toList()
}

private fun modelKey(model: CloudModel): String = model.providerId + "\u0000" + model.modelId

internal data class ModelCatalogResult(
    val models: List<CloudModel>,
    val pcLoaded: Boolean,
    val pcError: Exception? = null,
)

internal sealed interface ModelSelectionPlan {
    data object Local : ModelSelectionPlan
    data object PcChatUnavailable : ModelSelectionPlan
    data class PcSession(val sessionId: String) : ModelSelectionPlan
}

/** Куда применить выбор модели: локально, в сессию главного диалога ПК или отклонить. */
internal fun planModelSelection(
    target: ModelTarget,
    model: CloudModel,
    pcMainDialogId: String?,
): ModelSelectionPlan {
    if (target != ModelTarget.ASSISTANT) return ModelSelectionPlan.Local
    if (pcMainDialogId != null) return ModelSelectionPlan.PcSession(pcMainDialogId)
    return if (model.origin == ModelOrigin.PC) {
        ModelSelectionPlan.PcChatUnavailable
    } else {
        ModelSelectionPlan.Local
    }
}

/** Выбор модели Bunny для assistant: при активном главном диалоге ПК истина на ПК. */
internal fun resolveAssistantSelection(
    stored: CloudModel?,
    models: List<CloudModel>,
    pcMainActive: Boolean,
    pcAvailable: Boolean,
): CloudModel? {
    val found = stored?.let { saved -> models.firstOrNull { sameModel(it, saved) } }
    if (pcMainActive) {
        if (pcAvailable) {
            models.firstOrNull { it.fromPcCatalog && it.selected }?.let { return it }
            found?.let { return it }
            return models.firstOrNull { it.origin == ModelOrigin.ACCOUNT }
                ?: models.firstOrNull()
                ?: stored
        }
        if (stored?.origin == ModelOrigin.PC) return stored
        found?.let { return it }
        return models.firstOrNull { it.origin == ModelOrigin.ACCOUNT } ?: models.firstOrNull() ?: stored
    }
    if (stored?.origin == ModelOrigin.ACCOUNT) found?.let { return it }
    return models.firstOrNull { !it.fromPcCatalog && it.origin == ModelOrigin.ACCOUNT && it.selected }
        ?: models.firstOrNull { it.origin == ModelOrigin.ACCOUNT }
        ?: models.firstOrNull()
        ?: stored
}

/** Выбор модели для задач: модель ПК сохраняется, пока ПК временно недоступен. */
internal fun resolveTaskSelection(
    stored: CloudModel?,
    models: List<CloudModel>,
    fallback: CloudModel?,
    pcAvailable: Boolean,
): CloudModel? {
    val found = stored?.let { saved -> models.firstOrNull { sameModel(it, saved) } }
    if (found != null) return found
    if (stored?.origin == ModelOrigin.PC && !pcAvailable) return stored
    return models.firstOrNull { it.selected } ?: fallback ?: models.firstOrNull() ?: stored
}
