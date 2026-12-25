package ru.thepirate.bunny.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class PcStatusTest {
    private fun binding(online: Boolean?) = RcDeviceBinding(1L, "PC", "windows", online)

    private fun loaded(
        vararg bindings: RcDeviceBinding,
        error: UiError? = null,
    ) = RcUiState(bindings = bindings.toList(), loaded = true, error = error)

    private val confirmed = RcCheckUiState.Confirmed("123456789", "mvs_main", "Main")
    private val mainSession = RcPcSession("mvs_main", "Main", 1L, false, isMain = true)
    private val otherSession = RcPcSession("mvs_other", "Other", 2L, false, isMain = false)
    private val readyMain = RcSessionsUiState.Ready(listOf(mainSession, otherSession), null, false)
    private val readyNoMain = RcSessionsUiState.Ready(listOf(otherSession), null, false)
    private val idle = RcCheckUiState.Idle
    private val idleSessions = RcSessionsUiState.Idle

    @Test
    fun notLoadedOrLoadingIsChecking() {
        assertEquals(PcStatus.Checking, resolvePcStatus(RcUiState(), idle, idleSessions))
        assertEquals(
            PcStatus.Checking,
            resolvePcStatus(RcUiState(loading = true), idle, idleSessions),
        )
    }

    @Test
    fun inFlightRecheckIsCheckingEvenWithPreviousOnlineEvidence() {
        val refreshing = loaded(binding(true)).copy(loading = true)
        assertEquals(PcStatus.Checking, resolvePcStatus(refreshing, confirmed, readyMain))
        assertEquals(PcStatus.Checking, resolvePcStatus(loaded(binding(false)).copy(loading = true), confirmed, readyMain))
    }

    @Test
    fun loadedWithoutBindingsIsNotPaired() {
        assertEquals(PcStatus.NotPaired, resolvePcStatus(loaded(), idle, idleSessions))
        assertEquals(PcStatus.NotPaired, resolvePcStatus(loaded(), idle, readyNoMain))
    }

    @Test
    fun bindingsLoadFailureIsUnknownNotOfflineOrNotPaired() {
        val withoutPrior = loaded(error = UiError.Network)
        val withPrior = loaded(binding(false), error = UiError.Timeout)
        assertEquals(PcStatus.Unknown, resolvePcStatus(withoutPrior, idle, idleSessions))
        assertEquals(PcStatus.Unknown, resolvePcStatus(withPrior, confirmed, readyMain))
        assertNotEquals(PcStatus.Offline, resolvePcStatus(withoutPrior, idle, idleSessions))
        assertNotEquals(PcStatus.NotPaired, resolvePcStatus(withoutPrior, idle, idleSessions))
    }

    @Test
    fun bindingKnownOfflineIsOfflineEvenWithConfirmedMainChat() {
        val offline = loaded(binding(false))
        assertEquals(PcStatus.Offline, resolvePcStatus(offline, confirmed, readyMain))
        assertEquals(PcStatus.Offline, resolvePcStatus(offline, idle, readyMain))
    }

    @Test
    fun bindingWithoutOnlineSignalIsUnknownNotConnected() {
        val unknown = loaded(binding(null))
        assertEquals(PcStatus.Unknown, resolvePcStatus(unknown, confirmed, readyMain))
        assertNotEquals(PcStatus.Connected, resolvePcStatus(unknown, confirmed, readyMain))
    }

    @Test
    fun onlineWithConfirmedCheckIsConnected() {
        assertEquals(
            PcStatus.Connected,
            resolvePcStatus(loaded(binding(true)), confirmed, idleSessions),
        )
    }

    @Test
    fun onlineWithCatalogMainSessionIsConnected() {
        assertEquals(
            PcStatus.Connected,
            resolvePcStatus(loaded(binding(true)), idle, readyMain),
        )
    }

    @Test
    fun onlineDuringCheckIsCheckingNotConnected() {
        val waiting = RcCheckUiState.Waiting("123", "mvs_other", "Other")
        val verifying = RcCheckUiState.Verifying("123", "mvs_other", "Other")
        val checkingSessions = RcSessionsUiState.Loading
        assertEquals(
            PcStatus.Checking,
            resolvePcStatus(loaded(binding(true)), waiting, readyNoMain),
        )
        assertEquals(
            PcStatus.Checking,
            resolvePcStatus(loaded(binding(true)), verifying, readyNoMain),
        )
        assertEquals(
            PcStatus.Checking,
            resolvePcStatus(loaded(binding(true)), idle, checkingSessions),
        )
    }

    @Test
    fun onlineButNoMainChatIsNoMainChat() {
        assertEquals(
            PcStatus.NoMainChat,
            resolvePcStatus(loaded(binding(true)), idle, readyNoMain),
        )
        assertEquals(
            PcStatus.NoMainChat,
            resolvePcStatus(loaded(binding(true)), idle, idleSessions),
        )
    }

    @Test
    fun catalogMainDoesNotOverrideInFlightCheck() {
        val waiting = RcCheckUiState.Waiting("123", "mvs_other", "Other")
        val verifying = RcCheckUiState.Verifying("123", "mvs_other", "Other")
        assertEquals(
            PcStatus.Checking,
            resolvePcStatus(loaded(binding(true)), waiting, readyMain),
        )
        assertEquals(
            PcStatus.Checking,
            resolvePcStatus(loaded(binding(true)), verifying, readyMain),
        )
        assertNotEquals(
            PcStatus.Connected,
            resolvePcStatus(loaded(binding(true)), waiting, readyMain),
        )
        assertNotEquals(
            PcStatus.Connected,
            resolvePcStatus(loaded(binding(true)), verifying, readyMain),
        )
    }

    @Test
    fun onlineWithFailedCheckIsUnknownExceptKnownOffline() {
        val unknownFailures = listOf(
            RcCheckFailure.NoTarget,
            RcCheckFailure.Timeout,
            RcCheckFailure.NoCode,
            RcCheckFailure.NoId,
            RcCheckFailure.NotFound("mvs_x"),
            RcCheckFailure.NotMain("mvs_x"),
            RcCheckFailure.Ui(UiError.Network),
            RcCheckFailure.Ui(UiError.NotBound),
            RcCheckFailure.Verify(UiError.Http(500)),
        )
        unknownFailures.forEach { failure ->
            assertEquals(
                PcStatus.Unknown,
                resolvePcStatus(
                    loaded(binding(true)),
                    RcCheckUiState.Failed(failure),
                    readyNoMain,
                ),
            )
        }
        val offlineFailures = listOf(
            RcCheckFailure.Ui(UiError.PcOffline),
            RcCheckFailure.Verify(UiError.PcOffline),
        )
        offlineFailures.forEach { failure ->
            assertEquals(
                PcStatus.Offline,
                resolvePcStatus(
                    loaded(binding(true)),
                    RcCheckUiState.Failed(failure),
                    readyNoMain,
                ),
            )
        }
    }

    @Test
    fun catalogMainDoesNotOverrideFailedCheck() {
        val unknownFailures = listOf(
            RcCheckFailure.NoTarget,
            RcCheckFailure.Timeout,
            RcCheckFailure.NoCode,
            RcCheckFailure.NoId,
            RcCheckFailure.NotFound("mvs_x"),
            RcCheckFailure.NotMain("mvs_x"),
            RcCheckFailure.Ui(UiError.Network),
            RcCheckFailure.Ui(UiError.InvalidResponse),
            RcCheckFailure.Verify(UiError.Network),
            RcCheckFailure.Verify(UiError.Http(500)),
        )
        unknownFailures.forEach { failure ->
            val status = resolvePcStatus(
                loaded(binding(true)),
                RcCheckUiState.Failed(failure),
                readyMain,
            )
            assertEquals("failure " + failure, PcStatus.Unknown, status)
            assertNotEquals("failure " + failure, PcStatus.Connected, status)
            assertNotEquals("failure " + failure, PcStatus.NoMainChat, status)
        }
        val offlineFailures = listOf(
            RcCheckFailure.Ui(UiError.PcOffline),
            RcCheckFailure.Verify(UiError.PcOffline),
        )
        offlineFailures.forEach { failure ->
            val status = resolvePcStatus(
                loaded(binding(true)),
                RcCheckUiState.Failed(failure),
                readyMain,
            )
            assertEquals("failure " + failure, PcStatus.Offline, status)
            assertNotEquals("failure " + failure, PcStatus.Connected, status)
        }
    }

    @Test
    fun sessionsLoadFailureIsUnknownOrOfflineNotConnected() {
        assertEquals(
            PcStatus.Unknown,
            resolvePcStatus(
                loaded(binding(true)),
                idle,
                RcSessionsUiState.Failed(UiError.Network),
            ),
        )
        assertEquals(
            PcStatus.Offline,
            resolvePcStatus(
                loaded(binding(true)),
                idle,
                RcSessionsUiState.Failed(UiError.PcOffline),
            ),
        )
        assertNotEquals(
            PcStatus.Connected,
            resolvePcStatus(
                loaded(binding(true)),
                idle,
                RcSessionsUiState.Failed(UiError.Network),
            ),
        )
    }

    @Test
    fun multipleBindingsPreferOnlineOne() {
        val state = loaded(binding(false), RcDeviceBinding(2L, "PC2", "windows", true))
        assertEquals(PcStatus.Connected, resolvePcStatus(state, confirmed, idleSessions))
    }

    @Test
    fun connectedNeverAppearsWithoutOnlineEvidence() {
        val checks = listOf(
            idle,
            confirmed,
            RcCheckUiState.Waiting("1", "s", "t"),
            RcCheckUiState.Failed(RcCheckFailure.Timeout),
        )
        val sessions = listOf(idleSessions, readyMain, readyNoMain, RcSessionsUiState.Loading)
        val bindingStates = listOf(binding(null), binding(false))
        checks.forEach { check ->
            sessions.forEach { session ->
                bindingStates.forEach { b ->
                    assertNotEquals(
                        PcStatus.Connected,
                        resolvePcStatus(loaded(b), check, session),
                    )
                }
            }
        }
    }
}
