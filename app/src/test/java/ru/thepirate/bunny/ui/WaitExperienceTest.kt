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
        assertFalse("streaming hides the notice", arrivalNoticeVisible(gameOpen = true, outcome = MessageOutcome.DONE, hasText = true, streaming = true, isLatest = true, preparing = false))
        assertFalse("preparing hides the notice", arrivalNoticeVisible(gameOpen = true, outcome = MessageOutcome.DONE, hasText = true, streaming = false, isLatest = true, preparing = true))
        assertFalse("failed outcome hides the notice", arrivalNoticeVisible(gameOpen = true, outcome = MessageOutcome.FAILED, hasText = true, streaming = false, isLatest = true, preparing = false))
        assertTrue("conversation captures the open flag before closing", conversation.contains("val wasGameOpen = gameOpen"))
        assertTrue("conversation closes the game from the captured flag", conversation.contains("finishWaitingGame(wasGameOpen)"))
        assertTrue(
            "conversation decides the notice from the captured flag",
            conversation.contains("arrivalNoticeVisible(wasGameOpen, message.outcome, text.isNotBlank(), message.streaming, isLatest, preparing)"),
        )
        assertFalse("notice must not use the reset flag", conversation.contains("arrivalNoticeVisible(gameOpen,"))
        val captureAt = conversation.indexOf("val wasGameOpen = gameOpen")
        val closeAt = conversation.indexOf("gameOpen = next.gameOpen")
        val decideAt = conversation.indexOf("arrivalNoticeVisible(wasGameOpen,")
        assertTrue("open flag captured before the game closes", captureAt >= 0 && closeAt > captureAt)
        assertTrue("decision made from the captured flag", decideAt > captureAt)
        assertEquals("notice latched exactly once", 1, countOccurrences(conversation, "answerArrived = true"))
        assertFalse("notice must not come from presentation alone", conversation.contains("presentation.answerArrived"))
        assertFalse("conversation must not set the notice directly", conversation.contains("next.answerArrived"))
        assertEquals("one notice decision in conversation", 1, countOccurrences(conversation, "arrivalNoticeVisible("))
        assertEquals("one notice rendering in conversation", 1, countOccurrences(conversation, "AnswerArrivedNotice("))
        val gateAt = conversation.indexOf("if (answerArrived)")
        val renderAt = conversation.indexOf("AnswerArrivedNotice(")
        assertTrue("notice rendered only behind the latch gate", gateAt >= 0 && renderAt > gateAt)
    }

}
