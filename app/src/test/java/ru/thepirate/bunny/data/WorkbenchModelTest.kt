package ru.thepirate.bunny.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkbenchModelTest {
    private val now = 2_000_000_000_000L
    private val fallback = "Без проекта"

    private fun session(
        id: String,
        title: String,
        updated: Long = now,
        statusType: Int = 0,
        purpose: String? = null,
        assignment: RcAssignment? = null,
        children: List<RcChildSession> = emptyList(),
        visibility: String = "visible",
    ) = RcPcSession(
        sessionId = id,
        title = title,
        updatedAtMs = updated,
        running = statusType == 1,
        visibility = visibility,
        purpose = purpose,
        assignment = assignment,
        childSessions = children,
        statusType = statusType,
    )

    private fun project(
        key: String,
        name: String = key,
        sessions: List<RcPcSession>,
    ) = RcProject(
        key = key,
        name = name,
        workspaceDir = null,
        sessionCount = sessions.size,
        latestActivityAtMs = sessions.mapNotNull { it.updatedAtMs }.maxOrNull(),
        sessions = sessions,
    )

    @Test
    fun collectsAssignmentsAndChildTasksButSkipsOrdinaryChats() {
        val child = RcChildSession(
            sessionId = "child-1",
            title = "Разбор кода",
            updatedAtMs = now - 2000,
            running = false,
            purpose = "local-background-task:bg_1",
            agentName = "explore",
            sessionKind = 2,
            archived = false,
            statusType = 0,
        )
        val assignment = session(
            id = "a1",
            title = "Основная задача",
            updated = now - 1000,
            statusType = 1,
            purpose = "bunny-assignment:main",
            assignment = RcAssignment("main", "bunny", now - 5000, "create", 1, true),
            children = listOf(child),
        )
        val ordinary = session("u1", "Обычный чат", updated = now - 3000)
        val hidden = session(
            id = "hidden",
            title = "Скрытая",
            purpose = "bunny-assignment:main",
            visibility = "hidden",
        )
        val tasks = buildGeneratedTasks(
            projects = listOf(project("minimax-bunny", sessions = listOf(ordinary, assignment, hidden))),
            fallbackProjectName = fallback,
        )
        assertEquals(listOf("a1", "child-1"), tasks.map { it.sessionId })
        val main = tasks.first()
        assertEquals(GeneratedOrigin.ASSIGNMENT, main.origin)
        assertTrue(main.running)
        assertEquals(TaskStatusKind.RUNNING, main.statusKind)
        assertEquals("minimax-bunny", main.projectName)
        assertEquals(1, main.childCount)
        assertEquals(now - 5000, main.assignedAtMs)
        val childTask = tasks.last()
        assertEquals(GeneratedOrigin.BACKGROUND_TASK, childTask.origin)
        assertEquals("a1", childTask.parentSessionId)
        assertEquals("Основная задача", childTask.parentTitle)
        assertFalse(childTask.running)
        assertEquals(TaskStatusKind.DONE, childTask.statusKind)
    }

    @Test
    fun standaloneBackgroundAndLocalTasksAreIncludedWithRealStatuses() {
        val background = session(
            id = "bg",
            title = "Фоновая",
            updated = now - 100,
            statusType = 2,
            purpose = "local-background-task:bg_2",
        )
        val local = session(
            id = "local",
            title = "Подзадача",
            updated = now - 200,
            statusType = 3,
            purpose = "local-task:turn_1:call_1",
        )
        val tasks = buildGeneratedTasks(
            projects = listOf(project("default", name = "No project selected", sessions = listOf(local, background))),
            fallbackProjectName = fallback,
        )
        assertEquals(listOf("bg", "local"), tasks.map { it.sessionId })
        assertEquals(GeneratedOrigin.BACKGROUND_TASK, tasks[0].origin)
        assertEquals(TaskStatusKind.ERROR, tasks[0].statusKind)
        assertEquals(TaskStatusKind.ERROR, taskStatusKind(2))
        assertEquals(GeneratedOrigin.LOCAL_TASK, tasks[1].origin)
        assertEquals(TaskStatusKind.STOPPED, tasks[1].statusKind)
        assertEquals(TaskStatusKind.STOPPED, taskStatusKind(3))
    }

    @Test
    fun standaloneChildRecordGetsParentFromChildSessionsAndIsNotDuplicated() {
        val childRecord = session(
            id = "child-1",
            title = "Дочерняя из списка",
            updated = now - 1000,
            purpose = "local-background-task:bg_1",
        )
        val childRef = RcChildSession(
            sessionId = "child-1",
            title = "Дочерняя из списка",
            updatedAtMs = now - 1000,
            running = false,
            purpose = "local-background-task:bg_1",
            agentName = "worker",
            sessionKind = 2,
            archived = false,
            statusType = 0,
        )
        val parent = session(
            id = "parent",
            title = "Родительская",
            updated = now - 2000,
            statusType = 1,
            purpose = "bunny-assignment:main",
            assignment = RcAssignment("main", "bunny", null, "create", 1, true),
            children = listOf(childRef),
        )
        val tasks = buildGeneratedTasks(
            projects = listOf(
                project("workspace:x", name = "Проект X", sessions = listOf(parent)),
                project("default", name = "No project selected", sessions = listOf(childRecord)),
            ),
            fallbackProjectName = fallback,
        )
        assertEquals(listOf("parent", "child-1"), tasks.map { it.sessionId })
        val child = tasks[1]
        assertEquals("parent", child.parentSessionId)
        assertEquals("Родительская", child.parentTitle)
        assertEquals(fallback, child.projectName)
        assertEquals(GeneratedOrigin.BACKGROUND_TASK, child.origin)
    }

    @Test
    fun fallbackSessionsWorkWithoutProjectsAndLookupFindsTask() {
        val assigned = session(
            id = "a1",
            title = "Задача",
            purpose = "bunny-assignment:main",
            assignment = RcAssignment("main", "bunny", null, "send", 1, true),
        )
        val ordinary = session("u1", "Обычный")
        val tasks = buildGeneratedTasks(
            projects = emptyList(),
            fallbackSessions = listOf(assigned, ordinary),
            fallbackProjectName = fallback,
        )
        assertEquals(listOf("a1"), tasks.map { it.sessionId })
        assertEquals(fallback, tasks.single().projectName)
        assertEquals(
            "a1",
            findGeneratedTask(emptyList(), listOf(assigned), fallback, "a1")?.sessionId,
        )
        assertNull(findGeneratedTask(emptyList(), listOf(ordinary), fallback, "u1"))
        assertNull(findGeneratedTask(emptyList(), listOf(assigned), fallback, null))
        assertNull(originOf("other-purpose", false))
        assertEquals(GeneratedOrigin.ASSIGNMENT, originOf("bunny-assignment:x", false))
        assertEquals(GeneratedOrigin.ASSIGNMENT, originOf(null, true))
        assertEquals(GeneratedOrigin.LOCAL_TASK, originOf("local-task:x", false))
        assertEquals(GeneratedOrigin.BACKGROUND_TASK, originOf("local-background-task:x", false))
    }
}
