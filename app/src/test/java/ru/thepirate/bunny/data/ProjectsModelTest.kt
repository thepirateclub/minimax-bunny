package ru.thepirate.bunny.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProjectsModelTest {
    private val now = 2_000_000_000_000L
    private val day = 24L * 60L * 60L * 1000L
    private val fallback = "Без проекта"

    private fun session(
        id: String,
        title: String,
        updated: Long? = now,
        running: Boolean = false,
        statusType: Int? = if (running) 1 else 0,
        purpose: String? = null,
        assignment: RcAssignment? = null,
        children: List<RcChildSession> = emptyList(),
        visibility: String = "visible",
    ) = RcPcSession(
        sessionId = id,
        title = title,
        updatedAtMs = updated,
        running = running,
        visibility = visibility,
        purpose = purpose,
        assignment = assignment,
        childSessions = children,
        statusType = statusType,
    )

    private fun project(
        key: String,
        name: String = key,
        sessions: List<RcPcSession> = emptyList(),
        latest: Long? = sessions.mapNotNull { it.updatedAtMs }.maxOrNull(),
        sessionCount: Int? = sessions.size,
        hidden: Boolean = false,
        workspaceDir: String? = null,
    ) = RcProject(
        key = key,
        name = name,
        workspaceDir = workspaceDir,
        sessionCount = sessionCount,
        latestActivityAtMs = latest,
        hidden = hidden,
        sessions = sessions,
    )

    @Test
    fun groupsKeepNestedChatsCountersAndStatuses() {
        val running = session("r1", "Идёт задача", updated = now - 1000, running = true)
        val error = session("e1", "Упавшая задача", updated = now - day, statusType = 2)
        val stopped = session("s1", "Остановленная", updated = now - 2 * day, statusType = 3)
        val done = session("d1", "Готовая", updated = now - 3 * day, statusType = 0)
        val model = buildProjectsModel(
            projects = listOf(project("minimax-bunny", sessions = listOf(done, error, running, stopped))),
            nowMs = now,
            fallbackProjectName = fallback,
        )
        assertEquals(1, model.totalGroups)
        assertEquals(4, model.totalChats)
        val group = model.sections.single().groups.single()
        assertEquals(ProjectSectionKind.ACTIVE, model.sections.single().kind)
        assertEquals("minimax-bunny", group.key)
        assertEquals(1, group.runningCount)
        assertEquals(3, group.endedCount)
        assertEquals(4, group.chatCount)
        assertEquals(1, group.errorCount)
        assertEquals(listOf("r1"), group.running.map { it.sessionId })
        assertEquals(listOf("e1", "s1", "d1"), group.ended.map { it.sessionId })
        assertEquals(TaskStatusKind.RUNNING, taskStatusKind(group.running.single().statusType))
        assertEquals(TaskStatusKind.ERROR, taskStatusKind(error.statusType))
        assertEquals(TaskStatusKind.STOPPED, taskStatusKind(stopped.statusType))
        assertEquals(TaskStatusKind.DONE, taskStatusKind(done.statusType))
        assertEquals(TaskStatusKind.DONE, taskStatusKind(null))
    }

    @Test
    fun sectionsFollowRealActivityAndHideHiddenProjects() {
        val activeProject = project(
            "active",
            sessions = listOf(session("a1", "Сейчас", running = true)),
        )
        val recentProject = project(
            "recent",
            sessions = listOf(session("r2", "Вчера", updated = now - day, statusType = 0)),
        )
        val idleProject = project("idle", sessions = emptyList(), latest = null)
        val earlierProject = project(
            "earlier",
            sessions = listOf(session("o1", "Давно", updated = now - 10 * day, statusType = 0)),
        )
        val hiddenProject = project(
            "hidden",
            sessions = listOf(session("h1", "Скрытый", running = true)),
            hidden = true,
        )
        val model = buildProjectsModel(
            projects = listOf(earlierProject, idleProject, recentProject, activeProject, hiddenProject),
            nowMs = now,
            fallbackProjectName = fallback,
        )
        assertEquals(
            listOf(
                ProjectSectionKind.ACTIVE,
                ProjectSectionKind.RECENT,
                ProjectSectionKind.IDLE,
                ProjectSectionKind.EARLIER,
            ),
            model.sections.map { it.kind },
        )
        assertEquals(listOf("active"), model.sections[0].groups.map { it.key })
        assertEquals(listOf("recent"), model.sections[1].groups.map { it.key })
        assertEquals(listOf("idle"), model.sections[2].groups.map { it.key })
        assertEquals(listOf("earlier"), model.sections[3].groups.map { it.key })
        assertEquals(4, model.totalGroups)
    }

    @Test
    fun defaultProjectGetsRussianFallbackName() {
        val model = buildProjectsModel(
            projects = listOf(
                project("default", name = "No project selected", sessions = listOf(session("u1", "Чат"))),
                project("workspace:x", name = "", workspaceDir = "H:\\work\\folder", sessions = emptyList(), latest = null),
            ),
            nowMs = now,
            fallbackProjectName = fallback,
        )
        val names = model.sections.flatMap { it.groups }.map { it.name }.toSet()
        assertTrue(fallback in names)
        assertTrue("folder" in names)
        assertEquals(fallback, projectDisplayName(RcProject("default", "No project selected", null, 0, null), fallback))
    }

    @Test
    fun expansionDefaultsToRunningGroupsAndTogglesIndependently() {
        val projects = listOf(
            project("active", sessions = listOf(session("a1", "Задача", running = true))),
            project("old", sessions = listOf(session("o1", "Старая", updated = now - 10 * day))),
        )
        var state = ProjectExpansionState().withDefaultExpanded(projects)
        assertTrue(state.initialized)
        assertTrue(state.isExpanded("active"))
        assertFalse(state.isExpanded("old"))
        assertFalse(state.isEndedExpanded("active"))
        assertFalse(state.earlierOpen)

        state = state.toggleGroup("active")
        assertFalse(state.isExpanded("active"))
        state = state.withDefaultExpanded(projects)
        assertFalse("Повторная загрузка не раскрывает свёрнутую группу", state.isExpanded("active"))
        state = state.toggleGroup("old")
        assertTrue(state.isExpanded("old"))
        state = state.toggleEnded("active")
        assertTrue(state.isEndedExpanded("active"))
        state = state.toggleEarlier()
        assertTrue(state.earlierOpen)
        state = state.toggleEarlier()
        assertFalse(state.earlierOpen)
        state = state.toggleEnded("active")
        assertFalse(state.isEndedExpanded("active"))
        state = state.toggleGroup("active")
        assertTrue(state.isExpanded("active"))
    }

    @Test
    fun searchKeepsProjectChatsOrOnlyMatchingChats() {
        val s1 = session("s1", "MiniMax Bunny задачи", updated = now - 100)
        val s2 = session("s2", "Обновление меню", updated = now - 200)
        val hidden = session("h1", "Скрытый чат", visibility = "hidden")
        val projects = listOf(project("minimax-bunny", sessions = listOf(s1, s2, hidden)))
        val byProject = buildProjectsModel(
            projects = projects,
            query = "  BUNNY ",
            nowMs = now,
            fallbackProjectName = fallback,
        )
        val all = byProject.sections.single().groups.single()
        assertEquals(2, all.chatCount)
        assertEquals(listOf("s1", "s2"), all.ended.map { it.sessionId })

        val byChat = buildProjectsModel(
            projects = projects,
            query = "меню",
            nowMs = now,
            fallbackProjectName = fallback,
        )
        val matched = byChat.sections.single().groups.single()
        assertEquals(1, matched.chatCount)
        assertEquals(listOf("s2"), matched.ended.map { it.sessionId })

        val none = buildProjectsModel(
            projects = projects,
            query = "несуществующее",
            nowMs = now,
            fallbackProjectName = fallback,
        )
        assertTrue(none.isEmpty)
        assertTrue(none.sections.isEmpty())
    }

    @Test
    fun fallbackSessionsBecomeSingleDefaultGroupWhenProjectsEmpty() {
        val sessions = listOf(
            session("u1", "Обычный чат", updated = now - day),
            session("u2", "Старый чат", updated = now - 10 * day),
        )
        val model = buildProjectsModel(
            projects = emptyList(),
            fallbackSessions = sessions,
            nowMs = now,
            fallbackProjectName = fallback,
        )
        val groups = model.sections.flatMap { it.groups }
        assertEquals(1, groups.size)
        assertEquals("default", groups.single().key)
        assertEquals(fallback, groups.single().name)
        assertEquals(2, groups.single().chatCount)
        assertEquals(ProjectSectionKind.RECENT, model.sections.single().kind)
        assertNull(groups.single().reportedSessions)
    }

    @Test
    fun partialLoadIsVisibleHonestlyAndEmptyStateIsEmpty() {
        val group = project(
            "big",
            sessions = listOf(session("a", "Одна"), session("b", "Две")),
            sessionCount = 108,
        )
        val model = buildProjectsModel(
            projects = listOf(group),
            nowMs = now,
            fallbackProjectName = fallback,
        )
        val taskGroup = model.sections.single().groups.single()
        assertTrue(taskGroup.hasPartialLoad)
        assertEquals(108, taskGroup.reportedSessions)
        assertEquals(2, taskGroup.chatCount)

        val empty = buildProjectsModel(
            projects = emptyList(),
            fallbackSessions = emptyList(),
            nowMs = now,
            fallbackProjectName = fallback,
        )
        assertTrue(empty.isEmpty)
        assertTrue(empty.sections.isEmpty())
        assertEquals(0, empty.totalGroups)
        assertEquals(0, empty.totalChats)
        val filtered = buildProjectsModel(
            projects = listOf(group),
            query = "Одна",
            nowMs = now,
            fallbackProjectName = fallback,
        )
        assertNull(filtered.sections.single().groups.single().reportedSessions)
    }

    @Test
    fun titleLookupCoversSessionsAndChildTasks() {
        val child = RcChildSession(
            sessionId = "child",
            title = "Дочерняя",
            updatedAtMs = now,
            running = false,
            purpose = "local-background-task:bg_1",
            agentName = "explore",
            sessionKind = 2,
            archived = false,
        )
        val parent = session("parent", "Родитель", running = true, children = listOf(child))
        val ready = RcSessionsUiState.Ready(
            sessions = listOf(parent),
            nextCursor = null,
            hasMore = false,
            projects = listOf(project("p", sessions = listOf(parent))),
        )
        assertEquals("Родитель", findSessionTitleInState(ready, "parent"))
        assertEquals("Дочерняя", findSessionTitleInState(ready, "child"))
        assertNull(findSessionTitleInState(ready, "missing"))
        assertNull(findSessionTitleInState(RcSessionsUiState.Failed(UiError.Network), "parent"))
        assertNull(findSessionTitleInState(ready, null))
    }
}
