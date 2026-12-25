package ru.thepirate.bunny.ui

import androidx.annotation.StringRes
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import ru.thepirate.bunny.R

// Debug builds only: the Icon check screen, its route and its settings entry.
internal const val ICON_CHECK_ROUTE = "settings/icon_check"

internal fun NavGraphBuilder.diagnosticsRoute() {
    composable(ICON_CHECK_ROUTE) { IconCheckScreen() }
}

@StringRes
internal fun diagnosticsTitleFor(route: String): Int? =
    if (route == ICON_CHECK_ROUTE) R.string.icon_check_title else null

internal fun diagnosticsSection(): SettingsSection? = SettingsSection(
    R.string.settings_section_diagnostics,
    listOf(
        SettingsItem(
            titleRes = R.string.settings_icon_check,
            icon = UiIcon.Vector(ChatIcons.View),
            route = ICON_CHECK_ROUTE,
            subtitleRes = R.string.settings_icon_check_subtitle,
        ),
    ),
)
