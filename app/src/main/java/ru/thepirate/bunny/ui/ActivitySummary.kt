package ru.thepirate.bunny.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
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

/** Иконки шагов - одноцветные: в дереве и в строках действий они стоят в плотном тексте. */
enum class StepKind(
    val icon: ImageVector,
    @param:StringRes val presentRes: Int,
    @param:StringRes val doneRes: Int,
    @param:StringRes val filePresentRes: Int = 0,
    @param:StringRes val fileDoneRes: Int = 0,
) {
    READ(
        ChatIcons.ViewMono, R.string.step_read_present, R.string.step_read_done,
        R.string.step_read_file_present, R.string.step_read_file_done,
    ),
    EDIT(
        ChatIcons.EditMono, R.string.step_edit_present, R.string.step_edit_done,
        R.string.step_edit_file_present, R.string.step_edit_file_done,
    ),
    COMMAND(ChatIcons.TerminalMono, R.string.step_command_present, R.string.step_command_done),
    WEB(ChatIcons.GlobeMono, R.string.step_web_present, R.string.step_web_done),
    AGENT(ChatIcons.AgentMono, R.string.step_agent_present, R.string.step_agent_done),
    SKILL(ChatIcons.SkillMono, R.string.step_skill_present, R.string.step_skill_done),
    PLAN(ChatIcons.TasksMono, R.string.step_plan_present, R.string.step_plan_done),
    CONTEXT(ChatIcons.ChatsMono, R.string.step_context_present, R.string.step_context_done),
    NOTE(ChatIcons.InboxMono, R.string.step_note_present, R.string.step_note_done),
    ANSWER(ChatIcons.ArrowUpMono, R.string.step_answer_present, R.string.step_answer_done),
    OTHER(ChatIcons.ToolMono, R.string.step_other_present, R.string.step_other_done),
    THOUGHT(ChatIcons.SparkleMono, R.string.step_thought_present, R.string.step_thought_done),
}

/** Понятный шаг работы Bunny: вид действия, человеческая подробность и состояние. */
data class ActivityStep(
    val kind: StepKind,
    val detail: String? = null,
    val status: ActivityStatus = ActivityStatus.DONE,
    @param:StringRes val descriptionRes: Int = 0,
    val id: String = "",
    val detailText: String? = null,
    val children: List<ActivityStep> = emptyList(),
)

enum class WaitStage { STARTING, WAITING, THINKING, STEP_RUNNING, AFTER_STEP, STEP_FAILED, ANSWERING }

data class LiveProgress(
    val stage: WaitStage,
    val current: ActivityStep?,
    val recent: List<ActivityStep>,
)

internal val FILE_EDIT_TOOLS = setOf(
    "write", "write_file", "edit", "edit_file", "str_replace", "file_edit",
    "apply_patch", "delete_file", "multi_edit", "create_file", "replace_in_file", "patch",
)
internal val FILE_TOOLS = setOf(
    "read", "read_file", "view_file", "open_file", "cat", "ls", "list_dir", "find", "glob",
    "grep", "search_files", "read_mcp_resource", "list_mcp_resources",
    "list_mcp_resource_templates", "deliver_asset", "archon.asset.deliver",
)
internal val SEARCH_TOOLS = setOf("ls", "list_dir", "find", "glob", "grep", "search_files")
internal val COMMAND_TOOLS = setOf(
    "bash", "python", "python3", "shell", "command", "terminal", "run_command",
    "execute_command", "run_shell",
)
internal val WEB_TOOLS = setOf("web", "webfetch", "web_fetch", "web_search", "web_view", "browse", "fetch")
internal val AGENT_TOOLS = setOf(
    "team", "task", "task_query", "task_output", "task_stop", "task_append", "mavis",
    "spawn_agent", "delegate_task", "send_input", "communicate", "wait_agent",
    "resume_agent", "close_agent", "archon.communication.send", "session_send",
)
internal val SKILL_TOOLS = setOf("skill", "read_skill", "load_toolkit")
internal val PLAN_TOOLS = setOf("todo", "todowrite", "update_plan", "plan")
internal val FILE_PATH_KEYS = listOf("file_path", "filePath", "path", "location", "target_file", "filename", "file")
internal val DESCRIPTION_KEYS = listOf("description", "title", "summary", "caption")
internal val CODE_LIKE = Regex("(=>|==|!=|\\{|\\}|\\[|\\]|;|//|/\\*|\\w+\\(\\)|\\w+\\s*=)")
/** Фрагмент, похожий на технический идентификатор: длинные шестнадцатеричные с буквами или mvs_. Обычные десятичные числа сюда не входят. */
internal val LONG_ID_FRAGMENT = Regex("(?i)(?<![0-9A-Za-z])(?:mvs_[0-9a-f]+|[0-9a-f]{32,}|(?:[0-9a-f]{10,}[a-f][0-9a-f]*|[a-f][0-9a-f]{15,}))(?![0-9A-Za-z])")
internal val LONG_ID = Regex("[0-9a-fA-F]{16,}|mvs_[0-9a-f]+")
internal val MULTI_LINE_SPACE = Regex("[ \\t]{2,}")

