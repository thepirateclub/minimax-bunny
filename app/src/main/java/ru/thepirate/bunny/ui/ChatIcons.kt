package ru.thepirate.bunny.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/**
 * Единый набор иконок приложения без внешних библиотек.
 * Линейные иконки рисуются в сетке 24x24 одинаковым штрихом 2 dp со скруглениями.
 */
object ChatIcons {
    val Menu: ImageVector = stroke("Menu", "M4 7h16 M4 12h16 M4 17h16")

    val Back: ImageVector = stroke("Back", "M19 12H5 M12 19l-7-7 7-7")

    val ChevronRight: ImageVector = stroke("ChevronRight", "M9 6l6 6-6 6")

    val ChevronDown: ImageVector = stroke("ChevronDown", "M6 9l6 6 6-6")

    val Add: ImageVector = stroke("Add", "M12 5v14 M5 12h14")

    val Close: ImageVector = stroke("Close", "M6 6l12 12 M18 6L6 18")

    val Search: ImageVector = stroke(
        "Search",
        "M11 4a7 7 0 1 0 0 14a7 7 0 0 0 0-14z",
        "M16.5 16.5L21 21",
    )

    val ArrowUp: ImageVector = stroke("ArrowUp", "M12 19V5 M5 12l7-7 7 7")

    val Stop: ImageVector = filled(
        "Stop",
        "M8 6h8a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2H8a2 2 0 0 1-2-2V8a2 2 0 0 1 2-2z",
    )

    val Copy: ImageVector = stroke(
        "Copy",
        "M9 9h9a2 2 0 0 1 2 2v9a2 2 0 0 1-2 2H9a2 2 0 0 1-2-2v-9a2 2 0 0 1 2-2z",
        "M5 15V6a2 2 0 0 1 2-2h9",
    )

    val Refresh: ImageVector = stroke(
        "Refresh",
        "M20 12a8 8 0 1 1-2.34-5.66",
        "M20 4v5h-5",
    )

    val Chats: ImageVector = stroke(
        "Chats",
        "M4 6a2 2 0 0 1 2-2h12a2 2 0 0 1 2 2v9a2 2 0 0 1-2 2h-7l-4 4v-4H6a2 2 0 0 1-2-2V6z",
        "M8 10h8",
        "M8 13h5",
    )

    /** Папка проекта для раздела «Проекты». */
    val Projects: ImageVector = stroke(
        "Projects",
        "M20 20H4a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h3.93a2 2 0 0 1 1.66.9l.82 1.2a2 2 0 0 0 1.66.9H20a2 2 0 0 1 2 2v10a2 2 0 0 1-2 2z",
    )

    /** Часы со стрелкой назад для раздела «История». */
    val History: ImageVector = stroke(
        "History",
        "M4.5 12a7.5 7.5 0 1 0 2.2-5.3",
        "M9.8 6.1L6.7 6.7L7.3 3.6",
        "M12 7.5V12l3.1 1.9",
    )

    val Tasks: ImageVector = stroke(
        "Tasks",
        "M9 6h11 M9 12h11 M9 18h11",
        "M4 6h1.2 M4 12h1.2 M4 18h1.2",
    )

    val Settings: ImageVector = stroke(
        "Settings",
        "M12 9a3 3 0 1 0 0 6a3 3 0 0 0 0-6z",
        "M19.4 15a1.65 1.65 0 0 0 .33 1.82l.06.06a2 2 0 1 1-2.83 2.83l-.06-.06a1.65 1.65 0 0 0-1.82-.33 1.65 1.65 0 0 0-1 1.51V21a2 2 0 0 1-4 0v-.09a1.65 1.65 0 0 0-1.08-1.51 1.65 1.65 0 0 0-1.82.33l-.06.06a2 2 0 1 1-2.83-2.83l.06-.06A1.65 1.65 0 0 0 4.6 15a1.65 1.65 0 0 0-1.51-1H3a2 2 0 0 1 0-4h.09A1.65 1.65 0 0 0 4.6 9a1.65 1.65 0 0 0-.33-1.82l-.06-.06a2 2 0 1 1 2.83-2.83l.06.06A1.65 1.65 0 0 0 9 4.6a1.65 1.65 0 0 0 1-1.51V3a2 2 0 0 1 4 0v.09a1.65 1.65 0 0 0 1 1.51 1.65 1.65 0 0 0 1.82-.33l.06-.06a2 2 0 1 1 2.83 2.83l-.06.06A1.65 1.65 0 0 0 19.4 9c.14.6.68 1.04 1.51 1H21a2 2 0 0 1 0 4h-.09a1.65 1.65 0 0 0-1.51 1z",
    )

    val Grid: ImageVector = stroke(
        "Grid",
        "M4 4h6v6H4z M14 4h6v6h-6z M4 14h6v6H4z M14 14h6v6h-6z",
    )

