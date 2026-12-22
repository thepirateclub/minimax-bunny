package ru.thepirate.bunny.ui

import androidx.annotation.StringRes
import androidx.compose.ui.graphics.vector.ImageVector
import org.json.JSONObject
import ru.thepirate.bunny.R
import ru.thepirate.bunny.data.ChatMessage

data class ActionSummary(
    @param:StringRes val labelRes: Int,
    val count: Int,
    val icon: ImageVector,
)

/** Категории служебных строк действий в порядке приоритета ПК-версии (archon, maxCategories = 3). */
private enum class ActivityCategory(
    val priority: Int,
    @param:StringRes val labelRes: Int,
    val icon: ImageVector,
) {
    PLUGIN(1, R.string.chat_action_plugins, ChatIcons.Tool),
    FILE_EDIT(2, R.string.chat_action_edited, ChatIcons.Edit),
    AGENT(3, R.string.chat_action_agent, ChatIcons.Agent),
    SKILL(4, R.string.chat_action_skill, ChatIcons.Skill),
    WEB(5, R.string.chat_action_web, ChatIcons.Globe),
    THINKING(6, R.string.chat_action_thought, ChatIcons.Sparkle),
    FILE(7, R.string.chat_action_viewed, ChatIcons.View),
    COMMAND(8, R.string.chat_action_commands, ChatIcons.Terminal),
    TOOL(9, R.string.chat_action_tools, ChatIcons.Tool),
}

private val FILE_EDIT_TOOLS = setOf(
    "write", "write_file", "edit", "str_replace", "file_edit", "apply_patch", "delete_file", "multi_edit",
)
private val FILE_TOOLS = setOf(
    "read", "read_file", "ls", "find", "glob", "read_mcp_resource",
    "list_mcp_resources", "list_mcp_resource_templates", "deliver_asset", "archon.asset.deliver",
)
private val COMMAND_TOOLS = setOf("bash", "python", "python3", "shell", "command", "terminal")
private val WEB_TOOLS = setOf("web", "webfetch", "web_fetch", "web_search", "web_view")
private val AGENT_TOOLS = setOf(
    "team", "task", "task_query", "task_output", "task_stop", "task_append", "mavis",
    "spawn_agent", "delegate_task", "send_input", "communicate", "wait_agent",
    "resume_agent", "close_agent", "archon.communication.send", "session_send",
)
private val SKILL_TOOLS = setOf("skill", "read_skill", "load_toolkit")
private val FILE_PATH_KEYS = listOf("file_path", "filePath", "path", "location")
private const val MAX_CATEGORIES = 3

/** Сводки действий одного ответа Bunny: «Thought N time(s)», «Edited N file(s)» и т.п. */
fun actionSummaries(message: ChatMessage): List<ActionSummary> {
    if (message.role != "assistant") return emptyList()
    val subjects = mutableMapOf<ActivityCategory, LinkedHashSet<String>>()
    message.toolCalls.forEachIndexed { index, call ->
        val category = classifyTool(call.name)
        val fallback = call.id.ifBlank { "${call.name}-$index" }
        val subject = if (category == ActivityCategory.FILE_EDIT || category == ActivityCategory.FILE) {
            extractFilePath(call.args) ?: fallback
        } else {
            fallback
        }
        subjects.getOrPut(category) { LinkedHashSet() }.add(subject)
    }
    if (message.thinkingCount > 0) {
        val thinking = subjects.getOrPut(ActivityCategory.THINKING) { LinkedHashSet() }
        for (index in 0 until message.thinkingCount) thinking.add("thinking-$index")
    }
    return ActivityCategory.entries
        .sortedBy { it.priority }
        .mapNotNull { category ->
            val set = subjects[category]
            if (set.isNullOrEmpty()) null else ActionSummary(category.labelRes, set.size, category.icon)
        }
        .take(MAX_CATEGORIES)
}

private fun classifyTool(name: String): ActivityCategory {
    val tool = name.trim().lowercase()
    if (tool.isEmpty()) return ActivityCategory.TOOL
    if (tool in FILE_EDIT_TOOLS || tool.contains("str_replace") || tool.contains("replace")) {
        return ActivityCategory.FILE_EDIT
    }
    if (tool in FILE_TOOLS || tool.startsWith("canvas_read")) return ActivityCategory.FILE
    if (tool in COMMAND_TOOLS) return ActivityCategory.COMMAND
    if (tool in WEB_TOOLS) return ActivityCategory.WEB
    if (tool in AGENT_TOOLS) return ActivityCategory.AGENT
    if (tool in SKILL_TOOLS) return ActivityCategory.SKILL
    return ActivityCategory.TOOL
}

private fun extractFilePath(args: String?): String? {
    if (args.isNullOrBlank()) return null
    val json = try {
        JSONObject(args)
    } catch (e: Exception) {
        return null
    }
    for (key in FILE_PATH_KEYS) {
        val value = json.opt(key) as? String
        if (!value.isNullOrBlank()) return value.trim()
    }
    return null
}
