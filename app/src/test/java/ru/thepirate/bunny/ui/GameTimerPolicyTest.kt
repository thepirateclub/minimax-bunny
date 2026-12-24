package ru.thepirate.bunny.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Пауза таймера на окне правил и предел высоты карточки игры на коротком экране. */
class GameTimerPolicyTest {
    @Test
    fun timerPausesWhileRulesOpenAndAfterFinish() {
        assertTrue(gameTimerTicks(playing = true, won = false, rulesOpen = false))
        assertFalse("rules dialog must pause the timer", gameTimerTicks(playing = true, won = false, rulesOpen = true))
        assertFalse(gameTimerTicks(playing = true, won = true, rulesOpen = false))
        assertFalse(gameTimerTicks(playing = false, won = false, rulesOpen = false))
    }

    @Test
    fun gameCardIsHeightLimitedOnShortScreen() {
        assertEquals(400, gameCardMaxHeightDp(640))
        assertEquals(260, gameCardMaxHeightDp(400))
        assertTrue("tall screen must not cut the normal card", gameCardMaxHeightDp(851) >= 533)
        assertTrue("short screen card must leave room for the input bar", gameCardMaxHeightDp(640) <= 640 - 240)
    }
}
