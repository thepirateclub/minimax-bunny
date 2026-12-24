package ru.thepirate.bunny.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.thepirate.bunny.data.CloudModel
import ru.thepirate.bunny.data.ModelOrigin

/** Группы списка моделей берутся из данных каталога: провайдер и источник, без ручных названий. */
class ModelGroupsTest {
    private fun model(
        providerId: String,
        modelId: String,
        displayName: String = modelId,
        variant: String? = null,
        origin: ModelOrigin = ModelOrigin.ACCOUNT,
        providerName: String? = null,
    ) = CloudModel(
        providerId = providerId,
        modelId = modelId,
        displayName = displayName,
        selected = false,
        variant = variant,
        origin = origin,
        fromPcCatalog = origin == ModelOrigin.PC,
        providerName = providerName,
    )

    @Test
    fun providerLabelUsesCatalogNameOrNormalizesProviderId() {
        assertEquals("OpenRouter", modelProviderLabel(model("custom_provider:openrouter", "m", providerName = " OpenRouter ")))
        assertEquals("MiniMax", modelProviderLabel(model("minimax", "m")))
        assertEquals("MiniMax", modelProviderLabel(model("MiniMax", "m")))
        assertEquals("openrouter", modelProviderLabel(model("custom_provider:openrouter", "m")))
        assertEquals("", modelProviderLabel(model("custom_provider:", "m")))
        assertEquals("", modelProviderLabel(model("   ", "m")))
    }

    @Test
    fun sameProviderFromAccountAndPcFormsSeparateGroupsAndKeepsDuplicates() {
        val models = listOf(
            model("minimax", "MiniMax-M4", "M4"),
            model("minimax", "DeepSeek-Flash-1214", "DeepSeek Flash 1214"),
            model("minimax", "MiniMax-M4", "M4", variant = "thinking", origin = ModelOrigin.PC, providerName = "MiniMax"),
            model("minimax", "DeepSeek-Flash-1214", "DeepSeek Flash 1214", variant = "thinking", origin = ModelOrigin.PC, providerName = "MiniMax"),
            model("custom_provider:openrouter", "fireworks/ember-1", "Ember-1", origin = ModelOrigin.PC, providerName = "OpenRouter"),
            model("custom_provider:", "unknown", "Mystery", origin = ModelOrigin.PC),
        )
        val sections = groupModelsForDisplay(models)
        assertEquals(
            listOf("MiniMax", "MiniMax", "OpenRouter", ""),
            sections.map { it.title },
        )
        assertEquals(
            listOf(ModelOrigin.ACCOUNT, ModelOrigin.PC, ModelOrigin.PC, null),
            sections.map { it.origin },
        )
        assertEquals(listOf(false, false, false, true), sections.map { it.ungrouped })
        assertEquals(
            listOf(listOf("MiniMax-M4", "DeepSeek-Flash-1214"), listOf("MiniMax-M4", "DeepSeek-Flash-1214"), listOf("fireworks/ember-1"), listOf("unknown")),
            sections.map { section -> section.models.map { it.modelId } },
        )
        assertEquals(6, sections.sumOf { it.models.size })
    }

    @Test
    fun explicitProviderNameOnLaterEntryNamesWholeGroup() {
        val sections = groupModelsForDisplay(
            listOf(
                model("custom_provider:openrouter", "m1", origin = ModelOrigin.PC),
                model("custom_provider:openrouter", "m2", origin = ModelOrigin.PC, providerName = "OpenRouter"),
            )
        )
        assertEquals(1, sections.size)
        assertEquals("OpenRouter", sections.single().title)
        assertFalse(sections.single().ungrouped)
        assertTrue(sections.single().models.size == 2)
    }
}
