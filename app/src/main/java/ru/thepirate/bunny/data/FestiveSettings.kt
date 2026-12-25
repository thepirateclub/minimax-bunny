package ru.thepirate.bunny.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Хранение переключателя новогодних украшений: без сохранённого выбора они включены. */
interface FestiveSettingsStorage {
    fun readEnabled(): Boolean?
    fun writeEnabled(enabled: Boolean)
}

/** Приватное хранение переключателя в SharedPreferences устройства. */
class PrefsFestiveSettingsStorage(context: Context) : FestiveSettingsStorage {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    override fun readEnabled(): Boolean? =
        if (prefs.contains(KEY_ENABLED)) prefs.getBoolean(KEY_ENABLED, true) else null

    override fun writeEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_ENABLED, enabled).apply()
    }

    private companion object {
        const val PREFS_NAME = "bunny_festive"
        const val KEY_ENABLED = "enabled"
    }
}

/** Чтение и запись переключателя; без сохранённого значения украшения включены. */
class FestiveSettingsStore(private val storage: FestiveSettingsStorage) {
    constructor(context: Context) : this(PrefsFestiveSettingsStorage(context))

    fun load(): Boolean = storage.readEnabled() ?: true

    fun save(enabled: Boolean) {
        storage.writeEnabled(enabled)
    }
}

/** Текущее состояние новогодних украшений в процессе; выбор сохраняется сразу. */
class FestiveSettingsController internal constructor(private val store: FestiveSettingsStore) {
    constructor(context: Context) : this(FestiveSettingsStore(context.applicationContext))

    var enabled by mutableStateOf(store.load())
        private set

    fun select(enabled: Boolean) {
        if (this.enabled == enabled) return
        store.save(enabled)
        this.enabled = enabled
    }

    companion object {
        @Volatile
        private var instance: FestiveSettingsController? = null

        fun get(context: Context): FestiveSettingsController =
            instance ?: synchronized(this) {
                instance ?: FestiveSettingsController(context).also { instance = it }
            }

        /** Сброс состояния хранилища между тестами; в приложении не вызывается. */
        internal fun resetForTests(context: Context) {
            instance = null
            context.applicationContext
                .getSharedPreferences("bunny_festive", Context.MODE_PRIVATE)
                .edit()
                .clear()
                .apply()
        }
    }
}
