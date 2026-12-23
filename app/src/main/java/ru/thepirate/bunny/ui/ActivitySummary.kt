package ru.thepirate.bunny.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.json.JSONObject
import ru.thepirate.bunny.R
import ru.thepirate.bunny.data.ChatMessage
import ru.thepirate.bunny.data.ChatToolCall

/** Сколько последних шагов показывать, чтобы не перегружать экран. */
const val MAX_RECENT_STEPS = 3

/** Через сколько секунд тишины после отправки сменить «передаю задачу» на «жду ответа». */
private const val WAIT_SILENT_SECONDS = 6

enum class ActivityStatus { PENDING, RUNNING, DONE, FAILED }

enum class StepKind(
    val icon: ImageVector,
    @param:StringRes val presentRes: Int,
    @param:StringRes val doneRes: Int,
    @param:StringRes val filePresentRes: Int = 0,
    @param:StringRes val fileDoneRes: Int = 0,
) {
    READ(
        ChatIcons.View, R.string.step_read_present, R.string.step_read_done,
        R.string.step_read_file_present, R.string.step_read_file_done,
    ),
    EDIT(
        ChatIcons.Edit, R.string.step_edit_present, R.string.step_edit_done,
        R.string.step_edit_file_present, R.string.step_edit_file_done,
    ),
    COMMAND(ChatIcons.Terminal, R.string.step_command_present, R.string.step_command_done),
    WEB(ChatIcons.Globe, R.string.step_web_present, R.string.step_web_done),
    AGENT(ChatIcons.Agent, R.string.step_agent_present, R.string.step_agent_done),
    SKILL(ChatIcons.Skill, R.string.step_skill_present, R.string.step_skill_done),
    PLAN(ChatIcons.Tasks, R.string.step_plan_present, R.string.step_plan_done),
    CONTEXT(ChatIcons.Chats, R.string.step_context_present, R.string.step_context_done),
    NOTE(ChatIcons.Inbox, R.string.step_note_present, R.string.step_note_done),
    ANSWER(ChatIcons.ArrowUp, R.string.step_answer_present, R.string.step_answer_done),
    OTHER(ChatIcons.Tool, R.string.step_other_present, R.string.step_other_done),
    THOUGHT(ChatIcons.Sparkle, R.string.step_thought_present, R.string.step_thought_done),
}

/** Понятный шаг работы Bunny: вид действия, человеческая подробность и состояние. */
data class ActivityStep(
    val kind: StepKind,
    val detail: String? = null,
    val status: ActivityStatus = ActivityStatus.DONE,
    @param:StringRes val descriptionRes: Int = 0,
    val id: String = "",
    val detailText: String? = null,
)

enum class WaitStage { STARTING, WAITING, THINKING, STEP_RUNNING, AFTER_STEP, STEP_FAILED, ANSWERING }

data class LiveProgress(
    val stage: WaitStage,
    val current: ActivityStep?,
    val recent: List<ActivityStep>,
)

