package ru.thepirate.bunny.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.thepirate.bunny.R
import ru.thepirate.bunny.data.PcStatus
import java.io.File

class PcStatusUiTest {
    private val statuses = PcStatus.values().toList()

    @Test
    fun everyStatusHasItsOwnLabelAndExplanation() {
        val labels = statuses.map { pcStatusUi(it).labelRes }
        val explanations = statuses.map { pcStatusUi(it).explanationRes }
        assertEquals(statuses.size, labels.distinct().size)
        assertEquals(statuses.size, explanations.distinct().size)
    }

    @Test
    fun tonesAndActionsMatchMeaning() {
        assertEquals(PcStatusTone.Neutral, pcStatusUi(PcStatus.NotPaired).tone)
        assertEquals(PcStatusTone.Progress, pcStatusUi(PcStatus.Checking).tone)
        assertEquals(PcStatusTone.Positive, pcStatusUi(PcStatus.Connected).tone)
        assertEquals(PcStatusTone.Error, pcStatusUi(PcStatus.Offline).tone)
        assertEquals(PcStatusTone.Warning, pcStatusUi(PcStatus.NoMainChat).tone)
        assertEquals(PcStatusTone.Neutral, pcStatusUi(PcStatus.Unknown).tone)
        assertNotEquals(PcStatusTone.Error, pcStatusUi(PcStatus.Unknown).tone)

        assertEquals(PcStatusAction.None, pcStatusAction(PcStatus.Checking))
        assertEquals(PcStatusAction.None, pcStatusAction(PcStatus.Connected))
        assertEquals(PcStatusAction.OpenRemoteControl, pcStatusAction(PcStatus.NotPaired))
        assertEquals(PcStatusAction.OpenRemoteControl, pcStatusAction(PcStatus.NoMainChat))
        assertEquals(PcStatusAction.Retry, pcStatusAction(PcStatus.Offline))
        assertEquals(PcStatusAction.Retry, pcStatusAction(PcStatus.Unknown))
    }

    @Test
    fun statusStringsArePlainAndTruthful() {
        val xml = stringsXml()
        val names = mapOf(
            R.string.pc_status_not_paired_label to "pc_status_not_paired_label",
            R.string.pc_status_not_paired_text to "pc_status_not_paired_text",
            R.string.pc_status_checking_label to "pc_status_checking_label",
            R.string.pc_status_checking_text to "pc_status_checking_text",
            R.string.pc_status_connected_label to "pc_status_connected_label",
            R.string.pc_status_connected_text to "pc_status_connected_text",
            R.string.pc_status_offline_label to "pc_status_offline_label",
            R.string.pc_status_offline_text to "pc_status_offline_text",
            R.string.pc_status_no_main_label to "pc_status_no_main_label",
            R.string.pc_status_no_main_text to "pc_status_no_main_text",
            R.string.pc_status_unknown_label to "pc_status_unknown_label",
            R.string.pc_status_unknown_text to "pc_status_unknown_text",
            R.string.pc_status_action_open to "pc_status_action_open",
            R.string.pc_status_action_retry to "pc_status_action_retry",
        )
        val entries = Regex("<string name=\"([^\"]+)\">([^<]*)</string>")
            .findAll(xml)
            .associate { it.groupValues[1] to it.groupValues[2] }
        val forbidden = listOf("HTTP", "mvs_", "Exception", "provider", "model", "stack", "http://", "https://")
        names.forEach { (_, name) ->
            val text = entries[name] ?: error("missing string " + name)
            assertTrue("empty string " + name, text.isNotBlank())
            assertFalse("digits in " + name + ": " + text, text.any { it.isDigit() })
            forbidden.forEach { bad ->
                assertFalse(name + " contains " + bad + ": " + text, text.contains(bad, ignoreCase = true))
            }
        }
        entries["pc_status_checking_label"]!!.let { label ->
            assertFalse(label.contains("на связи"))
            assertFalse(label.contains("готов"))
        }
        entries["pc_status_unknown_label"]!!.let { label ->
            assertFalse(label.contains("выключ"))
            assertFalse(label.contains("недоступ"))
        }
        entries["pc_status_unknown_text"]!!.let { text ->
            listOf("выключ", "недоступ", "не в сети", "офлайн", "offline").forEach { bad ->
                assertFalse("unknown claims offline: " + text, text.contains(bad, ignoreCase = true))
            }
        }
    }

    private fun stringsXml(): String {
        val file = listOf(File("src/main/res/values-ru/strings.xml"), File("app/src/main/res/values-ru/strings.xml"))
            .firstOrNull { it.isFile }
            ?: error("strings.xml not found")
        return file.readText()
    }
}
