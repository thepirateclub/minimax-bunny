package ru.thepirate.bunny.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.thepirate.bunny.data.CloudModel

/** Список моделей различает записи по provider, model и variant и отмечает только выбранную. */
class ModelSettingsListTest {
    private fun model(providerId: String, modelId: String, variant: String? = null) =
        CloudModel(providerId, modelId, modelId, false, variant)

    @Test
    fun listKeyKeepsEntriesWithDifferentVariantsApart() {
        val thinking = model("custom_provider:openrouter", "fireworks/ember-1", "thinking")
        val plain = model("custom_provider:openrouter", "fireworks/ember-1")
        assertNotEquals(modelListKey(thinking), modelListKey(plain))
        assertEquals(
            modelListKey(thinking),
            modelListKey(model("custom_provider:openrouter", "fireworks/ember-1", "thinking")),
        )
        assertNotEquals(
            modelListKey(model("minimax", "MiniMax-M4")),
            modelListKey(model("custom_provider:openrouter", "MiniMax-M4")),
        )
    }

    @Test
    fun onlyTheEntryWithSelectedVariantIsHighlighted() {
        val thinking = model("custom_provider:openrouter", "fireworks/ember-1", "thinking")
        val plain = model("custom_provider:openrouter", "fireworks/ember-1")
        assertTrue(isSelectedModel(thinking, thinking))
        assertFalse(isSelectedModel(thinking, plain))
        assertFalse(isSelectedModel(plain, thinking))
        assertFalse(isSelectedModel(null, thinking))
        assertTrue(isSelectedModel(model("minimax", "MiniMax-M4"), model("minimax", "MiniMax-M4")))
        assertFalse(isSelectedModel(model("minimax", "MiniMax-M4"), model("minimax", "MiniMax-M3")))
    }
}
