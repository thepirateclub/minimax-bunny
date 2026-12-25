package ru.thepirate.bunny.ui

import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.foundation.Canvas
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlin.math.PI
import kotlin.math.floor
import kotlin.math.sin

private const val MAX_FRAME_GAP_MS = 120L
private const val FRAME_STEP_MS = 32L
private const val TWO_PI = 2f * PI.toFloat()

/**
 * Часы новогоднего оформления: миллисекунды анимации, которые идут только пока экран активен
 * (RESUMED). В фоне и на остановленном экране цикл кадров отменяется, время замирает.
 */
@Composable
internal fun rememberFestiveClock(): State<Long> {
    val lifecycleOwner = LocalLifecycleOwner.current
    var running by remember(lifecycleOwner) {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, _ ->
            running = lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val elapsed = remember { mutableLongStateOf(0L) }
    LaunchedEffect(running) {
        if (!running) return@LaunchedEffect
        var previous: Long? = null
        var pending = 0L
        while (true) {
            withInfiniteAnimationFrameNanos { frameNanos ->
                val last = previous
                if (last != null) {
                    val deltaMs = (frameNanos - last) / 1_000_000L
                    if (deltaMs in 0L..MAX_FRAME_GAP_MS) {
                        pending += deltaMs
                        // Состояние меняется не чаще 30 раз в секунду: остальные кадры не перерисовываются.
                        if (pending >= FRAME_STEP_MS) {
                            elapsed.longValue += pending
                            pending = 0L
                        }
                    }
                }
                previous = frameNanos
            }
        }
    }
    return elapsed
}

private data class FallingLight(
    val x: Float,
    val offset: Float,
    val speed: Float,
    val radiusDp: Float,
    val swayDp: Float,
    val swayHz: Float,
    val phase: Float,
    val tone: Int,
)

/** Постоянный набор частиц: форма и путь не меняются от кадра к кадру, не нужен Random. */
private val FallingLights: List<FallingLight> = List(13) { index ->
    fun unit(salt: Int): Float {
        val seed = index * 7919 + 104729
        return ((seed * (salt * 31 + 17) + salt * 977) % 1000) / 1000f
    }
    FallingLight(
        x = (index * 0.618034f + unit(1) * 0.28f) % 1f,
        offset = unit(2),
        speed = 0.036f + 0.028f * unit(3),
        radiusDp = 2.0f + 2.2f * unit(4),
        swayDp = 6f + 16f * unit(5),
        swayHz = 0.05f + 0.07f * unit(6),
        phase = unit(7) * TWO_PI,
        tone = index % 4,
    )
}

private val LightFallingTones = listOf(
    Color(0xFFD99A2B),
    Color(0xFFD9534F),
    Color(0xFF2E9D63),
    Color(0xFF3D7FD9),
)

private val DarkFallingTones = listOf(
    Color(0xFFFFD58A),
    Color(0xFFFF8A80),
    Color(0xFF8FE8B0),
    Color(0xFF9FD0FF),
)

/**
 * Падающий свет за сообщениями: редкие мягкие частицы медленно опускаются сверху вниз.
 * Слой рисуется под содержимым чата и не имеет обработчиков ввода, поэтому не перехватывает
 * нажатия и прокрутку; состояние читается только на фазе отрисовки, без перерисовки композиции.
 */
@Composable
internal fun FallingLightLayer(modifier: Modifier = Modifier) {
    val clock = rememberFestiveClock()
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val tones = if (dark) DarkFallingTones else LightFallingTones
    val glowAlpha = if (dark) 0.20f else 0.24f
    val coreAlpha = if (dark) 0.46f else 0.42f
    Canvas(modifier = modifier) {
        val time = clock.value / 1000f
        val width = size.width
        val height = size.height
        val top = -30.dp.toPx()
        val travel = height + 60.dp.toPx()
        FallingLights.forEach { light ->
            val progress = time * light.speed + light.offset
            val cycle = progress - floor(progress)
            val y = top + cycle * travel
            val sway = sin(time * light.swayHz * TWO_PI + light.phase) * light.swayDp.dp.toPx()
            val x = (light.x * width + sway).coerceIn(-24f, width + 24f)
            val edge = sin(cycle * PI).toFloat().coerceIn(0f, 1f)
            val twinkle = 0.7f + 0.3f * sin(time * 0.9f + light.phase)
            val glow = glowAlpha * edge * twinkle
            val core = coreAlpha * edge * twinkle
            val radius = light.radiusDp.dp.toPx()
            val halo = radius * 3.6f
            val color = tones[light.tone]
            val center = Offset(x, y)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        color.copy(alpha = glow),
                        color.copy(alpha = glow * 0.4f),
                        Color.Transparent,
                    ),
                    center = center,
                    radius = halo,
                ),
                radius = halo,
                center = center,
            )
            drawCircle(
                color = color.copy(alpha = core),
                radius = radius * 0.6f,
                center = center,
            )
        }
    }
}
