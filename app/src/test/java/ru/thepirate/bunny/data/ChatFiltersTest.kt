package ru.thepirate.bunny.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatFiltersTest {
    private val mainLabel = "Главный чат"
    private val untitledLabel = "Чат без названия"

    private fun session(
        id: String,
        title: String,
        updated: Long? = 100L,
        running: Boolean = false,
        main: Boolean = false,
        purpose: String? = null,
    ) = RcPcSession(
        sessionId = id,
        title = title,
        updatedAtMs = updated,
        running = running,
        isMain = main,
        purpose = purpose,
    )

    private fun visible(vararg sessions: RcPcSession, filters: ChatFilterState = ChatFilterState()): List<String> =
        filterPcSessions(sortPcSessions(sessions.toList()), filters, mainLabel, untitledLabel)
            .map { it.sessionId }

    @Test
    fun queryNormalizationTrimsAndLowercasesRussianAndLatin() {
        assertEquals("минимал", normalizeChatQuery("  МиНиМаЛ  "))
        assertEquals("minimax bunny", normalizeChatQuery("\t MiniMax BUNNY \n"))
        assertEquals("ёжик", normalizeChatQuery("  ЁЖИК "))
        assertEquals("", normalizeChatQuery("   "))
        assertEquals("", normalizeChatQuery(""))
    }

    @Test
    fun matchesRussianTitleCaseInsensitivelyAfterTrim() {
        val service = session("s1", "MiniMax Bunny мастер подключения", purpose = "bunny-assignment:main")
        val user = session("u1", "Проверка секретов и доступа", purpose = null)
        val list = listOf(service, user)
        assertEquals(
            listOf("s1"),
            filterPcSessions(list, ChatFilterState(query = "  МАСТЕР "), mainLabel, untitledLabel)
                .map { it.sessionId },
        )
        assertEquals(
            listOf("u1"),
            filterPcSessions(list, ChatFilterState(query = "секретов"), mainLabel, untitledLabel)
                .map { it.sessionId },
        )
    }

    @Test
    fun matchesLatinTitleCaseInsensitivelyAfterTrim() {
        val service = session("s1", "MiniMax Bunny мастер подключения", purpose = "bunny-assignment:main")
        val user = session("u1", "Другой диалог", purpose = null)
        val filtered = filterPcSessions(
            listOf(service, user),
            ChatFilterState(query = "  minimax BUNNY "),
            mainLabel,
            untitledLabel,
        )
        assertEquals(listOf("s1"), filtered.map { it.sessionId })
    }

    @Test
    fun searchesByVisibleTitleNotHiddenSessionTitle() {
        val main = session("main", "Main", updated = 1L, main = true)
        val untitled = session("u1", "   ", updated = 2L)
        val list = sortPcSessions(listOf(main, untitled))
        assertEquals(
            listOf("main"),
            filterPcSessions(list, ChatFilterState(query = "  главный ЧАТ "), mainLabel, untitledLabel)
                .map { it.sessionId },
        )
        assertEquals(
            listOf("u1"),
            filterPcSessions(list, ChatFilterState(query = "без названия"), mainLabel, untitledLabel)
                .map { it.sessionId },
        )
        assertTrue(
            filterPcSessions(list, ChatFilterState(query = "main"), mainLabel, untitledLabel).isEmpty(),
        )
    }

    @Test
    fun mainChatIsFirstWithoutSearchAndStaysFirstAfterFiltering() {
        val oldMain = session("main", "Main", updated = 10L, main = true)
        val fresh = session("u1", "Свежий диалог", updated = 500L)
        val older = session("u2", "Старый диалог", updated = 100L)
        val sorted = sortPcSessions(listOf(fresh, older, oldMain))
        assertEquals(listOf("main", "u1", "u2"), sorted.map { it.sessionId })
        assertEquals(listOf("main", "u1", "u2"), visible(fresh, older, oldMain))
        assertEquals(
            listOf("main", "u1", "u2"),
            visible(fresh, older, oldMain, filters = ChatFilterState(query = "  ")),
        )
    }

    @Test
    fun mainOnlyFilterShowsOnlyMainChat() {
        val main = session("main", "Main", updated = 10L, main = true)
        val other = session("u1", "Диалог", updated = 500L)
        assertEquals(listOf("main"), visible(main, other, filters = ChatFilterState(mainOnly = true)))
        assertEquals(
            listOf("main"),
            visible(main, other, filters = ChatFilterState(query = "главный", mainOnly = true)),
        )
        assertEquals(
            emptyList<String>(),
            visible(main, other, filters = ChatFilterState(query = "диалог", mainOnly = true)),
        )
    }

    @Test
    fun runningFilterUsesRealRunningFlagAndCombinesWithSearch() {
        val running = session("r1", "Сборка проекта", updated = 300L, running = true)
        val runningOther = session("r2", "Другой запуск", updated = 200L, running = true)
        val idle = session("i1", "Сборка документа", updated = 100L, running = false)
        assertEquals(
            listOf("r1", "r2"),
            visible(running, runningOther, idle, filters = ChatFilterState(runningOnly = true)),
        )
        assertEquals(
            listOf("r1"),
            visible(
                running,
                runningOther,
                idle,
                filters = ChatFilterState(query = "СБОРКА", runningOnly = true),
            ),
        )
    }

    @Test
    fun hideServiceUsesPurposeMarkersAndKeepsMainAndUserDialogs() {
        val main = session("main", "Main", updated = 1L, main = true)
        val assignment = session(
            "a1",
            "MiniMax Bunny мастер подключения",
            updated = 30L,
            purpose = "bunny-assignment:mvs_main",
        )
        val localTask = session("t1", "Фоновая задача", updated = 25L, purpose = "local-task:turn_1")
        val miniApp = session("m1", "task-board", updated = 20L, purpose = "miniapp:task-board")
        val suggestion = session("g1", "Идея улучшения", updated = 15L, purpose = "suggestion-session:abc")
        val user = session("u1", "Мой обычный диалог", updated = 10L, purpose = null)
        val all = sortPcSessions(listOf(main, assignment, localTask, miniApp, suggestion, user))
        assertEquals(3, countServiceSessions(all))
        assertTrue(isServiceSession(assignment))
        assertTrue(isServiceSession(localTask))
        assertTrue(isServiceSession(miniApp))
        assertFalse(isServiceSession(suggestion))
        assertFalse(isServiceSession(user))
        assertFalse(isServiceSession(main))

        val hidden = filterPcSessions(
            all,
            ChatFilterState(hideService = true),
            mainLabel,
            untitledLabel,
        )
        assertEquals(listOf("main", "g1", "u1"), hidden.map { it.sessionId })
        assertEquals(
            listOf("main", "a1", "t1", "m1", "g1", "u1"),
            visible(
                main, assignment, localTask, miniApp, suggestion, user,
                filters = ChatFilterState(hideService = false),
            ),
        )
    }

    @Test
    fun mainChatIsNeverHiddenAsServiceEvenWithAssignmentPurpose() {
        val main = session("main", "Main", main = true, purpose = "bunny-assignment:x")
        assertFalse(isServiceSession(main))
        assertEquals(listOf("main"), visible(main, filters = ChatFilterState(hideService = true)))
    }

    @Test
    fun servicePurposeMarkerIsTrimmedAndCaseInsensitive() {
        val upper = session("a1", "Задача", purpose = "  BUNNY-ASSIGNMENT:mvs_main ")
        assertTrue(isServiceSession(upper))
        assertFalse(isServiceSession(session("u1", "Чат", purpose = "  ")))
        assertFalse(isServiceSession(session("u2", "Чат", purpose = "other-purpose")))
    }

    @Test
    fun emptyResultsForMissingQueryOrFilter() {
        val user = session("u1", "Обычный диалог", purpose = null)
        val service = session("a1", "Задача", purpose = "bunny-assignment:main")
        assertTrue(
            filterPcSessions(
                listOf(user, service),
                ChatFilterState(query = "несуществующее"),
                mainLabel,
                untitledLabel,
            ).isEmpty(),
        )
        assertTrue(visible(user, service, filters = ChatFilterState(mainOnly = true)).isEmpty())
        assertTrue(
            visible(
                user,
                filters = ChatFilterState(mainOnly = true, runningOnly = true),
            ).isEmpty(),
        )
    }

    @Test
    fun filtersAreReversibleThroughState() {
        val user = session("u1", "Обычный диалог", purpose = null)
        val service = session("a1", "Задача", purpose = "bunny-assignment:main")
        val main = session("main", "Main", main = true)
        val all = listOf(main, user, service)
        val applied = ChatFilterState(
            query = "  ЗАДАЧА ",
            mainOnly = false,
            runningOnly = false,
            hideService = true,
        )
        assertTrue(applied.isActive)
        assertTrue(filterPcSessions(all, applied, mainLabel, untitledLabel).isEmpty())
        val reset = ChatFilterState()
        assertFalse(reset.isActive)
        assertEquals(3, filterPcSessions(all, reset, mainLabel, untitledLabel).size)
    }

    @Test
    fun pagedCatalogMergesPagesDeduplicatesAndSearchesAcrossAllLoadedDialogs() {
        val page1 = listOf(
            session("u1", "Первый диалог", updated = 300L, purpose = null),
            session("a1", "MiniMax Bunny первая задача", updated = 200L, purpose = "bunny-assignment:main"),
        )
        val page2 = listOf(
            session("u2", "Второй диалог про отпуск", updated = 100L, running = true, purpose = null),
            session("a2", "MiniMax Bunny вторая задача", updated = 50L, purpose = "bunny-assignment:main"),
            session("main", "Main", updated = 1L, main = true),
        )
        val first = mergeSessionPage(emptyList(), page1)
        assertTrue(first.advanced)
        assertEquals(2, first.sessions.size)
        val second = mergeSessionPage(first.sessions, page2)
        assertTrue(second.advanced)
        assertEquals(5, second.sessions.size)
        val repeated = mergeSessionPage(second.sessions, listOf(page1.first()))
        assertFalse(repeated.advanced)
        assertEquals(5, repeated.sessions.size)

        val sorted = sortPcSessions(second.sessions)
        assertEquals("main", sorted.first().sessionId)
        assertEquals(
            listOf("u2"),
            filterPcSessions(sorted, ChatFilterState(query = "  ОТПУСК "), mainLabel, untitledLabel)
                .map { it.sessionId },
        )
        assertEquals(
            listOf("a2"),
            filterPcSessions(sorted, ChatFilterState(query = "вторая"), mainLabel, untitledLabel)
                .map { it.sessionId },
        )
        assertEquals(
            listOf("main", "u1", "u2"),
            filterPcSessions(sorted, ChatFilterState(hideService = true), mainLabel, untitledLabel)
                .map { it.sessionId },
        )
        assertEquals(
            listOf("u2"),
            filterPcSessions(
                sorted,
                ChatFilterState(runningOnly = true, hideService = true),
                mainLabel,
                untitledLabel,
            ).map { it.sessionId },
        )
    }
}
