package ru.thepirate.bunny.ui

import androidx.compose.ui.graphics.vector.ImageVector
import ru.thepirate.bunny.ui.icons.CarrotGlyph
import ru.thepirate.bunny.ui.icons.CarrotGlyphs

/**
 * Единый набор иконок приложения в стиле морковки.
 * Геометрия и палитра лежат в пакете icons: цветной вид и одноцветный вид строятся из одних слоёв.
 * Одноцветные варианты (суффикс Mono) тонируются цветом темы: их берут там, где цвет задаёт
 * состояние или иконка стоит в плотном тексте. Морковка интерфейса - готовая картинка
 * R.drawable.game_carrot, она рисуется через UiIcon.Picture и в набор не входит.
 */
object ChatIcons {
    private val registry: Map<String, CarrotGlyph> = CarrotGlyphs.all.associateBy { it.id }

    private fun color(id: String): ImageVector = registry.getValue(id).color

    private fun mono(id: String): ImageVector = registry.getValue(id).mono

    /** Весь набор: id, подпись, цветной и одноцветный вид. Экран проверки иконок рисует его целиком. */
    internal val all: List<CarrotGlyph> get() = CarrotGlyphs.all

    private val monoByColor: Map<ImageVector, ImageVector> = CarrotGlyphs.all.associate { it.color to it.mono }

    /** Одноцветный вид иконки набора: для кнопок, цветных плашек и плотного текста. */
    fun monoOf(icon: ImageVector): ImageVector = monoByColor[icon] ?: icon

    val Menu: ImageVector = color("Menu")
    val MenuMono: ImageVector = mono("Menu")
    val Back: ImageVector = color("Back")
    val BackMono: ImageVector = mono("Back")
    val ChevronRight: ImageVector = color("ChevronRight")
    val ChevronRightMono: ImageVector = mono("ChevronRight")
    val ChevronDown: ImageVector = color("ChevronDown")
    val ChevronDownMono: ImageVector = mono("ChevronDown")
    val Add: ImageVector = color("Add")
    val AddMono: ImageVector = mono("Add")
    val Close: ImageVector = color("Close")
    val CloseMono: ImageVector = mono("Close")
    val Search: ImageVector = color("Search")
    val SearchMono: ImageVector = mono("Search")
    val ArrowUp: ImageVector = color("ArrowUp")
    val ArrowUpMono: ImageVector = mono("ArrowUp")
    val Stop: ImageVector = color("Stop")
    val StopMono: ImageVector = mono("Stop")
    val Copy: ImageVector = color("Copy")
    val CopyMono: ImageVector = mono("Copy")
    val Refresh: ImageVector = color("Refresh")
    val RefreshMono: ImageVector = mono("Refresh")
    val Chats: ImageVector = color("Chats")
    val ChatsMono: ImageVector = mono("Chats")
    val Projects: ImageVector = color("Projects")
    val ProjectsMono: ImageVector = mono("Projects")
    val History: ImageVector = color("History")
    val HistoryMono: ImageVector = mono("History")
    val Tasks: ImageVector = color("Tasks")
    val TasksMono: ImageVector = mono("Tasks")
    val Settings: ImageVector = color("Settings")
    val SettingsMono: ImageVector = mono("Settings")
    val Grid: ImageVector = color("Grid")
    val GridMono: ImageVector = mono("Grid")
    val Sparkle: ImageVector = color("Sparkle")
    val SparkleMono: ImageVector = mono("Sparkle")
    val Edit: ImageVector = color("Edit")
    val EditMono: ImageVector = mono("Edit")
    val View: ImageVector = color("View")
    val ViewMono: ImageVector = mono("View")
    val Globe: ImageVector = color("Globe")
    val GlobeMono: ImageVector = mono("Globe")
    val Terminal: ImageVector = color("Terminal")
    val TerminalMono: ImageVector = mono("Terminal")
    val Tool: ImageVector = color("Tool")
    val ToolMono: ImageVector = mono("Tool")
    val Agent: ImageVector = color("Agent")
    val AgentMono: ImageVector = mono("Agent")
    val Skill: ImageVector = color("Skill")
    val SkillMono: ImageVector = mono("Skill")
    val Check: ImageVector = color("Check")
    val CheckMono: ImageVector = mono("Check")
    val Alert: ImageVector = color("Alert")
    val AlertMono: ImageVector = mono("Alert")
    val Inbox: ImageVector = color("Inbox")
    val InboxMono: ImageVector = mono("Inbox")
    val Monitor: ImageVector = color("Monitor")
    val MonitorMono: ImageVector = mono("Monitor")
    val File: ImageVector = color("File")
    val FileMono: ImageVector = mono("File")
    val Image: ImageVector = color("Image")
    val ImageMono: ImageVector = mono("Image")
    val Link: ImageVector = color("Link")
    val LinkMono: ImageVector = mono("Link")
    val Paperclip: ImageVector = color("Paperclip")
    val PaperclipMono: ImageVector = mono("Paperclip")
    val OpenLink: ImageVector = color("OpenLink")
    val OpenLinkMono: ImageVector = mono("OpenLink")
    val Calendar: ImageVector = color("Calendar")
    val CalendarMono: ImageVector = mono("Calendar")
    val Lock: ImageVector = color("Lock")
    val LockMono: ImageVector = mono("Lock")
    val Help: ImageVector = color("Help")
    val HelpMono: ImageVector = mono("Help")
    val Tune: ImageVector = color("Tune")
    val TuneMono: ImageVector = mono("Tune")
    val Play: ImageVector = color("Play")
    val PlayMono: ImageVector = mono("Play")
}
