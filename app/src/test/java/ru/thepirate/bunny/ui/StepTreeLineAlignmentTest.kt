package ru.thepirate.bunny.ui

import android.content.Context
import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import ru.thepirate.bunny.R
import ru.thepirate.bunny.ui.theme.BunnyTheme
import kotlin.math.abs

/**
 * Линии дерева шагов приходят в центр строки: к иконке и тексту, а не ниже них.
 * Проверяется по реально нарисованным пикселям снимка, а не по константам:
 * на устройстве линии стояли ниже элементов, и заметить это можно было только глазами.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h820dp-xxhdpi")
class StepTreeLineAlignmentTest : RoboComposeTest() {
    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    private val density: Float
        get() = context.resources.displayMetrics.density

    private var background: Color = Color.White
    private var lineColor: Color = Color.Black

    private fun px(dp: Float): Float = dp * density

    private fun steps(): List<ActivityStep> = listOf(
        ActivityStep(
            kind = StepKind.READ,
            detail = "notes.txt",
            status = ActivityStatus.DONE,
            id = "s1",
            detailText = "First detail line",
        ),
        ActivityStep(kind = StepKind.COMMAND, status = ActivityStatus.DONE, id = "s2"),
        ActivityStep(
            kind = StepKind.EDIT,
            detail = "a very long file name that wraps inside the step column of the tree.png",
            status = ActivityStatus.DONE,
            id = "s3",
        ),
    )

    private fun show(darkTheme: Boolean, expandFirstStep: Boolean) {
        compose.setContent {
            BunnyTheme(darkTheme = darkTheme) {
                background = MaterialTheme.colorScheme.surface
                lineColor = MaterialTheme.colorScheme.outline
                StepsBlock(steps = steps(), live = false)
            }
        }
        settle()
        compose.onNodeWithText(context.getString(R.string.steps_block_expand)).performClick()
        settle()
        if (expandFirstStep) {
            compose.onNodeWithText(context.getString(R.string.step_read_file_done, "notes.txt")).performClick()
            settle()
        }
    }

    /** Снимок реально нарисованного дерева: корневое представление рисуется в bitmap. */
    @Suppress("UNCHECKED_CAST")
    private fun shot(): Bitmap {
        val rule = compose as AndroidComposeTestRule<*, ComponentActivity>
        val parent = rule.activity.findViewById<android.view.ViewGroup>(android.R.id.content)
        val view = parent.getChildAt(0) ?: error("нет корневого представления")
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(android.graphics.Canvas(bitmap))
        return bitmap
    }

    private fun channel(pixel: Int, shift: Int): Int = (pixel shr shift) and 0xFF

    private fun isLine(pixel: Int): Boolean =
        channel(pixel, 24) == 0xFF &&
            abs(channel(pixel, 16) - (lineColor.red * 255f).toInt()) <= 12 &&
            abs(channel(pixel, 8) - (lineColor.green * 255f).toInt()) <= 12 &&
            abs(channel(pixel, 0) - (lineColor.blue * 255f).toInt()) <= 12

    /** Пустое место снимка: прозрачный пиксель или цвет фона темы. */
    private fun isEmpty(pixel: Int): Boolean {
        if (channel(pixel, 24) < 255) return true
        return abs(channel(pixel, 16) - (background.red * 255f).toInt()) <= 6 &&
            abs(channel(pixel, 8) - (background.green * 255f).toInt()) <= 6 &&
            abs(channel(pixel, 0) - (background.blue * 255f).toInt()) <= 6
    }

    private fun textBounds(text: String): Rect =
        compose.onNodeWithText(text, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot

    private fun rowBounds(text: String): Rect =
        compose.onNodeWithText(text).fetchSemanticsNode().boundsInRoot

    /** Центр горизонтальной ветки строки по пикселям снимка. */
    private fun branchLineY(bitmap: Bitmap, row: Rect, depth: Int): Float {
        val rail = StepTreeRailStart.value + StepTreeIndent.value * depth
        val from = (row.left + px(rail + 2f)).toInt()
        val to = (row.left + px(rail + StepTreeBranch.value - 1f)).toInt()
        val need = (to - from) / 2
        var sum = 0f
        var count = 0
        var y = row.top.toInt()
        while (y < row.bottom.toInt()) {
            var ink = 0
            for (x in from..to) if (isLine(bitmap.getPixel(x, y))) ink++
            if (ink >= need) {
                sum += y + 0.5f
                count++
            }
            y++
        }
        assertTrue("ветка строки не найдена на снимке: " + row, count > 0)
        return sum / count
    }

    /** Ветка заканчивается в зазоре до иконки или текста и не доходит до их колонки. */
    private fun assertBranchStopsBeforeContent(bitmap: Bitmap, row: Rect, depth: Int, lineY: Float, reach: Float) {
        val rail = StepTreeRailStart.value + StepTreeIndent.value * depth
        val gapFrom = (row.left + px(rail + reach + 1f)).toInt()
        val contentLeft = (row.left + px(rail + reach + StepTreeGap.value)).toInt()
        val y = lineY.toInt()
        for (x in gapFrom until contentLeft) {
            assertTrue("ветка дошла до иконки или текста: x=" + x + " строка " + row, !isLine(bitmap.getPixel(x, y)))
        }
    }

    /** Строка содержания: собственного узла у неё нет, границы берём по тексту и полям строки. */
    private fun detailRowBounds(text: String, like: Rect): Rect {
        val label = textBounds(text)
        val pad = px(StepTreeDetailTop.value)
        return Rect(like.left, label.top - pad, like.right, label.bottom + pad)
    }

    /**
     * У шага ветка приходит в центр строки, к иконке. У строки содержания иконки нет,
     * поэтому ветка приходит в верхнюю точку текста, а не в середину абзаца.
     */
    private fun assertLineMeetsRowAnchor(
        bitmap: Bitmap,
        text: String,
        depth: Int,
        row: Rect = rowBounds(text),
        detail: Boolean = false,
    ) {
        val label = textBounds(text)
        val lineY = branchLineY(bitmap, row, depth)
        val expected = if (detail) label.top else label.center.y
        val offsetDp = abs(lineY - expected) / density
        assertTrue(
            "ветка приходит не туда: " + text + " линия=" + lineY +
                " ожидалось=" + expected + " смещение=" + offsetDp + " dp",
            offsetDp <= 1.5f,
        )
        val reach = if (detail) StepTreeBranch.value + StepTreeIconColumn.value else StepTreeBranch.value
        assertBranchStopsBeforeContent(bitmap, row, depth, lineY, reach)
    }

    @Test
    fun branchLinesMeetRowAnchorsInLightTheme() {
        show(darkTheme = false, expandFirstStep = true)
        val bitmap = shot()
        assertLineMeetsRowAnchor(bitmap, context.getString(R.string.step_read_file_done, "notes.txt"), depth = 0)
        assertLineMeetsRowAnchor(bitmap, context.getString(R.string.step_command_done), depth = 0)
        assertLineMeetsRowAnchor(
            bitmap,
            context.getString(
                R.string.step_edit_file_done,
                "a very long file name that wraps inside the step column of the tree.png",
            ),
            depth = 0,
        )
        val detailRow = detailRowBounds("First detail line", rowBounds(context.getString(R.string.step_command_done)))
        assertLineMeetsRowAnchor(bitmap, "First detail line", depth = 1, row = detailRow, detail = true)
    }

    @Test
    fun branchLinesMeetRowAnchorsInDarkTheme() {
        show(darkTheme = true, expandFirstStep = true)
        val bitmap = shot()
        assertLineMeetsRowAnchor(bitmap, context.getString(R.string.step_read_file_done, "notes.txt"), depth = 0)
        assertLineMeetsRowAnchor(bitmap, context.getString(R.string.step_command_done), depth = 0)
        val detailRow = detailRowBounds("First detail line", rowBounds(context.getString(R.string.step_command_done)))
        assertLineMeetsRowAnchor(bitmap, "First detail line", depth = 1, row = detailRow, detail = true)
    }

    @Test
    fun trunkDoesNotStartOverToggleRowIcon() {
        show(darkTheme = false, expandFirstStep = false)
        val bitmap = shot()
        val row = rowBounds(context.getString(R.string.steps_block_collapse))
        val fromX = (row.left + px(StepTreeRailStart.value - 2f)).toInt()
        val toX = (row.left + px(StepTreeRailStart.value + 2f)).toInt()
        val iconTop = (row.center.y - px(9f)).toInt()
        val iconBottom = (row.center.y + px(9f)).toInt()
        for (y in (row.top + 1f).toInt() until iconTop) {
            for (x in fromX..toX) {
                assertTrue("ствол над значком строки-переключателя: y=" + y, isEmpty(bitmap.getPixel(x, y)))
            }
        }
        // Ниже значка допустим только круглый конец ствола первой ветки на самой границе строки.
        val capPx = px(StepTreeLineWidth.value) + 1f
        for (y in iconBottom until (row.bottom - capPx).toInt()) {
            for (x in fromX..toX) {
                assertTrue("ствол под значком строки-переключателя: y=" + y, isEmpty(bitmap.getPixel(x, y)))
            }
        }
    }
}
