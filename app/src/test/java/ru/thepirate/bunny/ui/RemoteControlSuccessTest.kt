package ru.thepirate.bunny.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.thepirate.bunny.R
import ru.thepirate.bunny.data.PcStatus
import java.io.File

/**
 * Детерминированные проверки экрана успеха Remote control: честный статус,
 * конкретный ПК без технических ID, одно действие в главный диалог и анимация галочки.
 */
class RemoteControlSuccessTest {
    private val moduleDir = listOf(File("."), File("app"))
        .firstOrNull { File(it, "src/main/res/values-ru/strings.xml").isFile }
        ?: error("strings.xml not found")
    private val stringsFile = File(moduleDir, "src/main/res/values-ru/strings.xml")
    private val uiDir = File(moduleDir, "src/main/java/ru/thepirate/bunny/ui")
    private val successSource = File(uiDir, "RemoteControlSuccess.kt").readText()
    private val modelSource = File(uiDir, "RcSuccessUi.kt").readText()
    private val screenSource = File(uiDir, "RemoteControlScreen.kt").readText()
    private val appSource = File(uiDir, "BunnyApp.kt").readText()

    private fun entries(): Map<String, String> {
        val xml = stringsFile.readText()
        return Regex("<string name=\"([^\"]+)\">([^<]*)</string>")
            .findAll(xml)
            .associate { it.groupValues[1] to it.groupValues[2] }
    }

    @Test
    fun successStateOnlyWhenActuallyConnected() {
        val connected = rcSuccessUi(PcStatus.Connected, "STARFALL-LOCAL")
        assertTrue(connected.connected)
        assertEquals(R.string.rc_wizard_success_title, connected.titleRes)
        assertNotNull(connected.action)

        val notConnected = PcStatus.values().filter { it != PcStatus.Connected }
        assertEquals(5, notConnected.size)
        notConnected.forEach { status ->
            val ui = rcSuccessUi(status, "STARFALL-LOCAL")
            assertFalse("must not claim success for " + status, ui.connected)
            assertNull("no primary action for " + status, ui.action)
        }
        assertTrue("success branch is gated by connected state", successSource.contains("if (ui.connected)"))
        assertTrue("honest fallback keeps status card", successSource.contains("PcStatusCard("))
    }

    @Test
    fun concretePcIsHumanLabelWithRealNameSecondary() {
        val ui = rcSuccessUi(PcStatus.Connected, "STARFALL-LOCAL")
        assertEquals(R.string.rc_pc_name, ui.pcLabelRes)
        assertEquals("Компьютер", entries()["rc_pc_name"])
        assertEquals("STARFALL-LOCAL", ui.pcName)
        assertNull(rcSuccessUi(PcStatus.Connected, "   ").pcName)
        assertNull(rcSuccessUi(PcStatus.Connected, null).pcName)
        assertTrue(successSource.contains("stringResource(ui.pcLabelRes)"))
        assertTrue(successSource.contains("text = ui.pcName"))
        assertTrue("machine name comes from the paired binding", successSource.contains("pc.deviceName"))
    }

    @Test
    fun successHasNoTechnicalIdsAndNoRepeatedClaims() {
        val all = entries()
        val successKeys = listOf(
            "rc_wizard_success_title",
            "rc_pc_name",
            "rc_success_connection",
            "rc_success_write_bunny",
        )
        val forbidden = listOf("mvs_", "id ", "сесси", "session", "hex", "0x", "http", "code", "код", "чат")
        successKeys.forEach { key ->
            val text = all[key] ?: error("missing string " + key)
            assertTrue("empty string " + key, text.isNotBlank())
            assertFalse("digits in " + key + ": " + text, text.any { it.isDigit() })
            forbidden.forEach { bad ->
                assertFalse(key + " contains " + bad + ": " + text, text.contains(bad, ignoreCase = true))
            }
        }
        assertEquals("Всё готово", all["rc_wizard_success_title"])
        assertEquals("Написать Bunny", all["rc_success_write_bunny"])
        assertEquals("Компьютер", all["rc_pc_name"])

        listOf(successSource, modelSource).forEach { source ->
            listOf("sessionId", "sessionTitle", "deviceId", "bindingId", "mvs_").forEach { bad ->
                assertFalse("technical id in success screen: " + bad, source.contains(bad))
            }
        }
        listOf("rcChat", "sessionsState", "RcPcSession", "LazyColumn", "rc_sessions").forEach { bad ->
            assertFalse("chats on success screen: " + bad, successSource.contains(bad))
        }
        assertFalse("success card must not repeat status card text", successSource.contains("pcStatusUi"))
        assertFalse(successSource.contains("pc_status_connected"))
        assertFalse(all["rc_success_connection"].orEmpty().contains("на связи", ignoreCase = true))
    }

