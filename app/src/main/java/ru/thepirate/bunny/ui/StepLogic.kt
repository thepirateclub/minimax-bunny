package ru.thepirate.bunny.ui

import org.json.JSONObject
import ru.thepirate.bunny.R
import ru.thepirate.bunny.data.ChatToolCall

internal fun stepFor(call: ChatToolCall, defaultStatus: ActivityStatus): ActivityStep? {
    // строка шага: вид, статус и реальная подробность из вызова инструмента
    val name = call.name.trim()
    if (name.isEmpty()) return null
    val kind = classifyTool(name)
    val status = statusOf(call.status, defaultStatus)
    val args = parseArgs(call.args)
    val descriptionRes = descriptionResFor(args?.let { descriptionOf(it) }, kind, status)
    val file = if (kind == StepKind.READ || kind == StepKind.EDIT) {
        if (name.lowercase() in SEARCH_TOOLS) null else fileDetail(args)
    } else {
        null
    }
    val detailText = cleanStepDetail(call.result)
    if (file != null) return ActivityStep(kind, file, status, id = call.id, detailText = detailText)
    if (kind != StepKind.ANSWER && descriptionRes != 0) {
        return ActivityStep(kind, detail = null, status = status, descriptionRes = descriptionRes, id = call.id, detailText = detailText)
    }
    return ActivityStep(kind, null, status, id = call.id, detailText = detailText)
}

private fun statusOf(raw: String?, default: ActivityStatus): ActivityStatus {
    return when (raw?.trim()?.lowercase()) {
        "pending" -> ActivityStatus.PENDING
        "running" -> ActivityStatus.RUNNING
        "done", "finished", "completed" -> ActivityStatus.DONE
        "error", "failed" -> ActivityStatus.FAILED
        else -> default
    }
}

private fun classifyTool(name: String): StepKind {
    val tool = name.trim().lowercase()
    if (tool.isEmpty()) return StepKind.OTHER
    if (tool == "send_to_user") return StepKind.ANSWER
    if (tool == "bunny_task_space_context_read") return StepKind.CONTEXT
    if (tool == "bunny_task_space_context_write") return StepKind.NOTE
    if (tool in FILE_EDIT_TOOLS) return StepKind.EDIT
    if (tool in FILE_TOOLS || tool.startsWith("canvas_read")) return StepKind.READ
    if (tool in COMMAND_TOOLS) return StepKind.COMMAND
    if (tool in WEB_TOOLS) return StepKind.WEB
    if (tool in AGENT_TOOLS) return StepKind.AGENT
    if (tool in SKILL_TOOLS) return StepKind.SKILL
    if (tool in PLAN_TOOLS) return StepKind.PLAN
    if (tool.startsWith("bunny_") || tool.startsWith("assignment") || tool.startsWith("space_")) {
        return StepKind.OTHER
    }
    if (tool.startsWith("read") || tool.endsWith("_read")) return StepKind.READ
    if (tool.startsWith("edit") || tool.startsWith("write") || tool.contains("replace")) {
        return StepKind.EDIT
    }
    if (tool.startsWith("bash") || tool.startsWith("shell") || tool.contains("command")) {
        return StepKind.COMMAND
    }
    if (tool.contains("web") || tool.contains("fetch")) return StepKind.WEB
    if (tool.contains("skill")) return StepKind.SKILL
    if (tool.contains("todo") || tool.contains("plan")) return StepKind.PLAN
    return StepKind.OTHER
}

private fun parseArgs(raw: String?): JSONObject? {
    if (raw.isNullOrBlank() || raw.length > 200_000) return null
    return try {
        JSONObject(raw)
    } catch (e: Exception) {
        null
    }
}

private fun descriptionOf(json: JSONObject): String? {
    for (key in DESCRIPTION_KEYS) {
        val value = json.opt(key) as? String
        if (!value.isNullOrBlank()) return value
    }
    return null
}

/**
 * Системное описание шага из аргументов инструмента переводится в ресурс выбранного
 * языка по его смыслу (вид действия + ключевые слова фразы). Сырой текст с сервера
 * никогда не показывается: известная фраза получает точный перевод, неизвестная
 * уходит в общую локализованную подпись шага по его виду. Похожее на код, путь
 * или служебное имя отбрасывается как раньше, но теперь в обоих языках.
 */
internal fun descriptionResFor(raw: String?, kind: StepKind, status: ActivityStatus): Int {
    val text = cleanDescriptionText(raw) ?: return 0
    return sirenDescriptionRes(text, kind, status)
}

/** Время подписи по статусу шага: PENDING/RUNNING идут, DONE/FAILED завершены. */
internal fun descriptionFinished(status: ActivityStatus): Boolean =
    status == ActivityStatus.DONE || status == ActivityStatus.FAILED

/** Очистка системной фразы агента: без кода, путей, ссылок и служебных идентификаторов. */
internal fun cleanDescriptionText(raw: String?): String? {
    if (raw.isNullOrBlank()) return null
    var text = raw.trim().replace(Regex("\\s+"), " ")
    if (text.length < 3) return null
    val cyrillic = text.count { it in 'А'..'я' || it == 'Ё' || it == 'ё' }
    val latin = text.count { it in 'A'..'Z' || it in 'a'..'z' }
    if (cyrillic < 2 && latin < 3) return null
    val lower = text.lowercase()
    if (lower.contains("bunny_") || lower.contains("assignment_") || lower.contains("space_")) return null
    if (lower.contains("http") || lower.contains("mvs_") || lower.contains("tools.")) return null
    if (lower.contains("const ") || lower.contains("await ") || lower.contains("return ")) return null
    if (lower.contains("function ") || lower.contains("import ")) return null
    if (text.contains('\\') || text.contains('/')) return null
    if (CODE_LIKE.containsMatchIn(text) || LONG_ID.containsMatchIn(text)) return null
    if (text.length > 72) text = text.take(70).trimEnd() + "…"
    return text
}