    val Sparkle: ImageVector = stroke(
        "Sparkle",
        "M12 3l1.9 5.1L19 10l-5.1 1.9L12 17l-1.9-5.1L5 10l5.1-1.9L12 3z",
    )

    val Edit: ImageVector = stroke(
        "Edit",
        "M4 20h4l10.5-10.5a2.12 2.12 0 0 0-3-3L5 17v3z",
        "M13.5 6.5l3 3",
    )

    val View: ImageVector = stroke(
        "View",
        "M2 12s3.5-7 10-7 10 7 10 7-3.5 7-10 7-10-7-10-7z",
        "M12 9a3 3 0 1 0 0 6a3 3 0 0 0 0-6z",
    )

    val Globe: ImageVector = stroke(
        "Globe",
        "M12 3a9 9 0 1 0 0 18a9 9 0 0 0 0-18z",
        "M3 12h18",
        "M12 3c2.5 2.5 2.5 15.5 0 18",
        "M12 3c-2.5 2.5-2.5 15.5 0 18",
    )

    val Terminal: ImageVector = stroke(
        "Terminal",
        "M4 5h16a1 1 0 0 1 1 1v12a1 1 0 0 1-1 1H4a1 1 0 0 1-1-1V6a1 1 0 0 1 1-1z",
        "M7 9l3 3-3 3",
        "M13 15h4",
    )

    val Tool: ImageVector = stroke(
        "Tool",
        "M14.7 6.3a4 4 0 0 0-5.4 5.4L3 18l3 3 6.3-6.3a4 4 0 0 0 5.4-5.4l-2.6 2.6-2.4-.6-.6-2.4 2.6-2.6z",
    )

    val Agent: ImageVector = stroke(
        "Agent",
        "M12 12a4 4 0 1 0 0-8 4 4 0 0 0 0 8z",
        "M4 20c0-3.3 3.6-6 8-6s8 2.7 8 6",
    )

    val Skill: ImageVector = stroke(
        "Skill",
        "M6.5 2H20v20H6.5A2.5 2.5 0 0 1 4 19.5v-15A2.5 2.5 0 0 1 6.5 2z",
        "M4 19.5A2.5 2.5 0 0 1 6.5 17H20",
    )

    val Check: ImageVector = stroke("Check", "M5 12.5l4.5 4.5L19 7", width = 2.2f)

    val Alert: ImageVector = stroke(
        "Alert",
        "M12 3a9 9 0 1 0 0 18a9 9 0 0 0 0-18z",
        "M12 8v5",
        "M12 16.5h.01",
    )

    val Inbox: ImageVector = stroke(
        "Inbox",
        "M4 13l2.5-7.5A2 2 0 0 1 8.4 4h7.2a2 2 0 0 1 1.9 1.5L20 13v5a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2v-5z",
        "M4 13h4l1.5 2h5L16 13h4",
    )

    val Monitor: ImageVector = stroke(
        "Monitor",
        "M4 4h16a1 1 0 0 1 1 1v10a1 1 0 0 1-1 1H4a1 1 0 0 1-1-1V5a1 1 0 0 1 1-1z",
        "M8 20h8",
        "M12 16v4",
    )

    val Link: ImageVector = stroke(
        "Link",
        "M10 13a5 5 0 0 0 7.5.5l2-2a5 5 0 0 0-7-7l-1.1 1.1",
        "M14 11a5 5 0 0 0-7.5-.5l-2 2a5 5 0 0 0 7 7l1.1-1.1",
    )

    val OpenLink: ImageVector = stroke(
        "OpenLink",
        "M14 4h6v6",
        "M20 4l-9 9",
        "M18 13v5a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2V8a2 2 0 0 1 2-2h5",
    )

    val Calendar: ImageVector = stroke(
        "Calendar",
        "M5 5h14a1 1 0 0 1 1 1v13a1 1 0 0 1-1 1H5a1 1 0 0 1-1-1V6a1 1 0 0 1 1-1z",
        "M4 10h16",
        "M8 3v4",
        "M16 3v4",
    )

    val Lock: ImageVector = stroke(
        "Lock",
        "M6 11h12a1 1 0 0 1 1 1v7a1 1 0 0 1-1 1H6a1 1 0 0 1-1-1v-7a1 1 0 0 1 1-1z",
        "M8 11V8a4 4 0 0 1 8 0v3",
    )

    val Help: ImageVector = stroke(
        "Help",
        "M12 3a9 9 0 1 0 0 18a9 9 0 0 0 0-18z",
        "M9.4 9.3a2.6 2.6 0 1 1 3.8 2.3c-.7.4-1.2 1-1.2 1.7",
        "M12 16.7h.01",
    )

    val Tune: ImageVector = stroke(
        "Tune",
        "M4 7h10 M18 7h2 M4 17h4 M12 17h8",
        "M16 5a2 2 0 1 0 0 4a2 2 0 0 0 0-4z",
        "M10 15a2 2 0 1 0 0 4a2 2 0 0 0 0-4z",
    )