private val FILE_EDIT_TOOLS = setOf(
    "write", "write_file", "edit", "edit_file", "str_replace", "file_edit",
    "apply_patch", "delete_file", "multi_edit", "create_file", "replace_in_file", "patch",
)
private val FILE_TOOLS = setOf(
    "read", "read_file", "view_file", "open_file", "cat", "ls", "list_dir", "find", "glob",
    "grep", "search_files", "read_mcp_resource", "list_mcp_resources",
    "list_mcp_resource_templates", "deliver_asset", "archon.asset.deliver",
)
private val SEARCH_TOOLS = setOf("ls", "list_dir", "find", "glob", "grep", "search_files")
private val COMMAND_TOOLS = setOf(
    "bash", "python", "python3", "shell", "command", "terminal", "run_command",
    "execute_command", "run_shell",
)
private val WEB_TOOLS = setOf("web", "webfetch", "web_fetch", "web_search", "web_view", "browse", "fetch")
private val AGENT_TOOLS = setOf(
    "team", "task", "task_query", "task_output", "task_stop", "task_append", "mavis",
    "spawn_agent", "delegate_task", "send_input", "communicate", "wait_agent",
    "resume_agent", "close_agent", "archon.communication.send", "session_send",
)
private val SKILL_TOOLS = setOf("skill", "read_skill", "load_toolkit")
private val PLAN_TOOLS = setOf("todo", "todowrite", "update_plan", "plan")
private val FILE_PATH_KEYS = listOf("file_path", "filePath", "path", "location", "target_file", "filename", "file")
private val DESCRIPTION_KEYS = listOf("description", "title", "summary", "caption")
private val CODE_LIKE = Regex("(=>|==|!=|\\{|\\}|\\[|\\]|;|//|/\\*|\\w+\\(\\)|\\w+\\s*=)")
/** Фрагмент, похожий на технический идентификатор: длинные шестнадцатеричные с буквами или mvs_. Обычные десятичные числа сюда не входят. */
private val LONG_ID_FRAGMENT = Regex("(?i)(?<![0-9A-Za-z])(?:mvs_[0-9a-f]+|[0-9a-f]{32,}|(?:[0-9a-f]{10,}[a-f][0-9a-f]*|[a-f][0-9a-f]{15,}))(?![0-9A-Za-z])")
private val LONG_ID = Regex("[0-9a-fA-F]{16,}|mvs_[0-9a-f]+")
private val MULTI_LINE_SPACE = Regex("[ \\t]{2,}")

/** Понятные шаги завершённого или идущего ответа: вместо «Thought N time(s)» и «Used N tool(s)». */
fun activitySteps(message: ChatMessage): List<ActivityStep> {
    if (message.role != "assistant") return emptyList()
    val steps = message.toolCalls
        .mapNotNull { stepFor(it, ActivityStatus.DONE) }
        .filterNot { it.kind == StepKind.ANSWER }
    if (steps.isNotEmpty()) return steps.takeLast(MAX_RECENT_STEPS)
    if (message.thinkingCount > 0) {
        return listOf(
            ActivityStep(
                kind = StepKind.THOUGHT,
                status = ActivityStatus.DONE,
                id = "thought-" + message.id,
                detailText = cleanStepDetail(message.thinkingContent),
            ),
        )
    }
    return emptyList()
}

/** Текущий шаг и последние действия по реальным событиям потока, без опоры только на таймер. */
fun liveProgress(message: ChatMessage, elapsedSec: Int): LiveProgress {
    val all = message.toolCalls.mapNotNull { call ->
        stepFor(call, if (message.streaming) ActivityStatus.RUNNING else ActivityStatus.DONE)
    }
    val visible = all.filterNot { it.kind == StepKind.ANSWER }
    val recent = visible
        .filter { it.status == ActivityStatus.DONE || it.status == ActivityStatus.FAILED }
        .takeLast(MAX_RECENT_STEPS)
    val latest = all.lastOrNull()
    val stage: WaitStage
    val current: ActivityStep?
    when {
        message.content.isNotBlank() -> {
            stage = WaitStage.ANSWERING
            current = null
        }
        latest != null -> {
            current = latest
            stage = when (latest.status) {
                ActivityStatus.RUNNING, ActivityStatus.PENDING -> WaitStage.STEP_RUNNING
                ActivityStatus.FAILED -> WaitStage.STEP_FAILED
                ActivityStatus.DONE -> WaitStage.AFTER_STEP
            }
        }
        message.thinkingCount > 0 -> {
            stage = WaitStage.THINKING
            current = null
        }
        elapsedSec < WAIT_SILENT_SECONDS -> {
            stage = WaitStage.STARTING
            current = null
        }
        else -> {
            stage = WaitStage.WAITING
            current = null
        }
    }
    return LiveProgress(stage, current, recent)
}