/**
 * Ресурс локализованной подписи шага по смыслу системной фразы и её времени.
 * Точные известные фразы словаря дают пару present/done своего вида шага;
 * неизвестная фраза уходит в общий fallback того же вида и времени.
 * Ресурсы с плейсхолдерами (%1\$s) никогда не возвращаются без аргументов.
 */
internal fun sirenDescriptionRes(text: String, kind: StepKind, status: ActivityStatus): Int {
    val finished = descriptionFinished(status)
    val normalized = text.trim().trimEnd('.', '!').lowercase()
    val donePhrases = SystemDescriptionDonePhrases[normalized]
    val presentPhrases = SystemDescriptionPresentPhrases[normalized]
    return when {
        finished && donePhrases != null -> donePhrases
        !finished && presentPhrases != null -> presentPhrases
        finished && presentPhrases != null -> kind.doneRes
        !finished && donePhrases != null -> kind.presentRes
        finished -> kind.doneRes
        else -> kind.presentRes
    }
}

/**
 * Точные системные фразы шагов в прошедшем времени: исходная фраза (ru и en)
 * -> done-ресурс вида шага. Фразы используются только как ключи сопоставления
 * и никогда не выводятся на экран.
 */
private val SystemDescriptionDonePhrases: Map<String, Int> = buildMap {
    fun put(res: Int, vararg phrases: String) {
        phrases.forEach { put(it.trim().lowercase(), res) }
    }
    put(R.string.step_read_done, "Посмотрел файлы", "Looked through files")
    put(R.string.step_edit_done, "Внёс правки", "Made changes")
    put(R.string.step_command_done, "Выполнил команду", "Ran a command")
    put(R.string.step_web_done, "Посмотрел в интернете", "Looked online")
    put(R.string.step_agent_done, "Обратился к помощнику", "Consulted the assistant")
    put(R.string.step_skill_done, "Открыл инструкцию", "Opened instructions")
    put(R.string.step_plan_done, "Составил план", "Made a plan")
    put(R.string.step_context_done, "Уточнил детали задачи", "Clarified task details")
    put(R.string.step_note_done, "Записал заметку по задаче", "Saved a note about the task")
    put(R.string.step_answer_done, "Отправил ответ", "Sent the answer")
    put(R.string.step_thought_done, "Подумал над задачей", "Thought about the task")
}

/**
 * Точные системные фразы шагов в настоящем времени: исходная фраза (ru и en)
 * -> present-ресурс вида шага. Фразы используются только как ключи сопоставления
 * и никогда не выводятся на экран.
 */
private val SystemDescriptionPresentPhrases: Map<String, Int> = buildMap {
    fun put(res: Int, vararg phrases: String) {
        phrases.forEach { put(it.trim().lowercase(), res) }
    }
    put(R.string.step_read_present, "Смотрю файлы", "Looking through files")
    put(R.string.step_edit_present, "Вношу правки", "Making changes")
    put(R.string.step_command_present, "Запускаю команду", "Running a command")
    put(R.string.step_web_present, "Смотрю в интернете", "Looking online")
    put(R.string.step_agent_present, "Советуюсь с помощником", "Consulting the assistant")
    put(R.string.step_skill_present, "Открываю инструкцию", "Opening instructions")
    put(R.string.step_plan_present, "Составляю план", "Making a plan")
    put(R.string.step_context_present, "Уточняю детали задачи", "Clarifying task details")
    put(R.string.step_note_present, "Записываю заметку по задаче", "Saving a note about the task")
    put(R.string.step_answer_present, "Отправляю ответ", "Sending the answer")
    put(R.string.step_thought_present, "Думаю над задачей…", "Thinking about the task…")
}

/** Реально доступная подробность шага для раскрытия: результат инструмента или текст размышлений без служебных ID и разметки. */
fun cleanStepDetail(raw: String?): String? {
    if (raw.isNullOrBlank() || raw.trim().equals("null", ignoreCase = true)) return null
    var text = displayMessageText(raw).trim()
    if (text.isEmpty() || text.equals("null", ignoreCase = true)) return null
    text = LONG_ID_FRAGMENT.replace(text, " ").replace(MULTI_LINE_SPACE, " ").trim()
    if (text.isEmpty() || text.equals("null", ignoreCase = true)) return null
    if (text.length > 2000) text = text.take(2000).trimEnd() + "…"
    return text.takeIf { it.isNotBlank() }
}

/** Отдельные строки подробностей: результат или размышления; пустой список значит честное отсутствие. */
fun stepDetailLines(step: ActivityStep): List<String> {
    val text = step.detailText?.trim().orEmpty()
    if (text.isEmpty()) return emptyList()
    return text.lines().map { it.trim() }.filter { it.isNotEmpty() }
}

private fun fileDetail(json: JSONObject?): String? {
    if (json == null) return null
    for (key in FILE_PATH_KEYS) {
        val value = json.opt(key) as? String ?: continue
        shortFileName(value)?.let { return it }
    }
    return null
}

private fun shortFileName(raw: String): String? {
    val cleaned = raw.trim().trim('"', '\'')
    if (cleaned.isBlank()) return null
    if (cleaned.endsWith("/") || cleaned.endsWith("\\")) return null
    val name = cleaned.substringAfterLast('\\').substringAfterLast('/')
    if (name.isBlank() || name == "." || name == "..") return null
    if (!name.contains('.')) return null
    if (name.length > 48) return null
    if (name.any { it in "{}[]`;<>" }) return null
    if (LONG_ID.containsMatchIn(name)) return null
    return name
}
