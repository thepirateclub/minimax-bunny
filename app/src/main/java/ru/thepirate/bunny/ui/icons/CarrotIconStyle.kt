package ru.thepirate.bunny.ui.icons

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/**
 * Палитра набора иконок. Цвета сняты с готовой картинки морковки game_carrot.png:
 * тёмно-коричневый контур, тело от светло-оранжевого к густому оранжевому,
 * зелёный лист и светлый блик. Иконки рисуются теми же цветами, поэтому смотрятся
 * с морковкой одним набором.
 */
internal object CarrotPalette {
    val Ink = Color(0xFF5A3210)
    val LeafInk = Color(0xFF16631D)
    val BodyTop = Color(0xFFFDB93C)
    val BodyBottom = Color(0xFFF97A0C)
    val LeafTop = Color(0xFF45E052)
    val LeafBottom = Color(0xFF03B803)
    val PaperTop = Color(0xFFFFF8E8)
    val PaperBottom = Color(0xFFFCE4BE)
    val Shine = Color(0xFFFFE9A8)
}

/** Роль заливки: тело морковки, лист, бумага или контур. */
internal enum class Tone { BODY, LEAF, PAPER, INK }

/** Слой иконки. Слои рисуются в порядке записи. */
internal sealed interface Layer

/**
 * Замкнутая форма с заливкой и контуром. Вырезы (holes) прозрачны и контура не имеют:
 * поэтому деталь видна и в цветном виде, и при одноцветном тонировании.
 */
internal data class Fill(
    val path: String,
    val tone: Tone = Tone.BODY,
    val outline: Boolean = true,
    val holes: List<String> = emptyList(),
) : Layer

/** Толстый штрих с контуром: сначала контур, потом тело, поэтому пересечения сливаются. */
internal data class Bar(
    val path: String,
    val width: Float = 2.8f,
    val tone: Tone = Tone.BODY,
    /**
     * Толщина штриха в одноцветном виде без контура. Нужна плотным формам: в одноцветном виде
     * контур и тело сливаются в одну полосу, и близкие нити скрепки сходятся в пятно.
     */
    val monoWidth: Float? = null,
) : Layer

/** Точка без контура. */
internal data class Dot(
    val cx: Float,
    val cy: Float,
    val r: Float,
    val tone: Tone = Tone.INK,
) : Layer

/** Линия контура поверх формы: деталь на бумаге, экране или листе. */
internal data class Line(val path: String, val width: Float = 1.5f) : Layer

/** Блик на теле: только в цветном виде, при тонировании не рисуется. */
internal data class Shine(val path: String, val width: Float = 1.1f) : Layer

/** Поворот группы слоёв вокруг центра сетки. */
internal data class Rotated(val degrees: Float, val layers: List<Layer>) : Layer

/** Сетка 24x24, контур 1.5 и толщина штриха 2.8 едины для всех иконок набора. */
private const val GRID = 24f
private const val OUTLINE = 1.5f

/** Одна иконка набора: цветной вид и одноцветный вид из одной геометрии. */
internal class CarrotGlyph(
    val id: String,
    val nameRes: Int,
    val layers: List<Layer>,
) {
    val color: ImageVector by lazy { buildCarrotIcon(id, layers, mono = false) }
    val mono: ImageVector by lazy { buildCarrotIcon(id, layers, mono = true) }
}

internal fun buildCarrotIcon(id: String, layers: List<Layer>, mono: Boolean): ImageVector {
    val builder = ImageVector.Builder(
        name = id + if (mono) "Mono" else "",
        defaultWidth = GRID.dp,
        defaultHeight = GRID.dp,
        viewportWidth = GRID,
        viewportHeight = GRID,
    )
    layers.forEach { addLayer(builder, it, mono) }
    return builder.build()
}

