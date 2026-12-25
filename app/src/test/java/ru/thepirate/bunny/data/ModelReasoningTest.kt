package ru.thepirate.bunny.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelReasoningTest {
    private fun model(
        variant: String? = null,
        supportedVariants: List<String> = emptyList(),
        thinkingMode: String? = null,
        thinkingDefault: String? = null,
        effortOptions: List<String> = emptyList(),
        defaultEffort: String? = null,
        thinkingEffort: String? = null,
    ) = CloudModel(
        providerId = "minimax",
        modelId = "M",
        displayName = "M",
        selected = false,
        variant = variant,
        supportedVariants = supportedVariants,
        thinkingMode = thinkingMode,
        thinkingDefault = thinkingDefault,
        effortOptions = effortOptions,
        defaultEffort = defaultEffort,
        thinkingEffort = thinkingEffort,
    )

    @Test
    fun effortChoiceAppearsWhenRealLevelsPresent() {
        assertFalse(modelHasEffortChoice(model(effortOptions = listOf("default"))))
        assertTrue(modelHasEffortChoice(model(effortOptions = listOf("default", "low", "high"))))
        assertTrue(modelHasEffortChoice(model(effortOptions = listOf("medium"))))
    }

    @Test
    fun toggleAppearsOnlyForSwitchableOrBothVariants() {
        assertTrue(modelHasThinkingToggle(model(thinkingMode = "switchable")))
        assertTrue(modelHasThinkingToggle(model(supportedVariants = listOf("thinking", "none-thinking"))))
        assertTrue(modelHasThinkingToggle(model(supportedVariants = listOf("thinking", ""))))
        assertFalse(modelHasThinkingToggle(model(supportedVariants = listOf("thinking"))))
        assertFalse(modelHasThinkingToggle(model(thinkingMode = "forced_on", supportedVariants = listOf("thinking", "none-thinking"))))
        assertFalse(modelHasThinkingToggle(model(thinkingMode = "forced_off", supportedVariants = listOf("thinking", "none-thinking"))))
        assertFalse(modelHasThinkingToggle(model(thinkingMode = "hidden", supportedVariants = listOf("thinking", "none-thinking"))))
        assertFalse(modelHasThinkingToggle(model(effortOptions = listOf("low"))))
    }

    @Test
    fun noChoiceForPlainAndForcedModels() {
        assertFalse(modelHasReasoning(model(variant = "plain")))
        assertFalse(modelHasEffortChoice(model(variant = "plain")))
        assertFalse(modelHasThinkingToggle(model(variant = "plain")))
        assertTrue(modelHasReasoning(model(thinkingMode = "forced_on")))
        assertFalse(modelHasThinkingToggle(model(thinkingMode = "forced_on")))
        assertFalse(modelHasEffortChoice(model(thinkingMode = "forced_on")))
    }

    @Test
    fun currentEffortUsesExplicitThenDefaultThenOption() {
        val options = listOf("default", "low", "high")
        assertEquals("high", currentEffort(model(effortOptions = options, thinkingEffort = "high", defaultEffort = "low")))
        assertEquals("low", currentEffort(model(effortOptions = options, defaultEffort = "low")))
        assertEquals("default", currentEffort(model(effortOptions = options)))
        assertEquals("low", currentEffort(model(effortOptions = listOf("low", "high"))))
        assertNull(currentEffort(model(variant = "thinking")))
    }

    @Test
    fun withEffortKeepsOrAddsThinkingVariant() {
        val options = listOf("low", "high")
        val forced = withEffort(model(effortOptions = options, variant = "none-thinking"), "high")
        assertEquals("high", forced.thinkingEffort)
        assertEquals("thinking", forced.variant)
        val withSupported = withEffort(
            model(effortOptions = options, supportedVariants = listOf("thinking"), variant = null),
            "low",
        )
        assertEquals("thinking", withSupported.variant)
    }

    @Test
    fun withThinkingUsesVariantFromResponse() {
        val toggle = model(supportedVariants = listOf("thinking", ""))
        assertEquals("thinking", withThinking(toggle, on = true).variant)
        assertEquals("", withThinking(toggle, on = false).variant)
        val namedOff = model(supportedVariants = listOf("thinking", "none-thinking"))
        assertEquals("none-thinking", withThinking(namedOff, on = false).variant)
    }

    @Test
    fun selectPayloadCarriesOnlyRealFields() {
        val effort = model(
            variant = "thinking",
            effortOptions = listOf("low", "high"),
            thinkingEffort = "high",
        )
        val effortPayload = modelSelectPayload(effort, "mvs_main")
        assertEquals("high", effortPayload.getJSONObject("thinking").getString("effort"))
        assertFalse(effortPayload.has("reasoning"))

        val toggle = model(variant = "thinking", supportedVariants = listOf("thinking", "none-thinking"))
        val togglePayload = modelSelectPayload(toggle, "mvs_main")
        assertTrue(togglePayload.getBoolean("reasoning"))
        assertEquals("thinking", togglePayload.getString("variant"))
        assertFalse(togglePayload.has("thinking"))

        val plain = model(variant = null)
        assertEquals(
            setOf("provider_id", "model_id", "session_id"),
            modelSelectPayload(plain, "mvs_main").keys().asSequence().toSet(),
        )
    }
}
