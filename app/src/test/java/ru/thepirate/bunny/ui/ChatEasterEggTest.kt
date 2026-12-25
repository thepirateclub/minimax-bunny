package ru.thepirate.bunny.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatEasterEggTest {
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
    fun finishPauseAndCooldownExpireAtTheirDeadlines() {
        val now = 1_000_000L
        assertEquals(now + 10 * 60 * 1000L, suppressGameUntil(now))
        assertEquals("notice duration is exactly five seconds", 5_000L, ARRIVED_NOTICE_MS)
        val pauseUntil = suppressGameAfterFinishUntil(now)
        assertEquals(now + 60_000L, pauseUntil)
        assertTrue("pause is active right after finish", finishedSuppressionActive(now, pauseUntil))
        assertTrue("pause is active at 59s", finishedSuppressionActive(now + 59_000L, pauseUntil))
        assertFalse("pause expires at exactly 60s", finishedSuppressionActive(now + 60_000L, pauseUntil))
        assertFalse("pause stays expired after 60s without interaction", finishedSuppressionActive(now + 61_000L, pauseUntil))
        assertTrue(gameOfferSuppressed(noticeVisible = true, recentlyFinished = false))
        assertTrue(gameOfferSuppressed(noticeVisible = false, recentlyFinished = true))
        assertFalse(gameOfferSuppressed(noticeVisible = false, recentlyFinished = false))
    }

    @Test
    fun openGameClosesWhenAnswerComesOrWaitingEnds() {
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
    }
}
