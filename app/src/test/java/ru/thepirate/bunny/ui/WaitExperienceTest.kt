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

        val done = finishWaitingGame(gameOpen = true, outcome = MessageOutcome.DONE)
        assertFalse(done.gameOpen)
        assertTrue(done.answerArrived)

        val failed = finishWaitingGame(gameOpen = true, outcome = MessageOutcome.FAILED)
        assertFalse(failed.gameOpen)
        assertFalse(failed.answerArrived)

        val stopped = finishWaitingGame(gameOpen = true, outcome = MessageOutcome.STOPPED)
        assertFalse(stopped.gameOpen)
        assertFalse(stopped.answerArrived)

        val notPlaying = finishWaitingGame(gameOpen = false, outcome = MessageOutcome.DONE)
        assertFalse(notPlaying.gameOpen)
        assertFalse(notPlaying.answerArrived)

        val conversation = File(uiDir, "ConversationScreen.kt").readText()
        assertTrue(conversation.contains("finishWaitingGame"))
        assertTrue(conversation.contains("AnswerArrivedNotice"))
    }

    @Test
    fun gameScoreAndBestArePreservedWhenClosedEarly() {
        var round = CarrotRules.start(best = 0)
        repeat(5) { offset ->
            val target = round.target
            round = CarrotRules.catch(round, target, CarrotRules.nextTarget(target, offset))
        }
        assertEquals(5, round.score)
        val closed = CarrotRules.finish(round)
        assertFalse(closed.playing)
        assertEquals(5, closed.score)
        assertEquals(5, closed.best)

        val restarted = CarrotRules.restart(closed)
        assertEquals(0, restarted.score)
        assertEquals(15, restarted.timeLeft)
        assertEquals(4, restarted.target)
        assertTrue(restarted.playing)
        assertEquals(5, restarted.best)

        val oldBest = CarrotRules.catch(CarrotRules.start(best = 7), 4, 0)
        val closedLower = CarrotRules.finish(oldBest)
        assertEquals(7, closedLower.best)
        assertEquals(1, closedLower.score)
        assertEquals(7, CarrotRules.restart(closedLower).best)
    }

    @Test
    fun gameRulesStayTheSame() {
        assertEquals(15, CarrotRules.ROUND_SECONDS)
        assertEquals(850L, CarrotRules.MOVE_INTERVAL_MS)
        assertEquals(9, CarrotRules.GRID_SIZE)
        assertEquals(4, CarrotRules.START_TARGET)

        val round = CarrotRules.start(best = 0)
        assertEquals(round, CarrotRules.catch(round, index = 0, nextTarget = 0))

        var timed = CarrotRules.start(best = 2)
        repeat(3) { offset ->
            timed = CarrotRules.catch(timed, timed.target, CarrotRules.nextTarget(timed.target, offset))
        }
        repeat(15) { timed = CarrotRules.tick(timed) }
        assertFalse(timed.playing)
        assertEquals(0, timed.timeLeft)
        assertEquals(3, timed.score)
        assertEquals(3, timed.best)
        assertEquals(timed, CarrotRules.tick(timed))

        for (current in 0 until CarrotRules.GRID_SIZE) {
            for (offset in 0 until 8) {
                val next = CarrotRules.nextTarget(current, offset)
                assertTrue(next in 0 until CarrotRules.GRID_SIZE)
                assertTrue(next != current)
            }
        }
    }
}
