package ru.thepirate.bunny.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.IOException

class ErrorMappingTest {
    @Test
    fun mapsNetworkAndAuthFailuresToDistinctCases() {
        assertEquals(UiError.Network, toUiError(NetworkFailure(IOException("offline"))))
        assertEquals(UiError.AuthRequired, toUiError(AuthRequiredException()))
        assertEquals(UiError.NoAgent, toUiError(NoAgentException()))
        assertEquals(UiError.NotBound, toUiError(NotBoundException()))
        assertEquals(UiError.InvalidResponse, toUiError(InvalidResponseException()))
        assertEquals(UiError.Unknown, toUiError(IllegalStateException("boom")))
    }

    @Test
    fun mapsCloudApiResponsesByMeaning() {
        assertEquals(UiError.AuthRequired, toUiError(CloudApiException(401, null, null)))
        assertEquals(UiError.SessionBusy, toUiError(CloudApiException(409, "local_session_busy", null)))
        assertEquals(UiError.PcOffline, toUiError(CloudApiException(409, "DEVICE_OFFLINE", null)))
        assertEquals(UiError.PcOffline, toUiError(CloudApiException(409, "device_offline", null)))
        assertEquals(UiError.Server(404), toUiError(CloudApiException(502, null, 404, "missing")))
        assertEquals(UiError.Http(500), toUiError(CloudApiException(500, null, null, "raw body")))
        assertEquals(UiError.Http(503), toUiError(CloudApiException(503, null, null, null)))
        assertEquals(UiError.Http(429), toUiError(CloudApiException(429, null, null, "slow down")))
        assertEquals(UiError.Http(408), toUiError(CloudApiException(408, null, null, "timeout")))
        assertEquals(UiError.Upstream("bad request"), toUiError(CloudApiException(400, null, null, "bad request")))
        assertEquals(UiError.Http(400), toUiError(CloudApiException(400, null, null, null)))
    }

    @Test
    fun mapsOAuthFailures() {
        assertEquals(UiError.Http(503), toUiError(OAuthFailure("device_code_http_503", 503)))
        assertEquals(UiError.Unknown, toUiError(OAuthFailure("invalid_json")))
    }

    @Test
    fun emptyCompletionWithoutErrorIsInvalidResponseNotInterrupted() {
        val result = finalSendError(null, hasPartial = false)
        assertEquals(UiError.InvalidResponse, result)
        assertNotEquals(UiError.Interrupted, result)
    }

    @Test
    fun networkFailureWithPartialAnswerIsInterrupted() {
        assertEquals(UiError.Interrupted, finalSendError(UiError.Network, hasPartial = true))
        assertEquals(UiError.Network, finalSendError(UiError.Network, hasPartial = false))
    }

    @Test
    fun finalSendErrorSeparatesSuccessAndOtherFailures() {
        assertNull(finalSendError(null, hasPartial = true))
        assertEquals(UiError.Timeout, finalSendError(UiError.Timeout, hasPartial = true))
        assertEquals(UiError.Upstream("x"), finalSendError(UiError.Upstream("x"), hasPartial = true))
        assertEquals(UiError.Unknown, finalSendError(UiError.Unknown, hasPartial = true))
    }
}
