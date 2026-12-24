package ru.thepirate.bunny.ui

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

    /** Морковка по образцу: оранжевый корнеплод, розовый кончик, зелёная ботва, наклон вправо-вниз. */
    val Carrot: ImageVector = ImageVector.Builder(
        name = "Carrot",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        addPath(
            addPathNodes("M14.3 8.8 C13.4 6.4 13.6 3.9 15.2 2.3 C16.8 3.7 17.3 6.1 16.3 8.8 Z"),
            fill = SolidColor(Color(0xFF5DBB46)),
        )
        addPath(
            addPathNodes("M15.6 9.0 C16.6 6.7 18.5 5.1 20.7 5.0 C20.8 7.2 19.4 9.3 17.0 10.0 Z"),
            fill = SolidColor(Color(0xFF4BA83C)),
        )
        addPath(
            addPathNodes("M15.0 7.4 C17.2 8.5 17.8 11.1 16.4 13.2 C13.6 16.9 9.5 20.7 5.3 22.3 C4.4 22.6 3.5 21.7 3.9 20.8 C5.7 17.0 8.5 12.4 11.7 9.2 C12.7 8.1 14.1 7.1 15.0 7.4 Z"),
            fill = SolidColor(Color(0xFFF58A2B)),
        )
        addPath(
            addPathNodes("M5.7 21.5 C5.2 21.7 4.7 21.4 4.6 20.9 C4.9 19.8 5.6 18.6 6.4 17.5 C7.3 17.4 8.1 16.9 8.9 16.3 C9.9 15.5 11.0 15.0 12.2 14.8 C10.5 17.0 8.2 19.4 5.7 21.5 Z"),
            fill = SolidColor(Color(0xFFF1706A)),
        )
        addPath(
            addPathNodes("M14.9 9.1 C15.0 6.7 16.2 4.8 18.0 3.7 C18.9 5.6 18.4 7.9 16.8 9.7 Z"),
            fill = SolidColor(Color(0xFF7BCB52)),
        )
        addPath(
            addPathNodes("M11.0 10.6 C10.0 11.8 9.0 13.1 8.2 14.5"),
            fill = null,
            stroke = SolidColor(Color(0xFFFFB35C)),
            strokeLineWidth = 1.1f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        )
        addPath(
            addPathNodes("M12.4 12.0 L13.2 12.8 M10.2 13.8 L11.0 14.6 M8.0 15.8 L8.8 16.6"),
            fill = null,
            stroke = SolidColor(Color(0xFFD96A1A)),
            strokeLineWidth = 1.0f,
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
