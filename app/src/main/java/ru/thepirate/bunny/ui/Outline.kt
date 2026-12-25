package ru.thepirate.bunny.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Волосяная толщина контура плашек и карточек чата: 0.5 dp вместо прежнего 1 dp. */
val BunnyHairline: Dp = 0.5.dp

/** Мягкий нейтральный контур: приглушённый outlineVariant, который не спорит с фоном. */
@Composable
fun bunnyOutlineColor(): Color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)

/** Мягкий акцентный контур активного поля ввода: слабее прежнего primary на 55 %. */
@Composable
fun bunnyActiveOutlineColor(): Color = MaterialTheme.colorScheme.primary.copy(alpha = 0.38f)

/** Тонкий контур плашек, карточек и разделителей чата: волосяная линия и мягкий цвет. */
@Composable
fun bunnyHairlineBorder(color: Color = bunnyOutlineColor()): BorderStroke =
    BorderStroke(BunnyHairline, color)
