package ru.thepirate.bunny.ui

import androidx.compose.ui.unit.dp

/**
 * Единые размеры иконок набора. Других размеров в интерфейсе нет:
 * 12 dp - значок в кружке статуса, 16 dp - строка и дерево шагов, 20 dp - кнопка и значок,
 * 24 dp - панель и шторка, 32 dp - крупный значок пустого состояния.
 */
object BunnyIconSize {
    val Tiny = 12.dp
    val Small = 16.dp
    val Medium = 20.dp
    val Large = 24.dp
    val XLarge = 32.dp
}

/** Единые радиусы: карточка, элемент управления, чип. */
object BunnyRadius {
    val Card = 20.dp
    val Control = 14.dp
    val Chip = 12.dp
}

/** Единые размеры круглого значка с иконкой: обычный и крупный. */
object BunnyBadgeSize {
    val Medium = 40.dp
    val Large = 72.dp
}
