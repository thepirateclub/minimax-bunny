package ru.thepirate.bunny.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ChatEasterEggTest {
    private val moduleDir = listOf(File("."), File("app"))
        .firstOrNull { File(it, "src/main/res/values-ru/strings.xml").isFile }
        ?: error("strings.xml not found")
    private val stringsFile = File(moduleDir, "src/main/res/values-ru/strings.xml")
    private val uiDir = File(moduleDir, "src/main/java/ru/thepirate/bunny/ui")

    private fun entries(): Map<String, String> {
        val xml = stringsFile.readText()
        return Regex("<string name=\"([^\"]+)\">([^<]*)</string>")
            .findAll(xml)
            .associate { it.groupValues[1] to it.groupValues[2] }
    }

    private fun countOccurrences(text: String, needle: String): Int {
        var count = 0
        var from = 0
        while (true) {
            val at = text.indexOf(needle, from)
            if (at < 0) return count
            count++
            from = at + needle.length
        }
    }

    @Test
    fun waitOfferAppearsAfterTwentySecondsAndRespectsDismissal() {
        assertEquals(20, WAIT_GAME_OFFER_SECONDS)
        assertFalse(waitGameOfferVisible(elapsedSeconds = 0, dismissed = false, gameOpen = false))
        assertFalse(waitGameOfferVisible(elapsedSeconds = 19, dismissed = false, gameOpen = false))
        assertTrue(waitGameOfferVisible(elapsedSeconds = 20, dismissed = false, gameOpen = false))
        assertTrue(waitGameOfferVisible(elapsedSeconds = 120, dismissed = false, gameOpen = false))
        assertFalse(waitGameOfferVisible(elapsedSeconds = 20, dismissed = true, gameOpen = false))
        assertFalse(waitGameOfferVisible(elapsedSeconds = 20, dismissed = false, gameOpen = true))
    }

    @Test
    fun hostWaitOfferCoversLongWaitEvenWhenTextAlreadyStarted() {
        assertTrue(chatIsWaiting(sending = true, hasStreamingAssistant = false))
        assertTrue(chatIsWaiting(sending = false, hasStreamingAssistant = true))
        assertFalse(chatIsWaiting(sending = false, hasStreamingAssistant = false))

        val offer = hostWaitGameOfferVisible(
            enabled = true,
            waiting = true,
            streamingTextStarted = true,
            elapsedSeconds = 20,
            dismissed = false,
            gameOpen = false,
        )
        assertTrue("долгое ожидание с уже начатым текстом должно предложить игру", offer)
        assertFalse(
            "пока текст не начался, подсказку показывает карточка ожидания",
            hostWaitGameOfferVisible(
                enabled = true,
                waiting = true,
                streamingTextStarted = false,
                elapsedSeconds = 25,
                dismissed = false,
                gameOpen = false,
            ),
        )
        assertFalse(
            "короткое ожидание не предлагает игру",
            hostWaitGameOfferVisible(
                enabled = true,
                waiting = true,
                streamingTextStarted = true,
                elapsedSeconds = 19,
                dismissed = false,
                gameOpen = false,
            ),
        )
        assertFalse(
            "после Не сейчас подсказка не повторяется в этом же ожидании",
            hostWaitGameOfferVisible(
                enabled = true,
                waiting = true,
                streamingTextStarted = true,
                elapsedSeconds = 21,
                dismissed = true,
                gameOpen = false,
            ),
        )
        assertFalse(
            "без ожидания подсказка ожидания не показывается",
            hostWaitGameOfferVisible(
                enabled = true,
                waiting = false,
                streamingTextStarted = false,
                elapsedSeconds = 60,
                dismissed = false,
                gameOpen = false,
            ),
        )
        assertFalse(
            "плашка не соседствует с предложением игры",
            hostWaitGameOfferVisible(
                enabled = true, waiting = true, streamingTextStarted = true,
                elapsedSeconds = 60, dismissed = false, gameOpen = false,
                noticeVisible = true, recentlyFinished = false,
            ),
        )
        assertFalse(
            "сразу после завершённого ответа предложение игры не показывается",
            hostWaitGameOfferVisible(
                enabled = true, waiting = true, streamingTextStarted = true,
                elapsedSeconds = 60, dismissed = false, gameOpen = false,
                noticeVisible = false, recentlyFinished = true,
            ),
        )
    }

    @Test
    fun idleOfferAppearsAfterFortyFiveSecondsOnlyInQuietConversation() {
        assertEquals(45, IDLE_GAME_OFFER_SECONDS)
        fun idle(
            idleSeconds: Int = 45,
            hasMessages: Boolean = true,
            waiting: Boolean = false,
            hasDraft: Boolean = false,
            enabled: Boolean = true,
            suppressed: Boolean = false,
            gameOpen: Boolean = false,
        ) = idleGameOfferVisible(
            enabled = enabled,
            idleSeconds = idleSeconds,
            hasMessages = hasMessages,
            waiting = waiting,
            hasDraft = hasDraft,
            suppressed = suppressed,
            gameOpen = gameOpen,
        )

        assertFalse(idle(idleSeconds = 44))
        assertTrue(idle(idleSeconds = 45))
        assertFalse("пустой чат без переписки не предлагает игру", idle(hasMessages = false))
        assertFalse("во время ожидания ответа работает другой триггер", idle(waiting = true))
        assertFalse("пока пользователь печатает, игра не предлагается", idle(hasDraft = true))
        assertFalse("пока история недоступна, игра не предлагается", idle(enabled = false))
        assertFalse("после отказа идёт пауза", idle(suppressed = true))
        assertFalse("уже открытая игра не дублируется", idle(gameOpen = true))
        assertFalse(
            "idle-предложение не показывается вместе с плашкой",
            idleGameOfferVisible(
                enabled = true, idleSeconds = 120, hasMessages = true, waiting = false,
                hasDraft = false, suppressed = false, gameOpen = false, noticeVisible = true,
            ),
        )
        assertFalse(
            "idle-предложение не показывается сразу после ответа",
            idleGameOfferVisible(
                enabled = true, idleSeconds = 120, hasMessages = true, waiting = false,
                hasDraft = false, suppressed = false, gameOpen = false, recentlyFinished = true,
            ),
        )
    }

    @Test
    fun cooldownAndElapsedKeepRepeatOffersCalm() {
        val now = 1_000_000L
        assertEquals(now + 10 * 60 * 1000L, suppressGameUntil(now))
        assertTrue(cooldownActive(now + 1, suppressGameUntil(now)))
        assertTrue(cooldownActive(suppressGameUntil(now) - 1, suppressGameUntil(now)))
        assertFalse(cooldownActive(suppressGameUntil(now), suppressGameUntil(now)))
        assertFalse(cooldownActive(suppressGameUntil(now) + 1, suppressGameUntil(now)))

        assertEquals(0, elapsedSecondsSince(nowMs = 500, startMs = 1_000))
        assertEquals(45, elapsedSecondsSince(nowMs = 46_000, startMs = 1_000))
        assertEquals(60_000L, GAME_SUPPRESS_AFTER_FINISH_MS)
        assertEquals("notice duration is exactly five seconds", 5_000L, ARRIVED_NOTICE_MS)
        val pauseUntil = suppressGameAfterFinishUntil(now)
        assertTrue("pause is active right after finish", finishedSuppressionActive(now, pauseUntil))
        assertTrue("pause is active at 59s", finishedSuppressionActive(now + 59_000L, pauseUntil))
        assertFalse("pause expires at exactly 60s", finishedSuppressionActive(now + 60_000L, pauseUntil))
        assertFalse("pause stays expired after 60s without interaction", finishedSuppressionActive(now + 61_000L, pauseUntil))
        val until = suppressGameAfterFinishUntil(now)
        assertEquals(now + 60_000L, until)
        assertTrue(finishedSuppressionActive(now, until))
        assertTrue(finishedSuppressionActive(until - 1, until))
        assertFalse(finishedSuppressionActive(until, until))
        assertTrue(gameOfferSuppressed(noticeVisible = true, recentlyFinished = false))
        assertTrue(gameOfferSuppressed(noticeVisible = false, recentlyFinished = true))
        assertFalse(gameOfferSuppressed(noticeVisible = false, recentlyFinished = false))
    }

    @Test
    fun openGameClosesWhenAnswerComesOrChatChanges() {
        assertTrue(waitGameAutoClose(gameOpen = true, gameInWait = true, waiting = false))
        assertFalse(waitGameAutoClose(gameOpen = true, gameInWait = true, waiting = true))
        assertFalse("игра из бездействия не закрывается правилом ожидания", waitGameAutoClose(gameOpen = true, gameInWait = false, waiting = false))
        assertFalse(waitGameAutoClose(gameOpen = false, gameInWait = true, waiting = false))

        var round = GameRules.start(seed = 42L, best = 1)
        val solution = GameSolver.shortestSolution(round.level).orEmpty()
        solution.take(2).forEach { dir -> round = GameRules.move(round, dir) }
        val closedMidRound = GameRules.finish(round)
        assertFalse(closedMidRound.playing)
        assertEquals(maxOf(1, closedMidRound.carrotsGot), closedMidRound.best)

        val miniGame = File(uiDir, "MiniGame.kt").readText()
        assertTrue("закрытие посреди раунда сохраняет лучший счёт", miniGame.contains("stats.recordBest(finished.best)"))
        assertTrue("панель игры сохраняет рекорд при исчезновении", miniGame.contains("DisposableEffect(Unit)"))
        val host = File(uiDir, "GameOffer.kt").readText()
        assertFalse("хост не закрывает игру ожидания вторым эффектом", host.contains("waitGameAutoClose(gameOpen, gameInWait, waiting)"))
        val owner = File(uiDir, "ConversationScreen.kt").readText()
        assertTrue("владелец экрана делегирует завершение TurnOwner", owner.contains("TurnOwner.reduce(turnState, turnInput)"))
        assertTrue("ключ эффекта берётся из TurnOwner.effectKey", owner.contains("TurnOwner.effectKey(turnInput)"))
    }

    @Test
    fun easterEggIsWiredAboveInputAndUsesExistingGame() {
        val input = File(uiDir, "ChatInput.kt").readText()
        assertTrue("хост пасхалки подключён к полю ввода", input.contains("ChatGameEasterEgg("))
        assertTrue("ввод не тронут: отправка на месте", input.contains("if (controls.canSend) chat.sendMessage(key, sessionId)"))

        val host = File(uiDir, "GameOffer.kt").readText()
        assertTrue("используется существующая мини-игра", host.contains("CarrotCatchGame("))
        assertTrue("используется заметная плашка прихода ответа", host.contains("AnswerArrivedNotice("))
        assertFalse("хост больше не решает плашку сам", host.contains("arrivalNoticeVisible("))
        assertFalse(
            "хост показывает плашку только по внешнему флагу noticeVisible",
            host.contains("arrivedNotice = true"),
        )
        assertTrue("хост получает единый TurnUi снаружи", host.contains("turnUi: TurnUi"))
        assertTrue("хост строит презентацию по TurnUi и тикающему времени", host.contains("val host = hostUi(turnUi, nowMs)"))
        assertTrue("хост использует общий тикер", host.contains("val nowMs = rememberTickingNowMs()"))
        assertTrue("хост сбрасывает старт ожидания при смене чата", host.contains("remember(chatKey) { mutableStateOf<Long?>(null) }"))
        assertTrue("хост сбрасывает старт бездействия при смене чата", host.contains("remember(chatKey) { mutableStateOf(System.currentTimeMillis()) }"))
        assertTrue("хост сбрасывает отказ от игры при смене чата", host.contains("rememberSaveable(chatKey) { mutableStateOf(false) }"))
        assertTrue("хост сбрасывает паузу отказа при смене чата", host.contains("rememberSaveable(chatKey) { mutableStateOf(0L) }"))
        assertFalse("у хоста нет собственного цикла тика", host.contains("while (true)"))
        assertFalse("хост не принимает замороженный noticeVisible", host.contains("noticeVisible: Boolean"))
        assertFalse("хост не принимает отдельный finishedSuppressUntil", host.contains("finishedSuppressUntil"))
        assertTrue("хост прокидывает флаг плашки в правила предложений", host.contains("noticeVisible = noticeVisible"))
        assertTrue("хост вычисляет паузу по живому времени тика", host.contains("finishPauseActiveAt(nowMs, turnUi.pauseUntilMs)"))
        assertTrue("хост прокидывает живую паузу в правила предложений", host.contains("recentlyFinished = liveRecentlyFinished"))
        assertTrue("хост подавляет предложения через общее правило", host.contains("gameOfferSuppressed(noticeVisible, liveRecentlyFinished)"))
        assertTrue("плашка хоста истекает по дедлайну TurnsUi", hostUi(TurnUi(noticeUntilMs = 5_000L), 4_999L).noticeVisible)
        assertFalse("плашка хоста гаснет в точности на дедлайне", hostUi(TurnUi(noticeUntilMs = 5_000L), 5_000L).noticeVisible)
        assertTrue("хост показывает временную плашку владельца", host.contains("HostRenderMode.NOTICE -> {"))
        assertTrue("ветка плашки выбирается чистой функцией", hostUi(TurnUi(noticeUntilMs = 5_000L), 100L).let { hostRenderMode(it, waitOffer = false, idleOffer = false) } == HostRenderMode.NOTICE)
        assertTrue("игра важнее плашки в выборе ветки", hostRenderMode(hostUi(TurnUi(gameOpen = true, noticeUntilMs = 5_000L), 100L), waitOffer = true, idleOffer = true) == HostRenderMode.GAME)
        assertTrue("хост закрывает игру ожидания только через владельца при активности", host.contains("onGameOpenChange(false, false)"))
        assertFalse("хост больше не закрывает игру вторым эффектом", host.contains("waitGameAutoClose(gameOpen, gameInWait, waiting)"))
        val conversation = File(uiDir, "ConversationScreen.kt").readText()
        assertTrue(
            "TurnOwner решает плашку через единственную arrivalNoticeVisible по захваченному флагу игры",
            File(uiDir, "WaitLogic.kt").readText().contains("arrivalNoticeVisible("),
        )
        assertEquals("определение и один вызов решения о плашке в чистом владельце", 2, countOccurrences(File(uiDir, "WaitLogic.kt").readText(), "arrivalNoticeVisible("))
        assertTrue("экран делегирует решение плашки владельцу", conversation.contains("TurnOwner.reduce(turnState, turnInput)"))
        assertTrue("ожидание считается по времени сообщения", host.contains("streamingAssistant?.timestampMs"))
        assertTrue("бездействие сбрасывается по активности", host.contains("activitySignature"))
        assertFalse("никаких эмодзи", host.contains("\uD83E\uDD52"))
        assertFalse("в хосте нет жёстко заданных русских строк", Regex("\"[^\"]*[А-Яа-яЁё][^\"]*\"").containsMatchIn(host))

        val waitCard = File(uiDir, "WaitCard.kt").readText()
        assertTrue("карточка ожидания использует общее правило подсказки", waitCard.contains("waitGameOfferVisible("))
        assertTrue("морковка в карточке дышит только при ожидании", waitCard.contains("CarrotBreath.isActive(waiting, animationsEnabled)"))

        val all = entries()
        assertTrue(all.containsKey("chat_game_idle_title"))
        assertTrue(all.containsKey("chat_game_idle_text"))
        assertTrue(all.containsKey("chat_game_offer_title"))
        assertTrue(all.containsKey("chat_game_play"))
        assertTrue(all.containsKey("chat_game_dismiss"))
        listOf("chat_game_idle_title", "chat_game_idle_text").forEach { name ->
            val value = all[name].orEmpty()
            assertTrue(name + " must be Russian", value.any { it in 'А'..'я' || it == 'Ё' || it == 'ё' })
            assertFalse(name + " must not contain Latin", Regex("[A-Za-z]").containsMatchIn(value))
        }

        listOf("WaitLogic.kt", "WaitCard.kt", "GameOffer.kt", "ChatInput.kt").forEach { name ->
            val lines = File(uiDir, name).readLines().size
            assertTrue(name + " is too long: " + lines, lines <= 500)
        }
    }
}
