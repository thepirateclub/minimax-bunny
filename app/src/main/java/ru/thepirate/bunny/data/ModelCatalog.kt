package ru.thepirate.bunny.data

import kotlinx.coroutines.CancellationException
import org.json.JSONArray
import org.json.JSONObject

internal fun sameModel(a: CloudModel, b: CloudModel): Boolean =
    a.providerId == b.providerId && a.modelId == b.modelId

/** Разбор массива models из облачного config и из /remote-control/models. */
internal fun parseModelList(body: JSONObject, origin: ModelOrigin): List<CloudModel> {
    val raw = modelArray(body)
    val result = ArrayList<CloudModel>(raw.length())
    for (index in 0 until raw.length()) {
        val item = raw.optJSONObject(index) ?: continue
        if (item.opt("enabled") == false) continue
        val providerId = (item.str("provider_id") ?: item.str("providerId"))?.trim().orEmpty()
        val modelId = (item.str("model_id") ?: item.str("modelId"))?.trim().orEmpty()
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
            )
        )
    }
    return result
}

private fun modelArray(body: JSONObject): JSONArray {
    if (!body.has("models") || body.isNull("models")) return JSONArray()
    return body.optJSONArray("models") ?: throw InvalidResponseException()
}

/** Модели аккаунта идут первыми; модели ПК добавляются, если такой provider/model ещё нет. */
internal fun mergeModelLists(account: List<CloudModel>, pc: List<CloudModel>): List<CloudModel> {
    val merged = ArrayList<CloudModel>(account.size + pc.size)
    val seen = LinkedHashSet<String>()
    for (model in account) {
        if (seen.add(modelKey(model))) merged.add(model)
    }
    for (model in pc) {
        if (seen.add(modelKey(model))) merged.add(model)
    }
    return merged
}

private fun modelKey(model: CloudModel): String = model.providerId + "\u0000" + model.modelId

internal data class ModelCatalogResult(
    val models: List<CloudModel>,
    val pcLoaded: Boolean,
    val pcError: Exception? = null,
)

/** Источник моделей ПК: находит привязку телефона и запрашивает каталог моделей. */
internal class PcModelSource(
    private val deviceId: () -> String,
    private val bindings: suspend (String, String) -> List<RcDeviceBinding>,
    private val models: suspend (String, String, Long) -> List<CloudModel>,
) {
    suspend fun load(accessToken: String): List<CloudModel> {
        val device = deviceId()
        val found = bindings(accessToken, device)
        val binding = found.firstOrNull { it.online == true } ?: found.firstOrNull()
            ?: return emptyList()
        return models(accessToken, device, binding.bindingId)
    }
}

/**
 * Загрузка каталога моделей из двух источников: облачного config аккаунта и
 * каталога моделей привязанного ПК (включая кастомные провайдеры).
 * Ошибка облака пробрасывается, недоступность ПК не скрывает модели аккаунта.
 */
internal class ModelCatalogLoader(
    private val cloudSource: suspend (String) -> List<CloudModel>,
    private val pcSource: suspend (String) -> List<CloudModel>,
) {
    suspend fun load(accessToken: String): ModelCatalogResult {
        val account = cloudSource(accessToken)
        val pc = try {
            pcSource(accessToken)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return ModelCatalogResult(account, pcLoaded = false, pcError = e)
        }
        return ModelCatalogResult(mergeModelLists(account, pc), pcLoaded = true)
    }
}

/** Выбор сохранённой модели; модель ПК не теряется, пока ПК временно недоступен. */
internal fun resolveModelSelection(
    stored: CloudModel?,
    models: List<CloudModel>,
    fallback: CloudModel? = null,
    pcAvailable: Boolean = true,
): CloudModel? {
    val found = stored?.let { saved -> models.firstOrNull { sameModel(it, saved) } }
    if (found == null && stored != null && stored.origin == ModelOrigin.PC && !pcAvailable) {
        return stored
    }
    return found ?: models.firstOrNull { it.selected } ?: fallback ?: models.firstOrNull() ?: stored
}
