package ru.thepirate.bunny.ui

import androidx.compose.runtime.staticCompositionLocalOf

/** Источник времени для ожидания и подсказок: приложение читает системные часы, тесты подменяют через CompositionLocal. */
internal interface BunnyTimeSource {
    fun nowMs(): Long
}

internal object SystemBunnyTimeSource : BunnyTimeSource {
    override fun nowMs(): Long = System.currentTimeMillis()
}

internal val LocalBunnyTimeSource = staticCompositionLocalOf<BunnyTimeSource> { SystemBunnyTimeSource }
