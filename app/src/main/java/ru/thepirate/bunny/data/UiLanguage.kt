package ru.thepirate.bunny.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.Locale

/** Язык интерфейса: без сохранённого выбора используется английский. */
enum class UiLanguage(val tag: String, val locale: Locale) {
    ENGLISH("en", Locale.ENGLISH),
    RUSSIAN("ru", Locale.forLanguageTag("ru")),
    ;

    companion object {
        fun fromTag(tag: String?): UiLanguage {
            val language = tag?.trim()?.lowercase()?.substringBefore('-')?.substringBefore('_')
            return if (language == RUSSIAN.tag) RUSSIAN else ENGLISH
        }
    }
}

/** Чтение и запись сырого тега языка: на устройстве это SharedPreferences. */
interface UiLanguageStorage {
    fun readTag(): String?
    fun writeTag(tag: String)
}

/** Приватное хранение выбора языка интерфейса в SharedPreferences устройства. */
class PrefsUiLanguageStorage(context: Context) : UiLanguageStorage {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    override fun readTag(): String? = prefs.getString(KEY_LANGUAGE, null)

    override fun writeTag(tag: String) {
        prefs.edit().putString(KEY_LANGUAGE, tag).apply()
    }

    private companion object {
        const val PREFS_NAME = "bunny_language"
        const val KEY_LANGUAGE = "language"
    }
}

/** Хранение и загрузка выбора языка; без сохранённого значения используется английский. */
class UiLanguageStore(private val storage: UiLanguageStorage) {
    constructor(context: Context) : this(PrefsUiLanguageStorage(context))

    fun load(): UiLanguage = UiLanguage.fromTag(storage.readTag())

    fun save(language: UiLanguage) {
        storage.writeTag(language.tag)
    }
}

/** Текущий язык интерфейса в процессе приложения; выбор сохраняется сразу. */
class LanguageSettingsController internal constructor(private val store: UiLanguageStore) {
    constructor(context: Context) : this(UiLanguageStore(context.applicationContext))

    var language by mutableStateOf(store.load())
        private set

    fun select(language: UiLanguage) {
        if (this.language == language) return
        store.save(language)
        this.language = language
    }

    companion object {
        @Volatile
        private var instance: LanguageSettingsController? = null

        fun get(context: Context): LanguageSettingsController =
            instance ?: synchronized(this) {
                instance ?: LanguageSettingsController(context).also { instance = it }
            }
    }
}