@Composable
fun waitStageTitle(progress: LiveProgress): String = when (progress.stage) {
    WaitStage.STARTING -> stringResource(R.string.chat_wait_start)
    WaitStage.WAITING -> stringResource(R.string.chat_wait_waiting)
    WaitStage.THINKING -> stringResource(R.string.chat_wait_thinking)
    WaitStage.STEP_RUNNING -> progress.current?.let { stepLabel(it, present = true) }
        ?: stringResource(R.string.chat_wait_start)
    WaitStage.AFTER_STEP -> stringResource(R.string.chat_wait_after_step)
    WaitStage.STEP_FAILED -> stringResource(R.string.chat_wait_step_failed)
    WaitStage.ANSWERING -> stringResource(R.string.chat_wait_answering)
}

/** Текст шага в настоящем (идёт сейчас) или прошедшем (уже сделано) времени. */
@Composable
fun stepLabel(step: ActivityStep, present: Boolean = false): String {
    val running = present || step.status == ActivityStatus.PENDING || step.status == ActivityStatus.RUNNING
    return when {
        step.descriptionRes != 0 -> stringResource(step.descriptionRes)
        step.kind == StepKind.THOUGHT -> stringResource(
            if (running) R.string.step_thought_present else R.string.step_thought_done,
        )
        !step.detail.isNullOrBlank() && step.kind.filePresentRes != 0 -> stringResource(
            if (running) step.kind.filePresentRes else step.kind.fileDoneRes,
            step.detail,
        )
        !step.detail.isNullOrBlank() -> stringResource(
            if (present) step.kind.presentRes else step.kind.doneRes,
            step.detail,
        )
        else -> stringResource(if (present) step.kind.presentRes else step.kind.doneRes)
    }
}

/** Строки действий под ответом или сообщением: иконка, понятный текст, цвет ошибки. Каждая строка раскрывается нажатием независимо от других. */
@Composable
fun ActivityLines(steps: List<ActivityStep>, modifier: Modifier = Modifier) {
    steps.forEachIndexed { index, step ->
        val key = step.id.ifBlank { step.kind.name + "-" + index }
        ActivityLine(step = step, key = key, modifier = modifier)
    }
}

/** Одна раскрывающаяся строка действия: повторное нажатие сворачивает, подробности только реальные. */
@Composable
fun ActivityLine(step: ActivityStep, key: String, modifier: Modifier = Modifier) {
    var expanded by rememberSaveable(key) { mutableStateOf(false) }
    val failed = step.status == ActivityStatus.FAILED
    val tint = if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
    val label = stepLabel(step)
    val actionText = stringResource(if (expanded) R.string.step_detail_collapse else R.string.step_detail_expand)
    val stateText = stringResource(if (expanded) R.string.step_detail_expanded else R.string.step_detail_collapsed)
    val spoken = label + ". " + stateText + ". " + actionText
    Column(modifier = modifier.fillMaxWidth().padding(bottom = 4.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clickable(role = Role.Button) { expanded = !expanded }
                .semantics {
                    contentDescription = spoken
                    stateDescription = stateText
                }
                .padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = if (failed) ChatIcons.Alert else step.kind.icon,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
                tint = tint,
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = tint,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Icon(
                imageVector = if (expanded) ChatIcons.ChevronDown else ChatIcons.ChevronRight,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
                tint = tint,
            )
        }
        if (expanded) {
            val lines = stepDetailLines(step)
            if (lines.isEmpty()) {
                Text(
                    text = stringResource(R.string.step_detail_none),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 22.dp, top = 2.dp, bottom = 4.dp),
                )
            } else {
                lines.forEach { line ->
                    Text(
                        text = line,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 22.dp, top = 2.dp),
                    )
                }
            }
        }
    }
}
private fun stepFor(call: ChatToolCall, defaultStatus: ActivityStatus): ActivityStep? {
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
