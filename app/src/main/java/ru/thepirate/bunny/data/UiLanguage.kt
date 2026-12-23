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
        fun fromTag(tag: String?): UiLanguage = when (tag?.trim()?.lowercase()) {
            RUSSIAN.tag -> RUSSIAN
            else -> ENGLISH
        }
    }
}

/** Приватное хранение выбора языка интерфейса на устройстве. */
class UiLanguageStore(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun load(): UiLanguage = UiLanguage.fromTag(prefs.getString(KEY_LANGUAGE, null))

    fun save(language: UiLanguage) {
        prefs.edit().putString(KEY_LANGUAGE, language.tag).apply()
    }

    private companion object {
        const val PREFS_NAME = "bunny_language"
        const val KEY_LANGUAGE = "language"
    }
}

/** Текущий язык интерфейса в процессе приложения; выбор сохраняется сразу. */
class LanguageSettingsController(context: Context) {
    private val store = UiLanguageStore(context.applicationContext)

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
