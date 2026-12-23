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
        assertTrue("conversation owns the notice latch", conversation.contains("var arrivedNotice by"))
        assertTrue("conversation captures the open flag before closing", conversation.contains("val wasGameOpen = gameOpen"))
        assertTrue(
            "conversation decides the notice from the captured flag",
            conversation.contains("arrivalNoticeVisible(wasGameOpen && wasGameInWait, candidate?.outcome, candidate?.hasText ?: false, candidate?.streaming ?: true, candidate != null && candidate.id == state.messages.lastOrNull()?.id, candPreparing)"),
        )
        assertFalse("notice must not use the reset flag", conversation.contains("arrivalNoticeVisible(gameOpen,"))
        val captureAt = conversation.indexOf("val wasGameOpen = gameOpen")
        val closeAt = conversation.indexOf("gameOpen = false")
        val decideAt = conversation.indexOf("arrivalNoticeVisible(wasGameOpen && wasGameInWait,")
        assertTrue("open flag captured before the game closes", captureAt >= 0 && closeAt > captureAt)
        assertTrue("decision made from the captured flag", decideAt > captureAt)
        assertEquals("notice latched exactly once", 1, countOccurrences(conversation, "arrivedNotice = true"))
        assertFalse("per-message permanent notice is gone", conversation.contains("var answerArrived by"))
        assertFalse("conversation must not render the notice itself", conversation.contains("AnswerArrivedNotice("))
        assertEquals("one notice decision in conversation", 1, countOccurrences(conversation, "arrivalNoticeVisible("))
        assertTrue("temporary notice auto-hides", conversation.contains("delay(ARRIVED_NOTICE_MS)") && conversation.contains("arrivedNotice = false"))
        assertFalse("notice must not come from presentation alone", conversation.contains("presentation.answerArrived"))
        assertTrue("owner passes the latch to the input host", conversation.contains("noticeVisible = arrivedNotice"))
        assertTrue("owner passes the finish timestamp to the input host", conversation.contains("finishedSuppressUntil = finishedSuppressUntil"))
        assertFalse("owner must not pass a stale one-shot pause flag", conversation.contains("recentlyFinished = finishedSuppressionActive"))
        assertTrue("owner arms the pause after any finished answer", conversation.contains("finishedSuppressUntil = suppressGameAfterFinishUntil(System.currentTimeMillis())"))
        assertTrue("ключ эффекта включает sending для RC занятого диалога", conversation.contains("LaunchedEffect(chatKey, snapshots, state.sending, historySeedReady)"))
        assertFalse("ключ эффекта больше не зависит только от snapshots", conversation.contains("LaunchedEffect(chatKey, snapshots)"))
        assertTrue("owner seeds tracking from opened history", conversation.contains("seedFinishTracking(snapshots, state.sending)"))
        val ownerText = conversation.substring(conversation.indexOf("LaunchedEffect(chatKey, snapshots, state.sending, historySeedReady)"))
        assertFalse("no second game closer in assistant message", conversation.contains("finishWaitingGame(gameOpen)"))
        assertTrue("pure new-finish rule used by owner", conversation.contains("isNewFinish(finishTracking, snapshots, state.sending)"))
        assertTrue("owner marks the finish handled exactly once", conversation.contains("handledAfterFinish(finishTracking, snapshots, state.sending)"))
        assertTrue("owner suppresses offers inside the message list too", conversation.contains("suppressGameOffer = arrivedNotice || finishedSuppressionActive(System.currentTimeMillis(), finishedSuppressUntil)"))
        val waitCard = File(uiDir, "WaitCard.kt").readText()
        assertTrue("wait card suppresses its own game panel when host shows the game", waitCard.contains("visible = gameOpen && !suppressGamePanel"))
        assertTrue("conversation feeds the single host game into the wait card guard", conversation.contains("suppressGamePanel = gameOpen"))
        val rows = File(uiDir, "ConversationRows.kt").readText()
        assertTrue("owner is the only notice renderer in UI files", rows.isEmpty() || !rows.contains("AnswerArrivedNotice("))
    }

}
