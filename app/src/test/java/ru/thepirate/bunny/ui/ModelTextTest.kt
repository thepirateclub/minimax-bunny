package ru.thepirate.bunny.ui

import org.junit.Assert.assertEquals
import org.junit.Test
import ru.thepirate.bunny.data.CloudModel

/** Имя модели показывается ровно как пришло в ответе ПК, без переименований. */
class ModelTextTest {
    @Test
    fun displayNameIsShownAsCame() {
        val model = CloudModel(
            providerId = "custom_provider:openrouter",
            modelId = "fireworks/ember-1",
            displayName = "Ember-1",
            selected = false,
            variant = null,
        )
        assertEquals("Ember-1", modelDisplayName(model))
    }

    @Test
    fun fallsBackToModelIdAndKeepsSlashesAndCase() {
        assertEquals(
            "DeepSeek-Flash-1214",
            modelDisplayName(CloudModel("minimax", "DeepSeek-Flash", "DeepSeek-Flash-1214", false, null)),
        )
        assertEquals(
            "vendor/qwen-3",
            modelDisplayName(CloudModel("custom_provider:x", "vendor/qwen-3", "  ", false, null)),
        )
    }
}