    val Play: ImageVector = filled(
        "Play",
        "M8 5.14v13.72a.8.8 0 0 0 1.22.68l11.02-6.86a.8.8 0 0 0 0-1.36L9.22 4.46A.8.8 0 0 0 8 5.14z",
    )

    /**
     * Морковка интерфейса в стиле игровой: приземистый оранжевый корнеплод
     * с толстым тёмно-коричневым контуром, тремя зелёными листьями, бликом и складками.
     * Сетка 24x24, контур общий для маленьких пунктов меню и крупных экранов.
     */
    val Carrot: ImageVector = ImageVector.Builder(
        name = "Carrot",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        val outline = Color(0xFF522D0D)
        val leafGreen = Color(0xFF16CE0F)
        val leafShade = Color(0xFF0A9F0A)
        fun leaf(path: String, shade: String) {
            addPath(
                addPathNodes(path),
                fill = null,
                stroke = SolidColor(outline),
                strokeLineWidth = 3.3f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
            addPath(
                addPathNodes(path),
                fill = null,
                stroke = SolidColor(leafGreen),
                strokeLineWidth = 2.0f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
            addPath(
                addPathNodes(shade),
                fill = null,
                stroke = SolidColor(leafShade),
                strokeLineWidth = 0.45f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }
        // Листья рисуются от дальнего к ближнему: правый, левый, центральный.
        leaf("M17.6 9.0 C18.8 8.6 20.0 7.8 20.4 6.9", "M17.9 9.35 C18.9 9.0 19.8 8.35 20.35 7.55")
        leaf("M16.0 9.2 C15.0 7.4 14.0 5.0 14.2 2.7", "M15.25 7.7 C15.35 6.4 15.15 4.8 14.65 3.4")
        leaf("M17.2 9.0 C16.6 7.0 17.0 4.2 18.4 2.7", "M17.7 8.4 C17.15 6.6 17.55 4.4 18.85 3.0")
        addPath(
            addPathNodes(
                "M11.25 5.45 C13.35 5.25 15.45 6.45 16.9 8.35 C17.9 9.75 18.3 11.25 18.2 12.8 " +
                    "C18.05 14.85 16.85 16.9 14.85 18.6 C12.8 20.3 10.0 21.7 6.8 22.15 " +
                    "C5.25 22.3 4.15 21.5 3.85 19.9 C3.35 17.7 3.45 15.3 4.3 12.95 " +
                    "C5.25 10.35 6.85 8.05 8.85 6.55 C9.6 6.0 10.4 5.6 11.25 5.45 Z",
            ),
            fill = Brush.linearGradient(
                colors = listOf(
                    Color(0xFFFCD777),
                    Color(0xFFFFA51A),
                    Color(0xFFFA780A),
                    Color(0xFFE75E08),
                    Color(0xFFD84A06),
                ),
                start = Offset(7.5f, 7f),
                end = Offset(15.5f, 16f),
            ),
            stroke = SolidColor(outline),
            strokeLineWidth = 1.65f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        )
        addPath(
            addPathNodes("M8.9 6.35 C7.75 6.9 6.85 7.95 6.35 9.35"),
            fill = null,
            stroke = SolidColor(Color(0xFFFBD67A)),
            strokeLineWidth = 0.6f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        )
        addPath(
            addPathNodes("M5.15 11.4 C4.75 12.4 4.55 13.5 4.65 14.6"),
            fill = null,
            stroke = SolidColor(Color(0xFFFBD67A)),
            strokeLineWidth = 0.55f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        )
        addPath(
            addPathNodes("M10.2 6.5 a0.8 0.8 0 1 0 0 1.6 a0.8 0.8 0 1 0 0 -1.6 Z"),
            fill = SolidColor(Color(0xFFFBD67A)),
        )
        addPath(
            addPathNodes("M12.6 13.9 C13.5 14.3 14.3 15.2 14.8 16.5"),
            fill = null,
            stroke = SolidColor(Color(0xFFD24B00)),
            strokeLineWidth = 0.55f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        )
        addPath(
            addPathNodes("M8.3 18.0 C8.9 18.9 9.6 19.5 10.5 19.9"),
            fill = null,
            stroke = SolidColor(Color(0xFFD24B00)),
            strokeLineWidth = 0.55f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        )
    }.build()

    private fun stroke(name: String, vararg paths: String, width: Float = 2f): ImageVector =
        ImageVector.Builder(
            name = name,
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            paths.forEach { path ->
                addPath(
                    pathData = addPathNodes(path),
                    fill = null,
                    stroke = SolidColor(Color.Black),
                    strokeLineWidth = width,
                    strokeLineCap = StrokeCap.Round,
                    strokeLineJoin = StrokeJoin.Round,
                )
            }
        }.build()

    private fun filled(name: String, path: String): ImageVector =
        ImageVector.Builder(
            name = name,
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).addPath(
            pathData = addPathNodes(path),
            fill = SolidColor(Color.Black),
        ).build()
}
