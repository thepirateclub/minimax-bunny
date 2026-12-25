package ru.thepirate.bunny.ui

import androidx.compose.foundation.layout.Spacer
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

private val BulbColorsLight = listOf(
    Color(0xFFD9961F),
    Color(0xFFD94B4B),
    Color(0xFF25935B),
    Color(0xFF2E72D0),
    Color(0xFFC86E2A),
)

private val BulbColorsDark = listOf(
    Color(0xFFFFD479),
    Color(0xFFFF7B7B),
    Color(0xFF74E6A4),
    Color(0xFF7CC1FF),
    Color(0xFFFFE9C4),
)

private data class GarlandBulb(
    val center: Offset,
    val color: Color,
    val phase: Float,
    val periodMs: Float,
)

/**
 * Гирлянда по контуру плашки ввода: тонкий провод вдоль скруглённой рамки и лампочки разных
 * цветов, которые плавно зажигаются и гаснут. Свечение мягкое, в тёмной теме заметнее.
 * Слой декоративный: он рисуется поверх рамки, не содержит обработчиков ввода и не создаёт
 * препятствий для поля и кнопок. Время читается только на фазе отрисовки.
 */
@Composable
internal fun ChatContourGarland(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 26.dp,
) {
    val clock = rememberFestiveClock()
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val palette = if (dark) BulbColorsDark else BulbColorsLight
    val wireColor = if (dark) {
        Color(0xFFE2D2B0).copy(alpha = 0.42f)
    } else {
        Color(0xFFB39A6B).copy(alpha = 0.50f)
    }
    val glowStrength = if (dark) 0.44f else 0.34f
    Spacer(
        modifier = modifier.drawWithCache {
            val radius = cornerRadius.toPx()
            val path = Path().apply {
                addRoundRect(RoundRect(Rect(0f, 0f, size.width, size.height), CornerRadius(radius)))
            }
            val measure = PathMeasure().apply { setPath(path, true) }
            val perimeter = measure.length
            val count = (perimeter / 52.dp.toPx()).roundToInt().coerceIn(6, 28)
            val bulbs = List(count) { index ->
                val distance = (index + 0.5f) * perimeter / count
                GarlandBulb(
                    center = measure.getPosition(distance),
                    color = palette[(index * 2 + 1) % palette.size],
                    phase = (index * 0.618034f) % 1f,
                    periodMs = 1900f + (index * 337 % 1400),
                )
            }
            val wireWidth = 0.75.dp.toPx()
            val glowRadius = (if (dark) 6.5f else 6.0f).dp.toPx()
            val coreRadius = (if (dark) 1.75f else 1.65f).dp.toPx()
            onDrawBehind {
                val timeMs = clock.value.toFloat()
                drawPath(
                    path = path,
                    color = wireColor,
                    style = Stroke(width = wireWidth, cap = StrokeCap.Round, join = StrokeJoin.Round),
                )
                bulbs.forEach { bulb ->
                    val wave = sin(2f * PI.toFloat() * (timeMs / bulb.periodMs + bulb.phase))
                    val brightness = 0.25f + 0.75f * (0.5f + 0.5f * wave)
                    val glowAlpha = glowStrength * brightness
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                bulb.color.copy(alpha = glowAlpha),
                                bulb.color.copy(alpha = glowAlpha * 0.35f),
                                Color.Transparent,
                            ),
                            center = bulb.center,
                            radius = glowRadius,
                        ),
                        radius = glowRadius,
                        center = bulb.center,
                    )
                    drawCircle(
                        color = lerp(bulb.color, Color.White, 0.35f * brightness)
                            .copy(alpha = 0.55f + 0.45f * brightness),
                        radius = coreRadius * (0.85f + 0.15f * brightness),
                        center = bulb.center,
                    )
                }
            }
        }
    )
}
