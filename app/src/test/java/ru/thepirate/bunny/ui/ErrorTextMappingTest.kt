package ru.thepirate.bunny.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.thepirate.bunny.R
import ru.thepirate.bunny.data.UiError
import java.io.File

class ErrorTextMappingTest {
    @Test
    fun distinctFailureCasesUseDistinctMessages() {
        assertEquals(R.string.error_network, errorMessageRes(UiError.Network))
        assertEquals(R.string.error_auth, errorMessageRes(UiError.AuthRequired))
        assertEquals(R.string.error_invalid_response, errorMessageRes(UiError.InvalidResponse))
        assertEquals(R.string.error_no_agent, errorMessageRes(UiError.NoAgent))
        assertEquals(R.string.login_denied, errorMessageRes(UiError.LoginDenied))
        assertEquals(R.string.login_expired, errorMessageRes(UiError.LoginExpired))
        assertEquals(R.string.error_timeout, errorMessageRes(UiError.Timeout))
        assertEquals(R.string.error_no_bound_pc, errorMessageRes(UiError.NotBound))
        assertEquals(R.string.error_session_busy, errorMessageRes(UiError.SessionBusy))
        assertEquals(R.string.error_pc_offline, errorMessageRes(UiError.PcOffline))
        assertEquals(R.string.models_pc_unavailable, errorMessageRes(UiError.PcModelUnavailable))
        assertEquals(R.string.models_task_pc_unavailable, errorMessageRes(UiError.PcTaskModelUnavailable))
        assertEquals(R.string.error_chat_model_account_failed, errorMessageRes(UiError.ChatModelUnavailable))
        assertEquals(R.string.error_interrupted, errorMessageRes(UiError.Interrupted))
        assertEquals(R.string.error_unknown, errorMessageRes(UiError.Unknown))
        assertEquals(R.string.error_auth, errorMessageRes(UiError.Http(401)))
        assertEquals(R.string.error_server, errorMessageRes(UiError.Http(500)))
        assertEquals(R.string.error_server, errorMessageRes(UiError.Http(503)))
        assertEquals(R.string.error_rate_limited, errorMessageRes(UiError.Http(429)))
        assertEquals(R.string.error_server_timeout, errorMessageRes(UiError.Http(408)))
        assertEquals(R.string.error_server_timeout, errorMessageRes(UiError.Http(504)))
        assertEquals(R.string.error_http, errorMessageRes(UiError.Http(400)))
        assertEquals(R.string.error_http, errorMessageRes(UiError.Server(42)))
        assertEquals(R.string.error_http, errorMessageRes(UiError.Upstream("HTTP 500 mvs_secret")))
    }

    @Test
    fun pairingContextUsesPairingWordsForRefusalAndBadResponse() {
        assertEquals(
            R.string.error_pairing_invalid_response,
            errorMessageRes(UiError.InvalidResponse, ErrorContext.Pairing),
        )
        assertEquals(
            R.string.error_pairing_refused,
            errorMessageRes(UiError.Http(400), ErrorContext.Pairing),
        )
        assertEquals(
            R.string.error_pairing_refused,
            errorMessageRes(UiError.Server(1), ErrorContext.Pairing),
        )
        assertEquals(R.string.error_server, errorMessageRes(UiError.Http(503), ErrorContext.Pairing))
        assertEquals(R.string.error_network, errorMessageRes(UiError.Network, ErrorContext.Pairing))
        assertNotEquals(
            errorMessageRes(UiError.InvalidResponse),
            errorMessageRes(UiError.InvalidResponse, ErrorContext.Pairing),
        )
    }

    @Test
    fun errorStringsHaveNoTechnicalCodesOrIdentifiers() {
        val file = listOf(File("src/main/res/values-ru/strings.xml"), File("app/src/main/res/values-ru/strings.xml"))
            .firstOrNull { it.isFile }
            ?: error("strings.xml not found")
        val xml = file.readText()
        val prefixes = listOf(
            "error_", "login_denied", "login_expired", "rc_main_error_",
            "rc_wizard_pc_load_failed", "rc_wizard_sessions_failed", "chat_off_pc_",
        )
        val entries = Regex("<string name=\"([^\"]+)\">([^<]*)</string>")
            .findAll(xml)
            .map { it.groupValues[1] to it.groupValues[2] }
            .filter { (name, _) -> prefixes.any { name.startsWith(it) } }
            .toList()
        assertTrue("expected error strings, got " + entries.size, entries.size >= 20)
        val forbidden = listOf("HTTP", "mvs_", "Exception", "provider", "model", "stack", "http://", "https://", "id ", "/")
        entries.forEach { (name, raw) ->
            val text = raw.replace("%1\$s", "")
            assertTrue("empty string " + name, text.isNotBlank())
            assertFalse("digits in " + name + ": " + raw, text.any { it.isDigit() })
            forbidden.forEach { bad ->
                assertFalse(name + " contains " + bad + ": " + raw, text.contains(bad, ignoreCase = true))
            }
        }
    }
}
