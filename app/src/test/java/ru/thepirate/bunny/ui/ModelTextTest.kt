package ru.thepirate.bunny.ui

import org.junit.Assert.assertEquals
import org.junit.Test
import ru.thepirate.bunny.data.CloudModel
import ru.thepirate.bunny.data.ModelOrigin

class ModelTextTest {
    @Test
    fun customPcModelUsesHumanDisplayName() {
        val model = CloudModel(
            providerId = "custom_provider:openrouter",
            modelId = "fireworks/ember-1",
            displayName = "Ember-1",
            selected = false,
            variant = null,
            origin = ModelOrigin.PC,
        )
        assertEquals("Ember 1", humanModelName(model))
    }

    @Test
    fun accountModelUsesDisplayNameAndStripsPath() {
        assertEquals(
            "DeepSeek Flash 1214",
            humanModelName(CloudModel("minimax", "DeepSeek-Flash", "DeepSeek-Flash-1214", false, null)),
        )
        assertEquals(
            "Qwen 3",
            humanModelName(
                CloudModel("custom_provider:x", "vendor/qwen-3", "", false, null, ModelOrigin.PC)
            ),
        )
    }
}