private fun addLayer(builder: ImageVector.Builder, layer: Layer, mono: Boolean) {
    when (layer) {
        is Fill -> {
            val data = if (layer.holes.isEmpty()) layer.path else layer.path + layer.holes.joinToString(" ")
            builder.addPath(
                pathData = addPathNodes(data),
                pathFillType = if (layer.holes.isEmpty()) PathFillType.NonZero else PathFillType.EvenOdd,
                fill = fillBrush(layer.tone, mono),
            )
            if (layer.outline) {
                builder.addPath(
                    pathData = addPathNodes(layer.path),
                    stroke = inkBrush(layer.tone, mono),
                    strokeLineWidth = OUTLINE,
                    strokeLineCap = StrokeCap.Round,
                    strokeLineJoin = StrokeJoin.Round,
                )
            }
        }
        is Bar -> {
            if (mono && layer.monoWidth != null) {
                builder.addPath(
                    pathData = addPathNodes(layer.path),
                    stroke = inkBrush(layer.tone, mono),
                    strokeLineWidth = layer.monoWidth,
                    strokeLineCap = StrokeCap.Round,
                    strokeLineJoin = StrokeJoin.Round,
                )
            } else {
                builder.addPath(
                    pathData = addPathNodes(layer.path),
                    stroke = inkBrush(layer.tone, mono),
                    strokeLineWidth = layer.width + OUTLINE,
                    strokeLineCap = StrokeCap.Round,
                    strokeLineJoin = StrokeJoin.Round,
                )
                builder.addPath(
                    pathData = addPathNodes(layer.path),
                    stroke = fillBrush(layer.tone, mono),
                    strokeLineWidth = layer.width,
                    strokeLineCap = StrokeCap.Round,
                    strokeLineJoin = StrokeJoin.Round,
                )
            }
        }
        is Dot -> builder.addPath(
            pathData = addPathNodes(circlePath(layer.cx, layer.cy, layer.r)),
            fill = fillBrush(layer.tone, mono),
        )
        is Line -> builder.addPath(
            pathData = addPathNodes(layer.path),
            stroke = inkBrush(Tone.BODY, mono),
            strokeLineWidth = layer.width,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        )
        is Shine -> if (!mono) {
            builder.addPath(
                pathData = addPathNodes(layer.path),
                stroke = SolidColor(CarrotPalette.Shine),
                strokeLineWidth = layer.width,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }
        is Rotated -> {
            builder.addGroup(
                name = "rot" + layer.degrees,
                rotate = layer.degrees,
                pivotX = GRID / 2f,
                pivotY = GRID / 2f,
            )
            layer.layers.forEach { addLayer(builder, it, mono) }
            builder.clearGroup()
        }
    }
}

private fun fillBrush(tone: Tone, mono: Boolean): Brush = when {
    mono -> SolidColor(Color.Black.copy(alpha = monoAlpha(tone)))
    tone == Tone.BODY -> shade(CarrotPalette.BodyTop, CarrotPalette.BodyBottom)
    tone == Tone.LEAF -> shade(CarrotPalette.LeafTop, CarrotPalette.LeafBottom)
    tone == Tone.PAPER -> shade(CarrotPalette.PaperTop, CarrotPalette.PaperBottom)
    else -> SolidColor(CarrotPalette.Ink)
}

private fun inkBrush(tone: Tone, mono: Boolean): Brush = when {
    mono -> SolidColor(Color.Black)
    tone == Tone.LEAF -> SolidColor(CarrotPalette.LeafInk)
    else -> SolidColor(CarrotPalette.Ink)
}

/** В одноцветном виде тело полупрозрачно, поэтому контур и вырезы остаются читаемыми. */
private fun monoAlpha(tone: Tone): Float = when (tone) {
    Tone.BODY -> 0.3f
    Tone.LEAF -> 0.55f
    Tone.PAPER -> 0.14f
    Tone.INK -> 1f
}

private fun shade(top: Color, bottom: Color): Brush = Brush.linearGradient(
    colors = listOf(top, bottom),
    start = Offset(0f, 3f),
    end = Offset(0f, 21f),
)

/** Круг в виде пути: центр и радиус. */
internal fun circlePath(cx: Float, cy: Float, r: Float): String {
    val d = 2 * r
    return "M${num(cx - r)} ${num(cy)}a${num(r)} ${num(r)} 0 1 0 ${num(d)} 0a${num(r)} ${num(r)} 0 1 0 ${num(-d)} 0z"
}

/** Скруглённый прямоугольник: левый верхний угол, размеры и радиус. */
internal fun roundRectPath(x: Float, y: Float, w: Float, h: Float, r: Float): String {
    val x2 = x + w
    val y2 = y + h
    return "M${num(x + r)} ${num(y)}H${num(x2 - r)}a${num(r)} ${num(r)} 0 0 1 ${num(r)} ${num(r)}" +
        "V${num(y2 - r)}a${num(r)} ${num(r)} 0 0 1 ${num(-r)} ${num(r)}H${num(x + r)}" +
        "a${num(r)} ${num(r)} 0 0 1 ${num(-r)} ${num(-r)}V${num(y + r)}" +
        "a${num(r)} ${num(r)} 0 0 1 ${num(r)} ${num(-r)}z"
}

/** Число без лишних нулей: пути читаются как в редакторе. */
internal fun num(value: Float): String {
    val rounded = Math.round(value * 100f) / 100f
    val whole = rounded.toInt()
    return if (rounded == whole.toFloat()) whole.toString() else rounded.toString()
}
