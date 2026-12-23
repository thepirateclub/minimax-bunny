package ru.thepirate.bunny

import android.content.Context
import android.content.res.Configuration
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.mutableStateOf
import ru.thepirate.bunny.data.LanguageSettingsController
import ru.thepirate.bunny.data.UiLanguage
import ru.thepirate.bunny.ui.BunnyApp
import ru.thepirate.bunny.ui.theme.BunnyTheme
import java.util.Locale

class MainActivity : ComponentActivity() {
    private val languageState = mutableStateOf(UiLanguage.ENGLISH)

    override fun attachBaseContext(newBase: Context) {
        val saved = LanguageSettingsController.get(newBase).language
        languageState.value = saved
        super.attachBaseContext(localizedContext(newBase, saved))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val controller = LanguageSettingsController.get(this)
        languageState.value = controller.language
        setContent {
            val language = languageState.value
            BunnyTheme {
                BunnyApp(
                    onLanguageSelected = { selected ->
                        controller.select(selected)
                        languageState.value = selected
                        recreate()
                    },
                )
            }
        }
    }

    private fun localizedContext(base: Context, language: UiLanguage): Context =
        base.createConfigurationContext(localizedConfiguration(base.resources.configuration, language))
}


/**
 * Чистая часть локализации контекста: конфигурация с локалью выбранного языка.
 * Проверяется unit-тестом без устройства; сама проводка attachBaseContext
 * остаётся Android-кодом и unit-тестом не покрывается.
 */
internal fun appliedLocales(language: UiLanguage): List<Locale> = listOf(language.locale)

internal fun localizedConfiguration(base: Configuration, language: UiLanguage): Configuration {
    val config = Configuration(base)
    val locales = appliedLocales(language)
    config.setLocale(locales.first())
    config.setLocales(android.os.LocaleList(locales.first()))
    return config
}
