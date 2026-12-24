package ru.thepirate.bunny.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.thepirate.bunny.data.MessageOutcome

class WaitExperienceTest {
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
        assertEquals(5_000L, ARRIVED_NOTICE_MS)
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
    }

    @Test
    fun answerFinishRulesDriveNoticeAndGameClose() {
        assertTrue(gameVisibleWhileWaiting(streaming = true, gameOpen = true))
        assertFalse(gameVisibleWhileWaiting(streaming = true, gameOpen = false))
        assertFalse(gameVisibleWhileWaiting(streaming = false, gameOpen = true))
        assertFalse(finishWaitingGame(gameOpen = true).gameOpen)
        assertFalse(finishWaitingGame(gameOpen = false).gameOpen)

        assertTrue(
            "open-game success shows the notice",
            arrivalNoticeVisible(
                gameOpen = true, outcome = MessageOutcome.DONE, hasText = true,
                streaming = false, isLatest = true, preparing = false,
            ),
        )
        assertFalse(
            "no-game success hides the notice",
            arrivalNoticeVisible(
                gameOpen = false, outcome = MessageOutcome.DONE, hasText = true,
                streaming = false, isLatest = true, preparing = false,
            ),
        )
        assertFalse(
            "historical success hides the notice",
            arrivalNoticeVisible(
                gameOpen = true, outcome = MessageOutcome.DONE, hasText = true,
                streaming = false, isLatest = false, preparing = false,
            ),
        )
        assertFalse(
            "empty success hides the notice",
            arrivalNoticeVisible(
                gameOpen = true, outcome = MessageOutcome.DONE, hasText = false,
                streaming = false, isLatest = true, preparing = false,
            ),
        )
        assertFalse(
            "streaming hides the notice",
            arrivalNoticeVisible(
                gameOpen = true, outcome = MessageOutcome.DONE, hasText = true,
                streaming = true, isLatest = true, preparing = false,
            ),
        )
        assertFalse(
            "preparing hides the notice",
            arrivalNoticeVisible(
                gameOpen = true, outcome = MessageOutcome.DONE, hasText = true,
                streaming = false, isLatest = true, preparing = true,
            ),
        )
        assertFalse(
            "failed outcome hides the notice",
            arrivalNoticeVisible(
                gameOpen = true, outcome = MessageOutcome.FAILED, hasText = true,
                streaming = false, isLatest = true, preparing = false,
            ),
        )

        assertFalse(
            "RC split update: streaming finished but sending still true is not finished",
            answerFinished(
                listOf(AnswerSnapshot("a1", "assistant", streaming = false, MessageOutcome.DONE, hasText = true)),
                sending = true,
            ),
        )
        assertTrue(
            "cloud atomic finish: not sending and not streaming is finished",
            answerFinished(
                listOf(AnswerSnapshot("a1", "assistant", streaming = false, MessageOutcome.DONE, hasText = true)),
                sending = false,
            ),
        )
        assertFalse(
            "streaming answer is not finished",
            answerFinished(
                listOf(AnswerSnapshot("a1", "assistant", streaming = true, null, hasText = false)),
                sending = false,
            ),
        )
        assertFalse("empty history has no finished answer", answerFinished(emptyList(), sending = false))

        val finishedSnapshots = listOf(AnswerSnapshot("a1", "assistant", streaming = false, MessageOutcome.DONE, hasText = true))
        assertFalse(
            "seeded history answer is not a new finish",
            isNewFinish(seedFinishTracking(finishedSnapshots, sending = false), finishedSnapshots, sending = false),
        )
        assertFalse("unseeded tracking never fires", isNewFinish(FinishTracking(), finishedSnapshots, sending = false))
        val seededIdle = seedFinishTracking(finishedSnapshots, sending = true)
        assertFalse(
            "seeded while busy: unchanged snapshots are not finished yet",
            isNewFinish(seededIdle, finishedSnapshots, sending = true),
        )
        val afterBusy = handledAfterFinish(seededIdle, finishedSnapshots, sending = false)
        assertTrue(
            "snapshots неизменны, sending true->false: isNewFinish видит завершение до обработки",
            isNewFinish(seededIdle, finishedSnapshots, sending = false),
        )
        assertFalse("обработанное завершение не срабатывает второй раз", isNewFinish(afterBusy, finishedSnapshots, sending = false))
        assertEquals("handled key is the finished answer id", "a1", afterBusy.handledKey)
        assertTrue("seeded flag is stored", afterBusy.seeded)
    }

    @Test
    fun turnOwnerSequencesCoverNoticePauseAndGameClose() {
        fun snap(id: String, streaming: Boolean) =
            AnswerSnapshot(id, "assistant", streaming, MessageOutcome.DONE, hasText = true)
        fun input(snapshots: List<AnswerSnapshot>, sending: Boolean, nowMs: Long, ready: Boolean = true) =
            TurnInput(snapshots, sending, ready, latestId = "a1", preparing = false, nowMs = nowMs)
        val history = listOf(snap("a1", false))
        val busy = input(history, sending = true, nowMs = 1_000)
        val historyState = TurnOwner.reduce(TurnState(), input(history, sending = false, nowMs = 1_000))
        val seededHistory = TurnOwner.reduce(historyState, input(history, sending = false, nowMs = 2_000))
        assertEquals("history finish does not arm pause", 0L, seededHistory.pauseUntilMs)
        assertEquals("history finish arms no notice window", 0L, seededHistory.noticeUntilMs)
        assertFalse("history finish shows no notice on ticking time", noticeVisibleAt(2_000L, seededHistory.noticeUntilMs))
        assertFalse(
            "history finish suppresses no offer",
            offerSuppressedAt(2_000L, seededHistory.noticeUntilMs, seededHistory.pauseUntilMs),
        )

        val openWait = TurnOwner.openGame(seededHistory, inWait = true)
        val busyFinish = input(history, sending = true, nowMs = 3_000)
        val fresh = listOf(snap("a2", false))
        val busyFresh = input(fresh, sending = true, nowMs = 3_000)
        val stillBusy = TurnOwner.reduce(openWait, busyFinish)
        val busyFreshState = TurnOwner.reduce(stillBusy, busyFresh)
        assertTrue("game stays open while sending", stillBusy.gameOpen && stillBusy.gameInWait)

        val doneInput = TurnInput(fresh, sending = false, historySeedReady = true, latestId = "a2", preparing = false, nowMs = 4_000)
        val doneState = TurnOwner.reduce(busyFreshState, doneInput)
        assertEquals("pause armed at finish", 4_000L + GAME_SUPPRESS_AFTER_FINISH_MS, doneState.pauseUntilMs)
        assertFalse("gameInWait cleared at finish", doneState.gameInWait)
        assertFalse("gameOpen cleared at finish", doneState.gameOpen)
        assertEquals("notice window armed at finish", 4_000L + 5_000L, doneState.noticeUntilMs)
        assertTrue("notice visible at finish on ticking time", noticeVisibleAt(4_000L, doneState.noticeUntilMs))
        assertTrue("notice visible at +4999ms", noticeVisibleAt(4_000L + 4_999L, doneState.noticeUntilMs))
        assertFalse("notice expires at +5000ms", noticeVisibleAt(4_000L + ARRIVED_NOTICE_MS, doneState.noticeUntilMs))
        val doneAgain = TurnOwner.reduce(doneState, doneInput)
        assertEquals("finish handled once", doneState.pauseUntilMs, doneAgain.pauseUntilMs)
        assertEquals("finish handled once keeps notice window", doneState.noticeUntilMs, doneAgain.noticeUntilMs)

        val noGameSeeded = TurnOwner.reduce(TurnState(), busy)
        val noGameBusy = TurnOwner.reduce(noGameSeeded, busyFresh)
        assertFalse("busy step keeps game closed without opened game", noGameBusy.gameOpen)
        val noGameState = TurnOwner.reduce(noGameBusy, doneInput)
        assertEquals("ordinary finish still arms pause", 4_000L + GAME_SUPPRESS_AFTER_FINISH_MS, noGameState.pauseUntilMs)
        assertEquals("ordinary finish without wait game shows no notice window", 0L, noGameState.noticeUntilMs)
        assertTrue("ordinary finish pause active at +59999ms", finishPauseActiveAt(4_000L + 59_999L, noGameState.pauseUntilMs))
        assertFalse("ordinary finish pause expires at +60000ms", finishPauseActiveAt(4_000L + GAME_SUPPRESS_AFTER_FINISH_MS, noGameState.pauseUntilMs))
        assertTrue("offer suppressed at +4999ms while notice lives", offerSuppressedAt(4_000L + 4_999L, doneState.noticeUntilMs, doneState.pauseUntilMs))
        assertTrue("offer still suppressed at +5000ms by finish pause alone", offerSuppressedAt(4_000L + 5_000L, doneState.noticeUntilMs, doneState.pauseUntilMs))
        assertFalse("offer unsuppressed after pause expiry", offerSuppressedAt(4_000L + GAME_SUPPRESS_AFTER_FINISH_MS, doneState.noticeUntilMs, doneState.pauseUntilMs))

        assertTrue("effect key changes when only sending changes", TurnOwner.effectKey(busyFresh) != TurnOwner.effectKey(doneInput))
        assertEquals("same snapshots in key", TurnOwner.effectKey(busyFresh).first, TurnOwner.effectKey(doneInput).first)
        assertTrue("sending is in effect key", TurnOwner.effectKey(busyFresh).second.first != TurnOwner.effectKey(doneInput).second.first)
    }

    @Test
    fun presentationDeadlinesExpireWithoutInteraction() {
        val noticeUntil = 10_000L
        val pauseUntil = 70_000L
        assertTrue(noticeVisibleAt(9_999L, noticeUntil))
        assertFalse(noticeVisibleAt(10_000L, noticeUntil))
        assertTrue(finishPauseActiveAt(69_999L, pauseUntil))
        assertFalse(finishPauseActiveAt(70_000L, pauseUntil))
        assertTrue(offerSuppressedAt(9_999L, noticeUntil, pauseUntil))
        assertTrue("pause alone still suppresses after notice ends", offerSuppressedAt(10_000L, noticeUntil, pauseUntil))
        assertFalse(offerSuppressedAt(70_000L, noticeUntil, pauseUntil))
    }
}
