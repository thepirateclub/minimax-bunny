package ru.thepirate.bunny.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RcBindingsRefreshTest {
    private val binding = RcDeviceBinding(1L, "Computer", "windows", online = true)
    private val confirmed = RcCheckUiState.Confirmed("123456789", "mvs_main", "Main")
    private val emptySessions = RcSessionsUiState.Ready(emptyList(), null, false)
    private val loaded = RcUiState(loaded = true, bindings = listOf(binding))

    @Test
    fun quietRefreshFailureKeepsLastKnownConnectedStatus() {
        assertEquals(PcStatus.Connected, resolvePcStatus(loaded, confirmed, emptySessions))
        assertTrue(loaded.isQuietBindingsRefresh())
        val begun = loaded.beginBindingsLoad()
        assertEquals("quiet refresh stays on last known state", loaded, begun)
        val failed = begun.bindingsLoadFailed(UiError.Network, quiet = true)
        assertNull("quiet failure does not set error", failed.error)
        assertFalse(failed.loading)
        assertEquals(listOf(binding), failed.bindings)
        assertEquals(
            "banner does not switch to Unknown after failed quiet refresh",
            PcStatus.Connected,
            resolvePcStatus(failed, confirmed, emptySessions),
        )
    }

    @Test
    fun initialBindingsFailureStillGivesUnknown() {
        val start = RcUiState()
        assertFalse(start.isQuietBindingsRefresh())
        val loading = start.beginBindingsLoad()
        assertTrue(loading.loading)
        val failed = loading.bindingsLoadFailed(UiError.Network, quiet = false)
        assertTrue(failed.loaded)
        assertEquals(UiError.Network, failed.error)
        assertEquals(PcStatus.Unknown, resolvePcStatus(failed, confirmed, emptySessions))
    }

    @Test
    fun failedBindingsRetryShowsCheckingThenConnected() {
        val failedState = RcUiState(
            loaded = true,
            bindings = listOf(binding),
            error = UiError.Network,
        )
        assertFalse(failedState.isQuietBindingsRefresh())
        val retry = failedState.beginBindingsLoad()
        assertTrue(retry.loading)
        assertNull(retry.error)
        assertEquals(PcStatus.Checking, resolvePcStatus(retry, confirmed, emptySessions))
        val success = retry.bindingsLoadSucceeded(listOf(binding))
        assertFalse(success.loading)
        assertNull(success.error)
        assertEquals(PcStatus.Connected, resolvePcStatus(success, confirmed, emptySessions))
    }
}
