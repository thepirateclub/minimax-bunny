package ru.thepirate.bunny.data

import org.json.JSONArray
import org.json.JSONObject

/** Разобранная группа проекта из /remote-control/projects. */
internal data class RcProjectGroupParse(
    val project: RcProject,
    val page: RcProjectPage?,
    val sessions: List<RcPcSession>,
    val assignerIds: List<String>,
)

internal fun parseRcProjectGroup(group: JSONObject): RcProjectGroupParse? {
    val projectObj = group.obj("project") ?: return null
    val key = projectObj.str("key")?.takeIf { it.isNotBlank() }
        ?: projectObj.str("project_id")?.takeIf { it.isNotBlank() }
        ?: return null
    val workspaceDir = projectObj.str("workspace_dir")?.takeIf { it.isNotBlank() }
    val displayName = projectObj.str("display_name")?.trim().orEmpty()
    val name = displayName.ifBlank { folderName(workspaceDir) ?: key }
    val state = projectObj.obj("state")
    val sessions = ArrayList<RcPcSession>()
    val assigners = LinkedHashSet<String>()
    val rawSessions = group.optJSONArray("sessions") ?: JSONArray()
    for (index in 0 until rawSessions.length()) {
        val entry = rawSessions.optJSONObject(index) ?: continue
        val item = entry.obj("session") ?: continue
        val parsed = parseRcSession(item, projectKey = key, projectName = name) ?: continue
        sessions.add(parsed)
        collectAssigner(item, assigners)
    }
    val hasMore = booleanField(group, "has_more_sessions") ?: false
    val nextCursor = group.str("next_session_cursor")?.takeIf { it.isNotBlank() }
    val page = if (hasMore) RcProjectPage(key, true, nextCursor) else null
    val project = RcProject(
        key = key,
        name = name,
        workspaceDir = workspaceDir,
        sessionCount = projectObj.int("session_count"),
        latestActivityAtMs = toEpochMs(projectObj.long("latest_activity_at")),
        archived = booleanField(projectObj, "archived") ?: false,
        hidden = state?.let { booleanField(it, "hidden") } ?: false,
        pinned = state?.let { booleanField(it, "pinned") } ?: false,
        sessions = sessions,
    )
    return RcProjectGroupParse(project, page, sessions, assigners.toList())
}

internal fun parseRcSession(
    item: JSONObject,
    projectKey: String? = null,
    projectName: String? = null,
    fallbackId: String? = null,
): RcPcSession? {
    val id = item.str("session_id")?.takeIf { it.isNotBlank() }
        ?: item.str("sessionId")?.takeIf { it.isNotBlank() }
        ?: fallbackId?.takeIf { it.isNotBlank() }
        ?: return null
    val status = item.obj("status") ?: item.obj("status_info")
    val statusType = status?.int("type")
        ?: status?.int("status_type")
        ?: item.int("status_type")
    val visibility = item.str("visibility")
    val agentName = item.str("agent_name") ?: item.str("agentName")
    val sessionType = item.int("session_type") ?: item.int("sessionType")
    return RcPcSession(
        sessionId = id,
        title = (item.str("title") ?: "").trim(),
        updatedAtMs = toEpochMs(item.long("updated_at") ?: item.long("updatedAt")),
        running = statusType == 1,
        isMain = isMainDialog(sessionType, visibility, agentName),
        agentName = agentName,
        sessionType = sessionType,
        visibility = visibility,
        purpose = item.str("purpose"),
        assignment = parseAssignment(item),
        childSessions = parseChildSessions(item),
        createdAtMs = toEpochMs(item.long("created_at") ?: item.long("createdAt")),
        archived = booleanField(item, "archived") ?: false,
        sessionKind = item.int("session_kind") ?: item.int("sessionKind"),
        projectKey = projectKey,
        projectName = projectName,
        statusType = statusType,
        statusMessage = status?.str("message"),
    )
}

internal fun parseAssignment(item: JSONObject): RcAssignment? {
    val assignment = item.obj("assignment") ?: return null
    return RcAssignment(
        assignerSessionId = assignment.str("assigner_session_id")
            ?: assignment.str("assignerSessionId"),
        assignerAgentName = assignment.str("assigner_agent_name")
            ?: assignment.str("assignerAgentName"),
        assignedAtMs = toEpochMs(assignment.long("assigned_at") ?: assignment.long("assignedAt")),
        via = assignment.str("via"),
        depth = assignment.int("depth"),
        reportBack = booleanField(assignment, "report_back"),
    )
}

internal fun parseChildSessions(item: JSONObject): List<RcChildSession> {
    val raw = item.optJSONArray("child_sessions") ?: item.optJSONArray("childSessions") ?: return emptyList()
    val result = ArrayList<RcChildSession>(raw.length())
    for (index in 0 until raw.length()) {
        val entry = raw.optJSONObject(index) ?: continue
        val id = entry.str("session_id")?.takeIf { it.isNotBlank() }
            ?: entry.str("sessionId")?.takeIf { it.isNotBlank() }
            ?: continue
        val status = entry.obj("status") ?: entry.obj("status_info")
        val statusType = status?.int("type") ?: status?.int("status_type") ?: entry.int("status_type")
        result.add(
            RcChildSession(
                sessionId = id,
                title = (entry.str("title") ?: "").trim(),
                updatedAtMs = toEpochMs(entry.long("updated_at") ?: entry.long("updatedAt")),
                running = statusType == 1,
                purpose = entry.str("purpose"),
                agentName = entry.str("agent_name") ?: entry.str("agentName"),
                sessionKind = entry.int("session_kind") ?: entry.int("sessionKind"),
                archived = booleanField(entry, "archived") ?: false,
                statusType = statusType,
            )
        )
    }
    return result
}

internal fun collectAssigner(item: JSONObject, out: MutableSet<String>) {
    item.obj("assignment")?.str("assigner_session_id")
        ?.takeIf { it.isNotBlank() }
        ?.let { out.add(it) }
    item.str("purpose")
        ?.takeIf { it.startsWith("bunny-assignment:") }
        ?.removePrefix("bunny-assignment:")
        ?.takeIf { it.isNotBlank() }
        ?.let { out.add(it) }
}

private fun folderName(path: String?): String? {
    if (path.isNullOrBlank()) return null
    val trimmed = path.trimEnd('\\', '/')
    val index = trimmed.indexOfLast { it == '\\' || it == '/' }
    return if (index >= 0) trimmed.substring(index + 1).takeIf { it.isNotBlank() } else trimmed
}
