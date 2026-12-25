package ru.thepirate.bunny.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.thepirate.bunny.data.CloudModel

/** Группы списка моделей берутся из реальных полей ответа ПК: provider_name, иначе provider_id как есть. */
class ModelGroupsTest {
    private fun model(
        providerId: String,
        modelId: String,
        displayName: String = modelId,
        variant: String? = null,
        providerName: String? = null,
    ) = CloudModel(
        providerId = providerId,
        modelId = modelId,
        displayName = displayName,
        selected = false,
        variant = variant,
        providerName = providerName,
    )

    @Test
    fun providerLabelUsesCatalogNameOrProviderIdAsCame() {
        assertEquals(
            "OpenRouter",
            modelProviderLabel(model("custom_provider:openrouter", "m", providerName = " OpenRouter ")),
        )
        assertEquals("minimax", modelProviderLabel(model("minimax", "m")))
        assertEquals("MiniMax", modelProviderLabel(model("MiniMax", "m")))
        assertEquals(
            "custom_provider:openrouter",
            modelProviderLabel(model("custom_provider:openrouter", "m")),
        )
        assertEquals("", modelProviderLabel(model("   ", "m")))
    }

    @Test
    fun groupsFollowProviderAndKeepResponseOrder() {
        val models = listOf(
            model("minimax", "MiniMax-M4", "M4", providerName = "MiniMax"),
            model("custom_provider:openrouter", "fireworks/ember-1", "Ember-1", providerName = "OpenRouter"),
            model("minimax", "DeepSeek-Flash-1214", "DeepSeek-Flash-1214", variant = "thinking", providerName = "MiniMax"),
            model("custom_provider:local", "local-1", "Local-1"),
            model("minimax", "MiniMax-M4", "M4", variant = "thinking", providerName = "MiniMax"),
        )
        val sections = groupModelsForDisplay(models)
        assertEquals(listOf("MiniMax", "OpenRouter", "custom_provider:local"), sections.map { it.title })
        assertEquals(listOf(false, false, false), sections.map { it.ungrouped })
        assertEquals(
            listOf(
                listOf("MiniMax-M4", "DeepSeek-Flash-1214", "MiniMax-M4"),
                listOf("fireworks/ember-1"),
                listOf("local-1"),
            ),
            sections.map { section -> section.models.map { it.modelId } },
        )
        assertEquals(5, sections.sumOf { it.models.size })
    }

    @Test
    fun ungroupedModelsGoLast() {
        val sections = groupModelsForDisplay(
            listOf(
                model("", "mystery", "Mystery"),
                model("custom_provider:openrouter", "m1", providerName = "OpenRouter"),
            )
        )
        assertEquals(listOf("OpenRouter", ""), sections.map { it.title })
        assertEquals(listOf(false, true), sections.map { it.ungrouped })
        assertEquals(listOf("m1"), sections.first().models.map { it.modelId })
        assertEquals(listOf("mystery"), sections.last().models.map { it.modelId })
    }

    @Test
    fun explicitProviderNameOnLaterEntryNamesWholeGroup() {
        val sections = groupModelsForDisplay(
            listOf(
                model("custom_provider:openrouter", "m1"),
                model("custom_provider:openrouter", "m2", providerName = "OpenRouter"),
            )
        )
        assertEquals(1, sections.size)
        assertEquals("OpenRouter", sections.single().title)
        assertFalse(sections.single().ungrouped)
        assertTrue(sections.single().models.size == 2)
    }
}