    @Test
    fun singlePrimaryActionOpensMainDialog() {
        val ui = rcSuccessUi(PcStatus.Connected, "STARFALL-LOCAL")
        val action = ui.action ?: error("action expected")
        assertTrue(action.primary)
        assertEquals(R.string.rc_success_write_bunny, action.labelRes)
        assertEquals(RcSuccessDestination.MAIN_DIALOG, action.destination)
        assertEquals(Routes.CHAT, action.destination)
        assertEquals("chat", action.destination)

        val buttons = Regex("\\bBunnyButton\\s*\\(").findAll(successSource).count()
        assertEquals("success screen must have exactly one action", 1, buttons)
        assertTrue(appSource.contains("onOpenMainDialog"))
        assertTrue(appSource.contains("RcSuccessDestination.MAIN_DIALOG"))
        assertTrue("paired PC opens its main dialog on the Bunny route", appSource.contains("controller.pairedPcMainDialogId"))
        assertTrue(screenSource.contains("onWriteBunny = onOpenMainDialog"))
    }

    @Test
    fun successCheckAnimationIsFiniteAndRespectsDisabledAnimations() {
        assertTrue(SuccessCheck.shouldAnimate(animationsEnabled = true))
        assertFalse(SuccessCheck.shouldAnimate(animationsEnabled = false))
        assertTrue(SuccessCheck.DURATION_MS in 300..1200)
        assertEquals(0f, SuccessCheck.alpha(-1f), 0f)
        assertEquals(0f, SuccessCheck.alpha(0f), 0f)
        assertEquals(1f, SuccessCheck.alpha(1f), 0f)
        assertEquals(1f, SuccessCheck.alpha(2f), 0f)
        assertEquals(0.88f, SuccessCheck.scale(0f), 0.0001f)
        assertEquals(1f, SuccessCheck.scale(1f), 0.0001f)
        assertEquals(1f, SuccessCheck.scale(5f), 0.0001f)

        assertTrue(successSource.contains("ValueAnimator.areAnimatorsEnabled()"))
        assertTrue(successSource.contains("SuccessCheck.shouldAnimate("))
        assertTrue(successSource.contains("SuccessCheck.DURATION_MS"))
        assertTrue(successSource.contains("snapTo(1f)"))
        assertFalse("no infinite loop", successSource.contains("infiniteRepeatable"))
        assertFalse("no infinite transition", successSource.contains("rememberInfiniteTransition"))
    }

    @Test
    fun nonSuccessStatesStayAsBefore() {
        listOf(
            "PairingSection",
            "MainChatWizard",
            "PcStatusCard",
            "rc.confirmPairing",
            "check.retry()",
            "check.checkNow()",
        ).forEach { part ->
            assertTrue("missing " + part, screenSource.contains(part))
        }
        assertTrue(successSource.contains("subject = stringResource(ui.pcLabelRes)"))
        assertTrue(successSource.contains("onAction = onAction"))
        val all = entries()
        listOf("rc_wizard_retry", "rc_main_error_timeout", "rc_instructions").forEach { key ->
            assertTrue("missing unchanged string " + key, all.containsKey(key))
        }
        PcStatus.values().filter { it != PcStatus.Connected }.forEach { status ->
            val ui = rcSuccessUi(status, "STARFALL-LOCAL")
            assertFalse(ui.connected)
            assertNull(ui.action)
        }
    }
}
