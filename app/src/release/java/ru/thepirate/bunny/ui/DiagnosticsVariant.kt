package ru.thepirate.bunny.ui

import androidx.navigation.NavGraphBuilder

// Release builds ship without the Icon check screen, its route and its settings entry.
internal fun NavGraphBuilder.diagnosticsRoute() = Unit

internal fun diagnosticsTitleFor(@Suppress("UNUSED_PARAMETER") route: String): Int? = null

internal fun diagnosticsSection(): SettingsSection? = null
