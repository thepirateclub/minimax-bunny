package ru.thepirate.bunny.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.thepirate.bunny.data.MessageOutcome
import java.io.File

class WaitExperienceTest {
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

    private fun msConstant(name: String): Long {
        val text = File(uiDir, "WaitLogic.kt").readText()
        return Regex("(?:val|const val) " + Regex.escape(name) + " = ([0-9_]+)L")
            .find(text)?.groupValues?.get(1)?.replace("_", "")?.toLong()
            ?: error(name + " not found")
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
    fun averageIsHiddenBeforeFirstRecordedReply() {
        assertEquals(null, waitAverageMs(null))
        assertEquals(null, waitAverageMs(0L))
        assertEquals(null, waitAverageMs(-5L))
        assertEquals(38_000L, waitAverageMs(38_000L))

        val el = "Идёт 0:12"
        val withUnknown = waitMetricsLine(el, null, " · ")
        assertEquals(el, withUnknown)
        assertFalse(withUnknown.contains("·"))
        assertFalse(withUnknown.contains("Среднее"))
        assertEquals(el, waitMetricsLine(el, "  ", " · "))
    }

    @Test
    fun metricsLineIsShortAndOneLine() {
        val line = waitMetricsLine("Идёт 0:12", "Обычно 38 с", " · ")
        assertEquals("Идёт 0:12 · Обычно 38 с", line)
        assertFalse(line.contains("\n"))
        assertTrue("metrics line must stay short", line.length <= 32)

        val all = entries()
        assertTrue(all.containsKey("chat_wait_elapsed"))
        assertTrue(all.containsKey("chat_wait_average"))
        assertTrue(all.containsKey("chat_wait_separator"))
        assertFalse(all.containsKey("chat_wait_average_unknown"))
        val elapsed = all["chat_wait_elapsed"].orEmpty()
        val average = all["chat_wait_average"].orEmpty()
        assertTrue("elapsed template must be short", elapsed.length <= 16)
        assertTrue("average template must be short", average.length <= 18)
        assertFalse("no long explanation", average.contains("ответ за"))
        assertFalse("no long explanation", average.contains("Среднее"))

        val arrivalTitle = all["chat_answer_arrived_title"].orEmpty()
        val arrivalText = all["chat_answer_arrived_text"].orEmpty()
        assertTrue(arrivalTitle.isNotBlank() && arrivalText.isNotBlank())
        assertTrue((arrivalTitle + arrivalText).any { it in 'А'..'я' || it == 'Ё' || it == 'ё' })
    }

    @Test
    fun carrotBreathesOnlyWhileWaitingAndAnimationsEnabled() {
        assertTrue(CarrotBreath.isActive(waiting = true, animationsEnabled = true))
        assertFalse(CarrotBreath.isActive(waiting = false, animationsEnabled = true))
        assertFalse(CarrotBreath.isActive(waiting = true, animationsEnabled = false))
        assertFalse(CarrotBreath.isActive(waiting = false, animationsEnabled = false))

        assertEquals(CarrotBreath.MIN_SCALE, CarrotBreath.scale(0f, true, true), 0.0001f)
        assertEquals(CarrotBreath.MAX_SCALE, CarrotBreath.scale(1f, true, true), 0.0001f)
        assertEquals(1f, CarrotBreath.scale(0.5f, false, true), 0.0001f)
        assertEquals(1f, CarrotBreath.scale(0.5f, true, false), 0.0001f)
        assertEquals(1f, CarrotBreath.scale(2f, false, false), 0.0001f)

        assertTrue(isWaitingAnswer("assistant", streaming = true))
        assertFalse(isWaitingAnswer("assistant", streaming = false))
        assertFalse(isWaitingAnswer("user", streaming = true))

        val card = File(uiDir, "WaitCard.kt").readText()
        assertTrue("waiting card must use vector carrot", card.contains("ChatIcons.Carrot"))
        assertTrue("must respect disabled system animations", card.contains("ValueAnimator.areAnimatorsEnabled()"))
        assertFalse("no carrot emoji", card.contains("🥕"))
        val game = File(uiDir, "MiniGame.kt").readText()
        assertFalse("no carrot emoji in game", game.contains("🥕"))
        val allStrings = stringsFile.readText()
        assertFalse("no carrot emoji in strings", allStrings.contains("🥕"))
        val waitStrings = entries().filterKeys { it.startsWith("chat_wait") || it.startsWith("chat_game") }
        waitStrings.forEach { (name, value) ->
            assertFalse("no fake percent in " + name, value.contains("процент", ignoreCase = true))
            assertFalse("no invented average text in " + name, value.contains("Среднее время"))
        }
    }

    @Test
    fun gameClosesAutomaticallyWhenAnswerIsReady() {
        assertTrue(gameVisibleWhileWaiting(streaming = true, gameOpen = true))
        assertFalse(gameVisibleWhileWaiting(streaming = true, gameOpen = false))
        assertFalse(gameVisibleWhileWaiting(streaming = false, gameOpen = true))

        val done = finishWaitingGame(gameOpen = true)
        assertFalse(done.gameOpen)

        val failed = finishWaitingGame(gameOpen = true)
        assertFalse(failed.gameOpen)

        val stopped = finishWaitingGame(gameOpen = true)
        assertFalse(stopped.gameOpen)

        val notPlaying = finishWaitingGame(gameOpen = false)
        assertFalse(notPlaying.gameOpen)

        val emptyDone = finishWaitingGame(gameOpen = true)
        assertFalse(emptyDone.gameOpen)

        val waitLogic = File(uiDir, "WaitLogic.kt").readText()
        assertFalse("dead answerArrived field must be gone", waitLogic.contains("val answerArrived"))
        assertEquals("one notice decision definition", 1, countOccurrences(waitLogic, "fun arrivalNoticeVisible("))

        val conversation = File(uiDir, "ConversationScreen.kt").readText()
        val openGameNotice = arrivalNoticeVisible(gameOpen = true, outcome = MessageOutcome.DONE, hasText = true, streaming = false, isLatest = true, preparing = false)
        assertTrue("open-game success shows the notice", openGameNotice)
        assertFalse("no-game success hides the notice", arrivalNoticeVisible(gameOpen = false, outcome = MessageOutcome.DONE, hasText = true, streaming = false, isLatest = true, preparing = false))
        assertFalse("historical success hides the notice", arrivalNoticeVisible(gameOpen = true, outcome = MessageOutcome.DONE, hasText = true, streaming = false, isLatest = false, preparing = false))
        assertFalse("empty success hides the notice", arrivalNoticeVisible(gameOpen = true, outcome = MessageOutcome.DONE, hasText = false, streaming = false, isLatest = true, preparing = false))
        assertFalse("RC split update: streaming finished but sending still true is not finished", answerFinished(listOf(AnswerSnapshot("a1", "assistant", streaming = false, MessageOutcome.DONE, hasText = true)), sending = true))
        assertTrue("cloud atomic finish: not sending and not streaming is finished", answerFinished(listOf(AnswerSnapshot("a1", "assistant", streaming = false, MessageOutcome.DONE, hasText = true)), sending = false))
        assertFalse("streaming answer is not finished", answerFinished(listOf(AnswerSnapshot("a1", "assistant", streaming = true, null, hasText = false)), sending = false))
        assertFalse("empty history has no finished answer", answerFinished(emptyList(), sending = false))
        val finishedSnapshots = listOf(AnswerSnapshot("a1", "assistant", streaming = false, MessageOutcome.DONE, hasText = true))
        assertFalse("seeded history answer is not a new finish", isNewFinish(seedFinishTracking(finishedSnapshots, sending = false), finishedSnapshots, sending = false))
        val unseeded = FinishTracking()
        assertFalse("unseeded tracking never fires", isNewFinish(unseeded, finishedSnapshots, sending = false))
        val seededIdle = seedFinishTracking(finishedSnapshots, sending = true)
        assertFalse("seeded while busy: unchanged snapshots are not finished yet", isNewFinish(seededIdle, finishedSnapshots, sending = true))
        val afterBusy = handledAfterFinish(seededIdle, finishedSnapshots, sending = false)
        assertTrue("snapshots неизменны, sending true->false: isNewFinish видит завершение до обработки", isNewFinish(seededIdle, finishedSnapshots, sending = false))
        assertFalse("обработанное завершение не срабатывает второй раз", isNewFinish(afterBusy, finishedSnapshots, sending = false))
        assertEquals("handled key is the finished answer id", "a1", afterBusy.handledKey)
        assertTrue("seeded flag is stored", afterBusy.seeded)
        assertFalse("streaming hides the notice", arrivalNoticeVisible(gameOpen = true, outcome = MessageOutcome.DONE, hasText = true, streaming = true, isLatest = true, preparing = false))
        assertFalse("preparing hides the notice", arrivalNoticeVisible(gameOpen = true, outcome = MessageOutcome.DONE, hasText = true, streaming = false, isLatest = true, preparing = true))
        assertFalse("failed outcome hides the notice", arrivalNoticeVisible(gameOpen = true, outcome = MessageOutcome.FAILED, hasText = true, streaming = false, isLatest = true, preparing = false))
        assertTrue("conversation delegates finish handling to TurnOwner", conversation.contains("TurnOwner.reduce(turnState, turnInput)"))
        assertTrue("conversation effect key is the owner key", conversation.contains("TurnOwner.effectKey(turnInput)"))
        assertFalse("conversation does not render a permanent notice itself", conversation.contains("AnswerArrivedNotice("))
        assertFalse("owner does not pass a stale one-shot pause flag", conversation.contains("recentlyFinished = finishedSuppressionActive"))
        assertFalse("no second game closer in assistant message", conversation.contains("finishWaitingGame(gameOpen)"))
        assertTrue("pure new-finish rule is delegated inside TurnOwner", File(uiDir, "WaitLogic.kt").readText().contains("isNewFinish(tracking, input.snapshots, input.sending)"))
        assertTrue("owner suppresses offers through the timestamp instead of a stale flag", conversation.contains("turnUi = turnUi"))
        assertTrue("turn state resets per chat without saveable holder", conversation.contains("remember(chatKey) { mutableStateOf(TurnState()) }"))
        assertFalse("turn state is not saveable without saver", conversation.contains("rememberSaveable(chatKey) { mutableStateOf(TurnState()) }"))
        val waitCard = File(uiDir, "WaitCard.kt").readText()
        assertTrue("wait card panel comes from the pure presentation model", waitCard.contains("visible = cardUi.gamePanelVisible"))
        assertEquals("one wait card panel visibility site", 1, countOccurrences(waitCard, "cardUi.gamePanelVisible"))
        assertEquals("one shared ticker definition", 1, countOccurrences(waitCard, "fun rememberTickingNowMs()"))
        val hostFile = File(uiDir, "GameOffer.kt").readText()
        assertTrue("host uses the shared ticker", hostFile.contains("val nowMs = rememberTickingNowMs()"))
        assertFalse("host has no own ticker loop", hostFile.contains("while (true)"))
        assertTrue("host builds presentation from TurnUi", hostFile.contains("val host = hostUi(turnUi, nowMs)"))
        val rows = File(uiDir, "ConversationRows.kt").readText()
        assertTrue("rows do not render the arrival notice", rows.isEmpty() || !rows.contains("AnswerArrivedNotice("))
    }

    @Test
    fun turnOwnerSequencesCoverNoticePausePanelsAndSteps() {
        fun snap(id: String, streaming: Boolean) =
            AnswerSnapshot(id, "assistant", streaming, MessageOutcome.DONE, hasText = true)
        fun input(snapshots: List<AnswerSnapshot>, sending: Boolean, nowMs: Long, ready: Boolean = true) =
            TurnInput(snapshots, sending, ready, latestId = "a1", preparing = false, nowMs = nowMs)
        val history = listOf(snap("a1", false))
        val busy = input(history, sending = true, nowMs = 1_000)
        var historyState = TurnOwner.reduce(TurnState(), input(history, sending = false, nowMs = 1_000))
        val seededHistory = TurnOwner.reduce(historyState, input(history, sending = false, nowMs = 2_000))
        assertEquals("history finish does not arm pause", 0L, TurnOwner.ui(seededHistory, input(history, false, 2_000)).pauseUntilMs)
        assertEquals("history finish arms no notice window", 0L, TurnOwner.ui(seededHistory, input(history, false, 2_000)).noticeUntilMs)
        assertFalse("history finish shows no notice on ticking time", noticeVisibleAt(2_000L, TurnOwner.ui(seededHistory, input(history, false, 2_000)).noticeUntilMs))
        assertFalse("history finish suppresses no offer in wait card", waitCardUi(TurnOwner.ui(seededHistory, input(history, false, 2_000)), 2_000).offerSuppressed)
        val openWait = TurnOwner.openGame(seededHistory, inWait = true)
        val busyFinish = input(history, sending = true, nowMs = 3_000)
        val fresh = listOf(snap("a2", false))
        val busyFresh = input(fresh, sending = true, nowMs = 3_000)
        val stillBusy = TurnOwner.reduce(openWait, busyFinish)
        val busyFreshState = TurnOwner.reduce(stillBusy, busyFresh)
        assertTrue("game stays open while sending", hostUi(TurnOwner.ui(stillBusy, busyFinish), 3_000).gamePanelVisible)
        assertFalse("wait card does not duplicate host panel while sending", waitCardUi(TurnOwner.ui(stillBusy, busyFinish), 3_000).gamePanelVisible)
        val doneInput = TurnInput(fresh, sending = false, historySeedReady = true, latestId = "a2", preparing = false, nowMs = 4_000)
        val doneState = TurnOwner.reduce(busyFreshState, doneInput)
        val doneUi = TurnOwner.ui(doneState, doneInput)
        assertEquals("pause armed at finish", 4_000L + GAME_SUPPRESS_AFTER_FINISH_MS, doneUi.pauseUntilMs)
        assertFalse("gameInWait cleared at finish", doneState.gameInWait)
        assertFalse("gameOpen cleared at finish", doneState.gameOpen)
        assertFalse("no game in presentation at finish", doneUi.gameOpen)
        assertEquals("notice duration constant is exactly 5000ms", 5_000L, ARRIVED_NOTICE_MS)
        assertEquals("notice window armed at finish", 4_000L + 5_000L, doneUi.noticeUntilMs)
        assertEquals("notice duration literal in source is 5000ms", 5_000L, msConstant("ARRIVED_NOTICE_MS"))
        assertTrue("notice visible at finish on ticking time", noticeVisibleAt(4_000L, doneUi.noticeUntilMs))
        assertTrue("notice visible at +4999ms", noticeVisibleAt(4_000L + 4_999L, doneUi.noticeUntilMs))
        assertFalse("notice expires at +5000ms", noticeVisibleAt(4_000L + ARRIVED_NOTICE_MS, doneUi.noticeUntilMs))
        val doneAgain = TurnOwner.reduce(doneState, doneInput)
        assertEquals("finish handled once", doneUi.pauseUntilMs, TurnOwner.ui(doneAgain, doneInput).pauseUntilMs)
        assertFalse("notice expires at deadline", noticeVisibleAt(4_000L + ARRIVED_NOTICE_MS, TurnOwner.ui(doneAgain, doneInput).noticeUntilMs))
        assertEquals("finish handled once keeps notice window", doneUi.noticeUntilMs, TurnOwner.ui(doneAgain, doneInput).noticeUntilMs)
        val noGameSeeded = TurnOwner.reduce(TurnState(), busy)
        val noGameBusy = TurnOwner.reduce(noGameSeeded, busyFresh)
        assertFalse("busy step keeps game closed without opened game", TurnOwner.ui(noGameBusy, busyFresh).gameOpen)
        val noGameState = TurnOwner.reduce(noGameBusy, doneInput)
        assertEquals("ordinary finish still arms pause", 4_000L + GAME_SUPPRESS_AFTER_FINISH_MS, TurnOwner.ui(noGameState, doneInput).pauseUntilMs)
        assertEquals("ordinary finish without wait game shows no notice window", 0L, TurnOwner.ui(noGameState, doneInput).noticeUntilMs)
        assertTrue("ordinary finish pause active at +59999ms", finishPauseActiveAt(4_000L + 59_999L, TurnOwner.ui(noGameState, doneInput).pauseUntilMs))
        assertFalse("ordinary finish pause expires at +60000ms", finishPauseActiveAt(4_000L + GAME_SUPPRESS_AFTER_FINISH_MS, TurnOwner.ui(noGameState, doneInput).pauseUntilMs))
        assertTrue("effect key changes when only sending changes", TurnOwner.effectKey(busyFresh) != TurnOwner.effectKey(doneInput))
        assertEquals("same snapshots in key", TurnOwner.effectKey(busyFresh).first, TurnOwner.effectKey(doneInput).first)
        assertTrue("sending is in effect key", TurnOwner.effectKey(busyFresh).second.first != TurnOwner.effectKey(doneInput).second.first)
        val openTurn = TurnOwner.ui(openWait, busyFinish)
        assertTrue("host panel follows open game", hostUi(openTurn, 3_000).gamePanelVisible)
        assertFalse("wait card never duplicates the host panel in live chat", waitCardUi(openTurn, 3_000).gamePanelVisible)
        assertTrue("wait card panel only in standalone preview mode", waitCardUi(openTurn, 3_000, standaloneGamePanel = true).gamePanelVisible)
        assertTrue("offer suppressed at +4999ms while notice lives", offerSuppressedAt(4_000L + 4_999L, doneUi.noticeUntilMs, doneUi.pauseUntilMs))
        assertFalse("notice gone at +5000ms", noticeVisibleAt(4_000L + ARRIVED_NOTICE_MS, doneUi.noticeUntilMs))
        assertTrue("offer still suppressed at +5000ms by finish pause alone", offerSuppressedAt(4_000L + ARRIVED_NOTICE_MS, doneUi.noticeUntilMs, doneUi.pauseUntilMs))
        assertTrue("pause active at +59999ms", finishPauseActiveAt(4_000L + 59_999L, doneUi.pauseUntilMs))
        assertFalse("pause expires at exactly +60000ms", finishPauseActiveAt(4_000L + GAME_SUPPRESS_AFTER_FINISH_MS, doneUi.pauseUntilMs))
        assertFalse("offer unsuppressed after pause expiry", offerSuppressedAt(4_000L + GAME_SUPPRESS_AFTER_FINISH_MS, doneUi.noticeUntilMs, doneUi.pauseUntilMs))
        assertFalse("wait card panel hidden at finish", waitCardUi(doneUi, 4_000).gamePanelVisible)
        assertFalse("host panel hidden at finish", hostUi(doneUi, 4_000).gamePanelVisible)
    }

    @Test
    fun presentationDeadlinesExpireWithoutInteraction() {
        val turn = TurnUi(
            gameOpen = false,
            gameInWait = false,
            noticeUntilMs = 10_000L,
            pauseUntilMs = 70_000L,
            finishedKey = "a2",
        )
        assertTrue(noticeVisibleAt(9_999L, turn.noticeUntilMs))
        assertFalse(noticeVisibleAt(10_000L, turn.noticeUntilMs))
        assertTrue(finishPauseActiveAt(69_999L, turn.pauseUntilMs))
        assertFalse(finishPauseActiveAt(70_000L, turn.pauseUntilMs))
        assertTrue(offerSuppressedAt(9_999L, turn.noticeUntilMs, turn.pauseUntilMs))
        assertTrue("pause alone still suppresses after notice ends", offerSuppressedAt(10_000L, turn.noticeUntilMs, turn.pauseUntilMs))
        assertFalse(offerSuppressedAt(70_000L, turn.noticeUntilMs, turn.pauseUntilMs))
        assertFalse(hostUi(turn, 9_999L).gamePanelVisible)
        assertTrue(hostUi(turn, 9_999L).noticeVisible)
        assertFalse(hostUi(turn, 10_000L).noticeVisible)
        assertTrue(waitCardUi(turn, 10_000L).offerSuppressed)
        val open = turn.copy(gameOpen = true, gameInWait = true)
        assertTrue(hostUi(open, 10_000L).gamePanelVisible)
        assertFalse(waitCardUi(open, 10_000L).gamePanelVisible)
        assertTrue(waitCardUi(open, 10_000L, standaloneGamePanel = true).gamePanelVisible)
        assertEquals("single panel invariant in live chat", 1, listOf(hostUi(open, 10_000).gamePanelVisible, waitCardUi(open, 10_000).gamePanelVisible).count { it })
        assertEquals(0, listOf(hostUi(turn, 10_000).gamePanelVisible, waitCardUi(turn, 10_000, standaloneGamePanel = true).gamePanelVisible).count { it })
    }

    @Test
    fun stepsBlockInitialStateComesFromPureRule() {
        assertFalse("completed steps start collapsed", stepsBlockInitialExpanded(collapsedByDefault = true))
        assertTrue("live steps start expanded", stepsBlockInitialExpanded(collapsedByDefault = false))
        assertFalse(stepsVisibleOnSync(live = false, collapsedByDefault = true))
        assertTrue(stepsVisibleOnSync(live = true, collapsedByDefault = true))
    }

}
