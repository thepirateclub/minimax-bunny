package ru.thepirate.bunny.ui.icons

import ru.thepirate.bunny.R

/**
 * Геометрия всех иконок приложения в едином стиле морковки.
 * Правила набора: сетка 24x24, контур 1.5, штрих 2.8, тело морковки с бликом,
 * бумажные вставки для экранов и листов, зелёный лист только как акцент.
 * Детали на теле делаются вырезами, поэтому иконка читается и в цвете, и в одноцветном виде.
 */
internal object CarrotGlyphs {

    val all: List<CarrotGlyph> = listOf(
        glyph(
            "Menu", R.string.icon_name_menu,
            bar("M4.6 6.4h14.8M4.6 12h14.8M4.6 17.6h14.8"),
        ),
        glyph(
            "Back", R.string.icon_name_back,
            bar("M19.6 12H5.6M12 5.6L5.6 12L12 18.4"),
        ),
        glyph(
            "ChevronRight", R.string.icon_name_chevron,
            bar("M9.4 5.6L16 12L9.4 18.4"),
        ),
        glyph(
            "ChevronDown", R.string.icon_name_chevron_down,
            bar("M5.6 9.4L12 16L18.4 9.4"),
        ),
        glyph(
            "Add", R.string.icon_name_add,
            bar("M12 4.6v14.8M4.6 12h14.8"),
        ),
        glyph(
            "Close", R.string.icon_name_close,
            bar("M6.4 6.4L17.6 17.6M17.6 6.4L6.4 17.6"),
        ),
        glyph(
            "Search", R.string.icon_name_search,
            bar("M15.2 15.2L19.2 19.2"),
            fill(circlePath(10.4f, 10.4f, 6.6f), Tone.PAPER),
        ),
        glyph(
            "ArrowUp", R.string.icon_name_send,
            bar("M12 19.4V5M5.6 11.4L12 5L18.4 11.4"),
        ),
        glyph(
            "Stop", R.string.icon_name_stop,
            fill(roundRectPath(5.6f, 5.6f, 12.8f, 12.8f, 3.6f)),
            shine("M8.8 11.2V9.6a1.2 1.2 0 0 1 1.2-1.2h1.6"),
        ),
        glyph(
            "Copy", R.string.icon_name_copy,
            fill(roundRectPath(4f, 4f, 11f, 13.6f, 2.6f)),
            fill(roundRectPath(8.6f, 7.6f, 11.4f, 13f, 2.6f), Tone.PAPER),
            line("M11.6 11.6h5.4M11.6 15h3.6"),
        ),
        glyph(
            "Refresh", R.string.icon_name_refresh,
            bar("M19.4 12a7.4 7.4 0 1 1-2.2-5.2M19.6 3.9v4.9h-4.9", 2.4f),
        ),
        glyph(
            "Chats", R.string.icon_name_chats,
            fill(
                "M6.5 4.2h11a3 3 0 0 1 3 3v6.3a3 3 0 0 1-3 3H12l-4.6 4v-4H6.5a3 3 0 0 1-3-3V7.2a3 3 0 0 1 3-3z",
                holes = listOf(
                    roundRectPath(8f, 8.4f, 8f, 1.7f, 0.85f),
                    roundRectPath(8f, 11.9f, 5f, 1.7f, 0.85f),
                ),
            ),
        ),
        glyph(
            "Projects", R.string.icon_name_projects,
            fill(
                "M3.6 8.6V6.4a2 2 0 0 1 2-2h3.6a2 2 0 0 1 1.6.8l1 1.4h6.6a2 2 0 0 1 2 2v9.6a2 2 0 0 1-2 2H5.6a2 2 0 0 1-2-2z",
            ),
            fill("M5.6 4.4h3.6a2 2 0 0 1 1.6.8l1.1 1.6H3.6V6.4a2 2 0 0 1 2-2z", Tone.LEAF),
        ),
        glyph(
            "History", R.string.icon_name_history,
            bar("M4.6 12.4a7.4 7.4 0 1 0 2.2-5.3M9.9 6.3L6.8 7.1l.8 3.1", 2.2f),
            fill(circlePath(12f, 12.4f, 4f), Tone.PAPER),
            line("M12 9.9v2.5l1.8 1.1"),
        ),
        glyph(
            "Tasks", R.string.icon_name_tasks,
            dot(5.8f, 7f, 1.9f, Tone.LEAF),
            bar("M10.2 7h9.4", 2.2f),
            dot(5.8f, 12f, 1.9f, Tone.LEAF),
            bar("M10.2 12h9.4", 2.2f),
            dot(5.8f, 17f, 1.9f, Tone.LEAF),
            bar("M10.2 17h9.4", 2.2f),
        ),
        glyph(
            "Settings", R.string.icon_name_settings,
            *gearTeeth(),
            fill(circlePath(12f, 12f, 6.6f)),
            fill(circlePath(12f, 12f, 2.5f), Tone.PAPER),
        ),
        glyph(
            "Grid", R.string.icon_name_grid,
            fill(roundRectPath(3.8f, 3.8f, 7f, 7f, 2.2f)),
            fill(roundRectPath(13.2f, 3.8f, 7f, 7f, 2.2f)),
            fill(roundRectPath(3.8f, 13.2f, 7f, 7f, 2.2f)),
            fill(roundRectPath(13.2f, 13.2f, 7f, 7f, 2.2f)),
        ),
        glyph(
            "Sparkle", R.string.icon_name_sparkle,
            fill("M12 3.4l2.3 6.3 6.3 2.3-6.3 2.3L12 20.6l-2.3-6.3L3.4 12l6.3-2.3z"),
        ),
        glyph(
            "Edit", R.string.icon_name_edit,
            fill("M4 20h4l10.5-10.5a2.12 2.12 0 0 0-3-3L5 17v3z"),
            shine("M8.8 15.2L14.4 9.6"),
        ),
        glyph(
            "View", R.string.icon_name_view,
            fill("M2.8 12s3.4-6.2 9.2-6.2S21.2 12 21.2 12s-3.4 6.2-9.2 6.2S2.8 12 2.8 12z", Tone.PAPER),
            fill(circlePath(12f, 12f, 3.3f), holes = listOf(circlePath(12f, 12f, 1.3f))),
        ),
        glyph(
            "Globe", R.string.icon_name_globe,
            fill(circlePath(12f, 12f, 8.3f), Tone.PAPER),
            line("M3.7 12h16.6"),
            line("M12 3.7c2.7 2.7 2.7 13.9 0 16.6"),
            line("M12 3.7c-2.7 2.7-2.7 13.9 0 16.6"),
        ),
        glyph(
            "Terminal", R.string.icon_name_terminal,
            fill(
                roundRectPath(3.4f, 4.6f, 17.2f, 14.8f, 3f),
                holes = listOf(roundRectPath(5.6f, 6.8f, 12.8f, 10.4f, 1.6f)),
            ),
            bar("M8.4 10.2l2.2 1.9-2.2 1.9M12.8 14.2h3.2", 1.9f),
        ),
        glyph(
            "Tool", R.string.icon_name_tool,
            fill("M14.7 6.3a4 4 0 0 0-5.4 5.4L3 18l3 3 6.3-6.3a4 4 0 0 0 5.4-5.4l-2.6 2.6-2.4-.6-.6-2.4 2.6-2.6z"),
        ),
        glyph(
            "Agent", R.string.icon_name_agent,
            fill("M4.6 20.2c0-3.7 3.3-6.2 7.4-6.2s7.4 2.5 7.4 6.2z"),
            fill(circlePath(12f, 8f, 3.8f)),
            shine("M9.8 7.6a2.4 2.4 0 0 1 1.8-1.4"),
        ),
        glyph(
            "Skill", R.string.icon_name_skill,
            fill(roundRectPath(4.4f, 3.4f, 15.2f, 17.2f, 2.6f)),
            fill(roundRectPath(6.8f, 5.8f, 10.4f, 12.2f, 1.2f), Tone.PAPER),
            line("M9.2 9h5.6M9.2 12h5.6M9.2 15h3.4"),
            fill("M14.2 3.4h3.2v6.2l-1.6-1.3-1.6 1.3z", Tone.LEAF),
        ),
        glyph(
            "Check", R.string.icon_name_check,
            bar("M5.2 12.8L9.8 17.4L19 6.8", tone = Tone.LEAF),
        ),
        glyph(
            "Alert", R.string.icon_name_alert,
            fill(
                circlePath(12f, 12f, 8.4f),
                holes = listOf(roundRectPath(10.9f, 6.6f, 2.2f, 6.6f, 1.1f), circlePath(12f, 16.3f, 1.3f)),
            ),
        ),
        glyph(
            "Inbox", R.string.icon_name_inbox,
            fill(
                "M4 13l2.5-7.5A2 2 0 0 1 8.4 4h7.2a2 2 0 0 1 1.9 1.5L20 13v5a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2v-5z",
                holes = listOf("M4.6 12.3h3.7l1.5 2h4.4l1.5-2h3.7v1.5h-3l-1.5 2H9.1l-1.5-2h-3z"),
            ),
        ),
        glyph(
            "Monitor", R.string.icon_name_monitor,
            bar("M12 16.4v2.2M8.2 20h7.6", 2.2f),
            fill(
                roundRectPath(3.4f, 4.4f, 17.2f, 11.6f, 2.6f),
                holes = listOf(roundRectPath(5.6f, 6.6f, 12.8f, 7.2f, 1.4f)),
            ),
        ),
        glyph(
            "File", R.string.icon_name_file,
            fill("M7.5 3.6h5.4l5.6 5.6v9.8a2 2 0 0 1-2 2H7.5a2 2 0 0 1-2-2V5.6a2 2 0 0 1 2-2z", Tone.PAPER),
            line("M12.9 3.6v5.6h5.6"),
            line("M8.8 13.6h6.4M8.8 16.8h4.2"),
        ),
        glyph(
            "Image", R.string.icon_name_image,
            fill(roundRectPath(3.4f, 4.6f, 17.2f, 14.8f, 2.8f), Tone.PAPER),
            flat("M4.8 18.6l4.2-4.8 3.4 3.4 2.8-3 4 4.4z", Tone.LEAF),
            dot(8.4f, 9.2f, 1.8f, Tone.BODY),
        ),
        glyph(
            "Link", R.string.icon_name_link,
            bar(
                "M10 13.2a5 5 0 0 0 7.3.5l2-2a5 5 0 0 0-6.8-6.8l-1.1 1.1" +
                    "M14 10.8a5 5 0 0 0-7.3-.5l-2 2a5 5 0 0 0 6.8 6.8l1.1-1.1",
                2.4f,
            ),
        ),
        glyph(
            "Paperclip", R.string.icon_name_paperclip,
            bar(
                "M20.5 11.15l-8.27 8.27a5.4 5.4 0 0 1-7.64-7.64l8.27-8.27a3.6 3.6 0 0 1 5.09 5.09" +
                    "l-8.28 8.27a1.8 1.8 0 0 1-2.55-2.55l7.64-7.63",
                2.4f,
                monoWidth = 1.9f,
            ),
        ),
        glyph(
            "OpenLink", R.string.icon_name_open_link,
            bar(
                "M13.4 4.6h6v6M19.4 4.6l-8.2 8.2" +
                    "M17.6 12.6v5.2a2 2 0 0 1-2 2H6.6a2 2 0 0 1-2-2V8.8a2 2 0 0 1 2-2h5.2",
                2.4f,
            ),
        ),
        glyph(
            "Calendar", R.string.icon_name_calendar,
            fill(roundRectPath(4f, 5f, 16f, 15.4f, 3f)),
            fill(roundRectPath(6.2f, 9.8f, 11.6f, 8.4f, 1.6f), Tone.PAPER),
            bar("M8.4 3.2v3.4M15.6 3.2v3.4", 2.2f),
        ),
        glyph(
            "Lock", R.string.icon_name_lock,
            bar("M8.4 11V8.2a3.6 3.6 0 0 1 7.2 0V11", 2.4f),
            fill(roundRectPath(5.4f, 10.6f, 13.2f, 9.8f, 2.8f), holes = listOf(circlePath(12f, 15.2f, 1.7f))),
        ),
        glyph(
            "Help", R.string.icon_name_help,
            fill(circlePath(12f, 12f, 8.4f), Tone.PAPER),
            line("M9.5 9.4a2.5 2.5 0 1 1 3.7 2.2c-.7.4-1.2 1-1.2 1.7", 1.7f),
            dot(12f, 16.6f, 1.2f),
        ),
        glyph(
            "Tune", R.string.icon_name_tune,
            bar("M4 7.6h9.2M19 7.6h1M4 16.4h3.2M12.8 16.4H20", 2.2f),
            fill(circlePath(15.9f, 7.6f, 2.3f), Tone.LEAF),
            fill(circlePath(10f, 16.4f, 2.3f), Tone.LEAF),
        ),
        glyph(
            "Play", R.string.icon_name_play,
            fill("M8.6 5.6v12.8L19.6 12z"),
            shine("M10.8 9.6v3.4"),
        ),
    )
}

private fun glyph(id: String, nameRes: Int, vararg layers: Layer): CarrotGlyph =
    CarrotGlyph(id, nameRes, layers.toList())

private fun fill(path: String, tone: Tone = Tone.BODY, holes: List<String> = emptyList()): Layer =
    Fill(path, tone, outline = true, holes = holes)

private fun flat(path: String, tone: Tone): Layer = Fill(path, tone, outline = false)

private fun bar(
    path: String,
    width: Float = 2.8f,
    tone: Tone = Tone.BODY,
    monoWidth: Float? = null,
): Layer = Bar(path, width, tone, monoWidth)

private fun line(path: String, width: Float = 1.5f): Layer = Line(path, width)

private fun dot(cx: Float, cy: Float, r: Float, tone: Tone = Tone.INK): Layer = Dot(cx, cy, r, tone)

private fun shine(path: String, width: Float = 1.1f): Layer = Shine(path, width)

/** Восемь зубцов шестерни: каждый повёрнут на 45 градусов вокруг центра сетки. */
private fun gearTeeth(): Array<Layer> {
    val tooth = fill(roundRectPath(10.2f, 2.9f, 3.6f, 4.6f, 1.2f))
    return Array(8) { index -> Rotated(index * 45f, listOf(tooth)) }
}
