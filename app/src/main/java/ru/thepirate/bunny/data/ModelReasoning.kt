package ru.thepirate.bunny.data

import org.json.JSONObject

internal const val THINKING_VARIANT = "thinking"
internal const val NONE_THINKING_VARIANT = "none-thinking"

/** Уровень усилий, который действительно является выбором; "default" - поведение по умолчанию. */
internal fun isRealEffortOption(value: String): Boolean {
    val text = value.trim()
    return text.isNotEmpty() && !text.equals("default", ignoreCase = true)
}

/** У модели есть выбор усилий рассуждения: в ответе ПК пришли уровни кроме "default". */
fun modelHasEffortChoice(model: CloudModel): Boolean =
    model.effortOptions.any { isRealEffortOption(it) }

/** У модели есть выбор без рассуждений и с рассуждениями, если выбор усилий ей не положен. */
fun modelHasThinkingToggle(model: CloudModel): Boolean {
    if (modelHasEffortChoice(model)) return false
    val mode = model.thinkingMode?.trim()?.lowercase()
    if (mode == "forced_on" || mode == "forced_off" || mode == "hidden") return false
    if (mode == "switchable") return true
    val hasOn = model.supportedVariants.any { it == THINKING_VARIANT } || model.variant == THINKING_VARIANT
    val hasOff = model.supportedVariants.any { it.isEmpty() || it == NONE_THINKING_VARIANT } ||
        model.variant == NONE_THINKING_VARIANT || model.variant == ""
    return hasOn && hasOff
}

/** Текущий уровень усилий из ответа ПК; null, если выбора усилий у модели нет. */
fun currentEffort(model: CloudModel): String? {
    if (!modelHasEffortChoice(model)) return null
    model.thinkingEffort?.takeIf { it in model.effortOptions }?.let { return it }
    model.defaultEffort?.takeIf { it in model.effortOptions }?.let { return it }
    return model.effortOptions.firstOrNull { it.equals("default", ignoreCase = true) }
        ?: model.effortOptions.firstOrNull()
}

/** Включены ли рассуждения у записи: из variant, иначе из thinking_config. */
fun currentThinkingOn(model: CloudModel): Boolean? {
    if (modelHasEffortChoice(model)) return true
    val mode = model.thinkingMode?.trim()?.lowercase()
    if (mode == "forced_on") return true
    if (mode == "forced_off" || mode == "hidden") return false
    return when (model.variant) {
        THINKING_VARIANT -> true
        NONE_THINKING_VARIANT, "" -> false
        else -> {
            if (mode == "switchable") model.thinkingDefault == "true"
            else if (model.supportedVariants.contains(THINKING_VARIANT) && !modelHasThinkingToggle(model)) true
            else null
        }
    }
}

/** Есть ли у модели рассуждения вообще: для моделей без рассуждений выбор не показывается. */
fun modelHasReasoning(model: CloudModel): Boolean =
    modelHasEffortChoice(model) || modelHasThinkingToggle(model) || currentThinkingOn(model) == true

/** Выбор уровня усилий у модели; вариант thinking сохраняется, если модель его объявляет. */
fun withEffort(model: CloudModel, effort: String): CloudModel {
    val variant = when {
        model.supportedVariants.contains(THINKING_VARIANT) -> THINKING_VARIANT
        model.thinkingMode?.trim()?.lowercase() == "forced_on" -> THINKING_VARIANT
        model.variant == NONE_THINKING_VARIANT || model.variant == "" -> THINKING_VARIANT
        else -> model.variant
    }
    return model.copy(thinkingEffort = effort, variant = variant)
}

/** Выбор рассуждений без/с рассуждениями для моделей с переключателем: берём вариант из ответа ПК, если он есть. */
fun withThinking(model: CloudModel, on: Boolean): CloudModel {
    val variant = if (on) {
        model.supportedVariants.firstOrNull { it == THINKING_VARIANT } ?: THINKING_VARIANT
    } else {
        model.supportedVariants.firstOrNull { it.isEmpty() || it == NONE_THINKING_VARIANT }
            ?: NONE_THINKING_VARIANT
    }
    return model.copy(variant = variant)
}

/**
 * Тело запроса PUT /remote-control/models/select: только реальные поля выбора.
 * variant передаётся как пришёл; усилие - только когда оно выбрано или пришло с ПК;
 * переключатель рассуждений передаёт reasoning, если состояние известно.
 */
fun modelSelectPayload(model: CloudModel, sessionId: String): JSONObject = JSONObject().apply {
    put("provider_id", model.providerId)
    put("model_id", model.modelId)
    put("session_id", sessionId)
    model.variant?.let { put("variant", it) }
    if (modelHasEffortChoice(model)) {
        model.thinkingEffort?.takeIf { it.isNotBlank() }?.let { effort ->
            put("thinking", JSONObject().put("effort", effort))
        }
    } else if (modelHasThinkingToggle(model)) {
        currentThinkingOn(model)?.let { put("reasoning", it) }
    }
}
