package ru.thepirate.bunny.ui

import androidx.compose.foundation.layout.Spacer
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.exp
import kotlin.math.sqrt

private const val SNOW_GROW_MS = 20_000f
private const val SNOW_SHED_MS = 380f
private const val SNOW_STEP_DP = 2f
private const val SNOW_OVERLAP_DP = 1.5f
private const val SNOW_TAPER_DP = 18f
private const val SNOW_BASE_DP = 1.6f
private const val SNOW_DROP_DP = 10f

private data class SnowDrift(val center: Float, val heightDp: Float, val halfWidthDp: Float, val start: Float)

/** Горки снега: положение по ширине плашки, высота, полуширина и момент начала роста. */
private val SnowDrifts = listOf(
    SnowDrift(0.16f, 5.0f, 26f, 0.00f),
    SnowDrift(0.33f, 7.5f, 34f, 0.10f),
    SnowDrift(0.51f, 4.0f, 24f, 0.28f),
    SnowDrift(0.68f, 6.5f, 30f, 0.04f),
    SnowDrift(0.85f, 4.5f, 26f, 0.20f),
)

/** Цвет снега: в светлой теме с лёгким ледяным оттенком, чтобы слой читался на белом фоне. */
internal fun snowColor(darkTheme: Boolean): Color = if (darkTheme) Color(0xFFEAF1FC) else Color(0xFFE9F2FC)

private fun smoothStep(value: Float): Float {
    val t = value.coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

/** Высота снега над верхней кромкой плашки в точке x, в пикселях; amount от 0 до 1. */
internal fun snowHeightAt(x: Float, width: Float, amount: Float, dp: Float): Float {
    if (amount <= 0f || width <= 0f) return 0f
    val fromEnd = minOf(x, width - x).coerceAtLeast(0f)
    val taper = smoothStep(fromEnd / (SNOW_TAPER_DP * dp))
    if (taper <= 0f) return 0f
    var height = SNOW_BASE_DP * dp * (amount * 4f).coerceIn(0f, 1f)
    SnowDrifts.forEach { drift ->
        val growth = smoothStep((amount - drift.start) / 0.6f)
        if (growth > 0f) {
            val distance = (x / width - drift.center) * width / (drift.halfWidthDp * dp)
            height += drift.heightDp * dp * growth * exp(-distance * distance)
        }
    }
    return height * taper
}

/** На сколько верхняя кромка плашки опускается на скруглении угла в точке x, в пикселях. */
internal fun snowEdgeDrop(x: Float, width: Float, radius: Float): Float {
    val fromEnd = minOf(x, width - x)
    if (fromEnd >= radius) return 0f
    if (fromEnd <= 0f) return radius
    val d = radius - fromEnd
    return radius - sqrt((radius * radius - d * d).coerceAtLeast(0f))
}

/** Снег на плашке: время последнего сброса и высота, набранная к этому моменту. */
private class SnowCap(startMs: Long) {
    private var resetAtMs = startMs
    private var amountAtReset = 0f

    fun amountAt(nowMs: Long): Float {
        val since = nowMs - resetAtMs
        if (since < SNOW_SHED_MS) return amountAtReset
        return ((since - SNOW_SHED_MS) / SNOW_GROW_MS).coerceIn(0f, 1f)
    }

    /** Доля сброса от 0 до 1, пока снег сползает; 0, когда снег снова накапливается. */
    fun shedProgressAt(nowMs: Long): Float {
        val since = nowMs - resetAtMs
        return if (since < SNOW_SHED_MS) since / SNOW_SHED_MS else 0f
    }

    fun shed(nowMs: Long) {
        amountAtReset = amountAt(nowMs)
        resetAtMs = nowMs
    }
}

/**
 * Снег на верхней кромке плашки ввода: слой постепенно вырастает в небольшие горки, а после
 * отправки сообщения сползает вниз и сбрасывается, затем накапливается заново. Рисуется поверх
 * гирлянды, поэтому провод и лампочки не перекрывают снег; обработчиков ввода у слоя нет.
 * Снег непрозрачен и при сбросе уменьшается, а не растворяется.
 */
@Composable
internal fun ChatSnowCap(
    sending: Boolean,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 26.dp,
    chatKey: String = "",
) {
    val clock = rememberFestiveClock()
    // Накопление начинается в момент появления плашки; часы читаются без подписки на перерисовку.
    val cap = remember(chatKey) { SnowCap(Snapshot.withoutReadObservation { clock.value }) }
    LaunchedEffect(sending, cap) {
        if (sending) cap.shed(clock.value)
    }
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val snow = snowColor(dark)
    val edgeColor = Color(0xFF8FA9C9).copy(alpha = 0.5f)
    Spacer(
        modifier = modifier.drawBehind {
            val now = clock.value
            val amount = cap.amountAt(now)
            val shed = cap.shedProgressAt(now)
            if (amount <= 0f || shed >= 1f) return@drawBehind
            val radius = cornerRadius.toPx()
            val dp = density
            val step = SNOW_STEP_DP * dp
            val columns = (size.width / step).toInt() + 1
            val surface = FloatArray(columns + 1)
            val body = Path()
            for (index in 0..columns) {
                val x = (index * step).coerceAtMost(size.width)
                val edge = snowEdgeDrop(x, size.width, radius)
                val height = snowHeightAt(x, size.width, amount * (1f - shed), dp)
                surface[index] = edge - height
                val bottom = edge + minOf(SNOW_OVERLAP_DP * dp, height)
                if (index == 0) body.moveTo(x, bottom) else body.lineTo(x, bottom)
            }
            for (index in columns downTo 0) {
                body.lineTo((index * step).coerceAtMost(size.width), surface[index])
            }
            body.close()
            val top = Path()
            for (index in 0..columns) {
                val x = (index * step).coerceAtMost(size.width)
                if (index == 0) top.moveTo(x, surface[index]) else top.lineTo(x, surface[index])
            }
            translate(top = shed * shed * SNOW_DROP_DP * dp) {
                drawPath(body, color = snow)
                if (!dark) {
                    drawPath(
                        path = top,
                        color = edgeColor,
                        style = Stroke(width = 0.75.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
                    )
                }
            }
        }
    )
}
