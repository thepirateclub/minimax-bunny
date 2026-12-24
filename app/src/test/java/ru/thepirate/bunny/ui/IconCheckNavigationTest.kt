package ru.thepirate.bunny.ui

import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import ru.thepirate.bunny.R
import ru.thepirate.bunny.data.BunnyController
import ru.thepirate.bunny.ui.theme.BunnyTheme

/** Пункт Icon check в настройках ведёт на экран проверки иконок; в шторке меню такого пункта нет. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w400dp-h1000dp-xhdpi")
class IconCheckNavigationTest {
    @get:Rule
    val host = composeHostRule()

    @Test
    fun settingsIconCheckOpensTheIconCheckScreen() {
        BunnyController.get(host.compose.activity).onboarding.skip()
        host.compose.mainClock.autoAdvance = true
        host.compose.setContent { BunnyTheme { BunnyApp() } }
        host.compose.waitForIdle()

        host.compose.onNodeWithContentDescription(host.text(R.string.nav_menu_open)).performClick()
        host.compose.waitForIdle()
        host.compose.onNodeWithText(host.text(R.string.settings_icon_check)).assertDoesNotExist()
        host.compose.onNodeWithText(host.text(R.string.icon_check_title)).assertDoesNotExist()

        host.compose.onNodeWithText(host.text(R.string.nav_settings)).performClick()
        host.compose.waitForIdle()
        host.compose.onNodeWithText(host.text(R.string.settings_section_diagnostics)).assertExists()
        host.compose.onNodeWithText(host.text(R.string.settings_icon_check_subtitle)).assertExists()

        host.compose.onNodeWithText(host.text(R.string.settings_icon_check)).performClick()
        host.compose.waitForIdle()
        host.compose.onNodeWithText(host.text(R.string.icon_check_hint)).assertExists()
        host.compose.onNodeWithText(host.text(R.string.icon_check_title)).assertExists()
    }
}