/** Понятные шаги завершённого или идущего ответа: вместо «Thought N time(s)» и «Used N tool(s)». */
fun activitySteps(message: ChatMessage): List<ActivityStep> {
    if (message.role != "assistant") return emptyList()
    val steps = message.toolCalls
        .filterNot { isAskUserTool(it) }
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
    val all = message.toolCalls.filterNot { isAskUserTool(it) }.mapNotNull { call ->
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
    WaitStage.STEP_RUNNING -> progress.current?.let { stepLabel(it) }
        ?: stringResource(R.string.chat_wait_start)
    WaitStage.AFTER_STEP -> stringResource(R.string.chat_wait_after_step)
    WaitStage.STEP_FAILED -> stringResource(R.string.chat_wait_step_failed)
    WaitStage.ANSWERING -> stringResource(R.string.chat_wait_answering)
}

/** Ресурс подписи шага по статусу: PENDING/RUNNING идут сейчас, DONE/FAILED завершены; флага настоящего времени нет. */
internal fun stepLabelRes(step: ActivityStep): Int {
    val running = !descriptionFinished(step.status)
    return when {
        step.descriptionRes != 0 -> step.descriptionRes
        step.kind == StepKind.THOUGHT -> if (running) R.string.step_thought_present else R.string.step_thought_done
        !step.detail.isNullOrBlank() && step.kind.filePresentRes != 0 -> if (running) step.kind.filePresentRes else step.kind.fileDoneRes
        else -> if (running) step.kind.presentRes else step.kind.doneRes
    }
}

/** Текст шага по его статусу: идёт сейчас или уже сделано. */
@Composable
fun stepLabel(step: ActivityStep): String = if (step.detail.isNullOrBlank()) stringResource(stepLabelRes(step)) else stringResource(stepLabelRes(step), step.detail)

/** Строки действий под ответом или сообщением: иконка, понятный текст, цвет ошибки. Каждая строка раскрывается нажатием независимо от других. */
@Composable
fun ActivityLines(steps: List<ActivityStep>, modifier: Modifier = Modifier) {
    steps.forEachIndexed { index, step ->
        val key = step.id.ifBlank { step.kind.name + "-" + index }
        ActivityLine(step = step, key = key, modifier = modifier)
    }
}

/**
 * Единый блок шагов задачи. Во время работы шаги видны живым списком;
 * после завершения все шаги свёрнуты в одну раскрываемую строку. Повторное
 * нажатие сворачивает обратно. Раскрытая группа показывает шаги деревом:
 * строка-переключатель - корень, каждый шаг на своей ветке, а раскрытое
 * содержание шага и его вложенные шаги уходят вглубь. Содержимое шагов не
 * выдумывается: только то, что уже есть в [ActivityStep].
 */
@Composable
fun StepsBlock(steps: List<ActivityStep>, modifier: Modifier = Modifier, live: Boolean = false) {
    if (!stepsBlockVisible(steps.size)) return
    val statuses = steps.map { it.status }
    val collapsedByDefault = stepsCollapsedByDefault(statuses)
    var expanded by rememberSaveable(stepsSyncKey(statuses)) {
        mutableStateOf(stepsBlockInitialExpanded(collapsedByDefault))
    }
    var openSteps by rememberSaveable(
        stepsSyncKey(statuses),
        stateSaver = listSaver<Set<String>, String>(
            save = { it.toList() },
            restore = { it.toSet() },
        ),
    ) {
        mutableStateOf(emptySet<String>())
    }
    LaunchedEffect(live, stepsSyncKey(statuses)) {
        expanded = stepsVisibleOnStepsSync(live, collapsedByDefault)
    }
    val shownExpanded = expanded
    val toggle: () -> Unit = {
        val next = nextStepsExpanded(expanded)
        expanded = next
        if (!next) openSteps = emptySet()
    }
    val titleText = stringResource(if (shownExpanded) R.string.steps_block_collapse else R.string.steps_block_expand)
    val stateText = stringResource(if (shownExpanded) R.string.step_detail_expanded else R.string.step_detail_collapsed)
    Column(modifier = modifier.fillMaxWidth()) {
        Box(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable(role = Role.Button) { toggle() }
                    .semantics {
                        contentDescription = titleText + ". " + stateText
                        stateDescription = stateText
                    }
                    .padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = ChatIcons.TasksMono,
                    contentDescription = null,
                    modifier = Modifier.size(BunnyIconSize.Small),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = titleText,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Icon(
                    imageVector = if (shownExpanded) ChatIcons.ChevronDownMono else ChatIcons.ChevronRightMono,
                    contentDescription = null,
                    modifier = Modifier.size(BunnyIconSize.Small),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (shownExpanded) {
            val tree = remember(steps, openSteps) { buildStepsTree(steps, openSteps) }
            StepTree(
                nodes = tree,
                expandedKeys = openSteps,
                onToggle = { key -> openSteps = if (key in openSteps) openSteps - key else openSteps + key },
            )
        }
    }
}
