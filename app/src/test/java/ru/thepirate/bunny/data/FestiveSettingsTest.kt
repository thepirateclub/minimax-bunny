package ru.thepirate.bunny.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Переключатель новогодних украшений: по умолчанию включён и переживает перезапуск. */
class FestiveSettingsTest {
    private class MemoryStorage(var value: Boolean? = null) : FestiveSettingsStorage {
        override fun readEnabled(): Boolean? = value
        override fun writeEnabled(enabled: Boolean) {
            value = enabled
        }
    }

    @Test
    fun defaultsToEnabledWhenNothingSaved() {
        val storage = MemoryStorage()
        val store = FestiveSettingsStore(storage)
        assertTrue(store.load())
        assertTrue(FestiveSettingsController(store).enabled)
    }

    @Test
    fun disablingAndEnablingPersistAcrossReload() {
        val storage = MemoryStorage()
        val controller = FestiveSettingsController(FestiveSettingsStore(storage))
        controller.select(false)
        assertFalse(controller.enabled)
        assertFalse(storage.value ?: true)
        val reloaded = FestiveSettingsController(FestiveSettingsStore(storage))
        assertFalse(reloaded.enabled)
        reloaded.select(true)
        assertTrue(reloaded.enabled)
        assertTrue(storage.value ?: false)
        val again = FestiveSettingsController(FestiveSettingsStore(storage))
        assertTrue(again.enabled)
    }

    @Test
    fun repeatedSameValueDoesNotRewriteStorage() {
        val storage = MemoryStorage(value = true)
        var writes = 0
        val counting = object : FestiveSettingsStorage {
            override fun readEnabled(): Boolean? = storage.readEnabled()
            override fun writeEnabled(enabled: Boolean) {
                writes++
                storage.writeEnabled(enabled)
            }
        }
        val controller = FestiveSettingsController(FestiveSettingsStore(counting))
        controller.select(true)
        assertTrue(writes == 0)
        controller.select(false)
        controller.select(false)
        assertTrue(writes == 1)
    }
}
