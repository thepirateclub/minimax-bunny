package ru.thepirate.bunny.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.abs
import kotlin.math.sqrt

/** Стражи графики мини-игры: герой с иконки, новая морковка, атлас, поле и подсказки. */
class GameAssetsTest {
    private val moduleDir = listOf(File("."), File("app"))
        .firstOrNull { File(it, "src/main/res/values/strings.xml").isFile }
        ?: error("module directory not found")
    private val resDir = File(moduleDir, "src/main/res")
    private val drawableDir = File(resDir, "drawable-nodpi")
    private val assetsDir = File(moduleDir, "src/main/assets/game")
    private val uiDir = File(moduleDir, "src/main/java/ru/thepirate/bunny/ui")

    private data class Box(val x: Int, val y: Int, val w: Int, val h: Int)

    private fun readDrawable(name: String): BufferedImage =
        ImageIO.read(File(drawableDir, name)) ?: error("missing drawable " + name)

    private fun alphaBox(image: BufferedImage, threshold: Int = 10): Box {
        var minX = image.width
        var minY = image.height
        var maxX = -1
        var maxY = -1
        for (y in 0 until image.height) {
            for (x in 0 until image.width) {
                val alpha = (image.getRGB(x, y) ushr 24) and 0xFF
                if (alpha > threshold) {
                    if (x < minX) minX = x
                    if (y < minY) minY = y
                    if (x > maxX) maxX = x
                    if (y > maxY) maxY = y
                }
            }
        }
        require(maxX >= minX && maxY >= minY) { "image has no visible pixels" }
        return Box(minX, minY, maxX - minX + 1, maxY - minY + 1)
    }

    private fun averageRgb(image: BufferedImage, threshold: Int = 40): DoubleArray {
        var r = 0.0
        var g = 0.0
        var b = 0.0
        var count = 0
        for (y in 0 until image.height) {
            for (x in 0 until image.width) {
                val p = image.getRGB(x, y)
                val alpha = (p ushr 24) and 0xFF
                if (alpha > threshold) {
                    r += (p shr 16) and 0xFF
                    g += (p shr 8) and 0xFF
                    b += p and 0xFF
                    count++
                }
            }
        }
        require(count > 0) { "image has no visible pixels" }
        return doubleArrayOf(r / count, g / count, b / count)
    }

    @Test
    fun heroSpriteMatchesAppIconCharacter() {
        val icon = ImageIO.read(File(resDir, "mipmap-xxxhdpi/ic_launcher_foreground.png"))
        val hero = readDrawable("game_hero.png")
        assertEquals(240, hero.width)
        assertEquals(240, hero.height)
        val iconBox = alphaBox(icon)
        val heroBox = alphaBox(hero)
        val iconAspect = iconBox.w.toDouble() / iconBox.h
        val heroAspect = heroBox.w.toDouble() / heroBox.h
        assertTrue("hero proportions must match the icon, icon=$iconAspect hero=$heroAspect", abs(iconAspect - heroAspect) < 0.03)
        assertTrue("hero must fill the tile height, got " + heroBox.h, heroBox.h >= 215)
        val iconAvg = averageRgb(icon)
        val heroAvg = averageRgb(hero)
        val distance = sqrt(
            (iconAvg[0] - heroAvg[0]) * (iconAvg[0] - heroAvg[0]) +
                (iconAvg[1] - heroAvg[1]) * (iconAvg[1] - heroAvg[1]) +
                (iconAvg[2] - heroAvg[2]) * (iconAvg[2] - heroAvg[2]),
        )
        assertTrue("hero colors must come from the icon, distance=" + distance, distance < 12.0)
        var blue = 0
        var orange = 0
        for (y in 0 until hero.height) {
            for (x in 0 until hero.width) {
                val p = hero.getRGB(x, y)
                val a = (p ushr 24) and 0xFF
                if (a <= 128) continue
                val r = (p shr 16) and 0xFF
                val g = (p shr 8) and 0xFF
                val b = p and 0xFF
                if (b > r + 40 && b > 140 && g > r + 10) blue++
                if (r > g + 30 && g > b + 20) orange++
            }
        }
        assertTrue("hero must show the blue octopus from the icon, blue=" + blue, blue > 3000)
        assertEquals("hero must not be the old orange octopus", 0, orange)
    }

    @Test
    fun allSpritesFitSquareCellsAndCarrotIsSmaller() {
        val sprites = listOf("hero", "carrot", "bed", "stone", "fence", "arrow", "pit", "goal", "grass")
        sprites.forEach { name ->
            val image = readDrawable("game_" + name + ".png")
            assertEquals(name + " width", 240, image.width)
            assertEquals(name + " height", 240, image.height)
            assertTrue(name + " must have transparent margin", alphaBox(image).w < 240 || alphaBox(image).h < 240)
        }
        val carrot = alphaBox(readDrawable("game_carrot.png"))
        val stone = alphaBox(readDrawable("game_stone.png"))
        val bed = alphaBox(readDrawable("game_bed.png"))
        assertTrue("carrot must stay small inside the cell, got " + maxOf(carrot.w, carrot.h), maxOf(carrot.w, carrot.h) in 120..160)
        assertTrue("carrot must be plump, got w=" + carrot.w + " h=" + carrot.h, carrot.w >= 110)
        assertTrue("carrot must be smaller than a stone obstacle, carrot=" + maxOf(carrot.w, carrot.h) + " stone=" + maxOf(stone.w, stone.h), maxOf(stone.w, stone.h) >= 195)
        assertTrue("garden bed must fill the cell, got " + maxOf(bed.w, bed.h), maxOf(bed.w, bed.h) >= 215)
    }

    @Test
    fun atlasManifestMatchesDrawablesAndBoard() {
        val atlas = ImageIO.read(File(assetsDir, "atlas.png")) ?: error("atlas.png missing")
        assertEquals(1024, atlas.width)
        assertEquals(768, atlas.height)
        val manifest = File(assetsDir, "atlas-manifest.json").readText()
        val frames = listOf("hero", "carrot", "stone", "fence", "arrow", "pit", "goal", "grass", "bed")
        frames.forEach { name ->
            assertTrue("manifest frame " + name, manifest.contains("\"" + name + "\": {"))
            assertEquals(240, readDrawable("game_" + name + ".png").width)
        }
        assertTrue("manifest must describe the board", manifest.contains("\"drawable\": \"game_board_bg\""))
        val board = readDrawable("game_board_bg.png")
        assertEquals(1098, board.width)
        assertEquals(948, board.height)
        assertTrue(File(assetsDir, "src-original/icon_hero.png").isFile)
        assertTrue(!File(assetsDir, "src-original/icon_hero.jpg").exists())
        assertFalse("stale normalized folder must be gone", File(assetsDir, "normalized").exists())
    }

    @Test
    fun gameUiWiresGoalRulesWinAndIconCheck() {
        val referenced = Regex("R\\.drawable\\.(game_[a-z0-9_]+)")
        val files = uiDir.listFiles().orEmpty().filter { it.isFile && it.extension == "kt" }
        val used = mutableSetOf<String>()
        files.forEach { file ->
            referenced.findAll(file.readText()).forEach { match ->
                val name = match.groupValues[1]
                used.add(name)
                assertTrue("missing drawable resource for " + name, File(drawableDir, name + ".png").isFile)
            }
        }
        assertTrue("game board background must be used", "game_board_bg" in used)
        assertTrue("garden bed must be used", "game_bed" in used)
        val mini = File(uiDir, "MiniGame.kt").readText()
        assertTrue(mini.contains("GameGoalPanel("))
        assertTrue(mini.contains("GameRulesDialog("))
        assertTrue(mini.contains("GameWonPanel("))
        assertTrue(mini.contains("GameBoard("))
        val hud = File(uiDir, "GameHud.kt").readText()
        assertTrue(hud.contains("chat_game_goal_open_hint"))
        assertTrue(hud.contains("GameGoalPanel("))
        assertTrue(hud.contains("chat_game_rules_show"))
        assertTrue(hud.contains("chat_game_rule_target"))
        assertTrue(hud.contains("chat_game_won_title"))
        assertTrue(hud.contains("ChatIcons.Lock"))
        assertTrue(hud.contains("ChatIcons.Help"))
        val check = File(uiDir, "GameAtlasCheck.kt").readText()
        assertTrue(check.contains("game_icon_ref"))
        assertTrue(check.contains("game_hero"))
        assertTrue(check.contains("GameContent("))
        assertTrue(check.contains("swipeEnabled = false"))
        assertTrue(File(uiDir, "IconCheckScreen.kt").readText().contains("GameAtlasShowcase()"))
    }

    @Test
    fun spritesHaveNoMagentaFringe() {
        val sprites = listOf("hero", "carrot", "bed", "stone", "fence", "arrow", "pit", "goal", "grass")
        sprites.forEach { name ->
            val image = readDrawable("game_" + name + ".png")
            var bad = 0
            for (y in 0 until image.height) {
                for (x in 0 until image.width) {
                    val p = image.getRGB(x, y)
                    val alpha = (p ushr 24) and 0xFF
                    if (alpha <= 20) continue
                    val r = (p shr 16) and 0xFF
                    val g = (p shr 8) and 0xFF
                    val b = p and 0xFF
                    if (r > 130 && b > 110 && g < r * 0.72 && g < b * 0.85) bad++
                }
            }
            assertEquals(name + " must have no magenta fringe pixels", 0, bad)
        }
    }

    @Test
    fun newGameStringsExistInBothLocales() {
        val enFile = File(resDir, "values/strings.xml")
        val ruFile = File(resDir, "values-ru/strings.xml")
        fun entries(file: File): Map<String, String> =
            Regex("<string name=\"([^\"]+)\">([^<]*)</string>")
                .findAll(file.readText())
                .associate { it.groupValues[1] to it.groupValues[2] }
        val en = entries(enFile)
        val ru = entries(ruFile)
        assertEquals("locale keys must match", en.keys, ru.keys)
        val keys = listOf(
            "chat_game_goal_step_carrots",
            "chat_game_goal_step_target",
            "chat_game_goal_open_hint",
            "chat_game_goal_locked",
            "chat_game_goal_open",
            "chat_game_rules_show",
            "chat_game_rules_title",
            "chat_game_rules_got_it",
            "chat_game_rule_move",
            "chat_game_rule_collect",
            "chat_game_rule_block",
            "chat_game_rule_arrow",
            "chat_game_rule_target",
            "chat_game_won_title",
            "chat_game_won_subtitle",
            "chat_game_won_carrots",
            "chat_game_won_time",
            "icon_check_section_game",
            "icon_check_game_icon_title",
            "icon_check_game_hero_title",
            "icon_check_game_hero_note",
            "icon_check_game_tiles_title",
            "icon_check_game_carrot_title",
            "icon_check_game_preview_start",
            "icon_check_game_preview_open",
            "icon_check_game_preview_won",
            "icon_name_lock",
            "icon_name_help",
        )
        keys.forEach { key ->
            assertTrue("missing English string " + key, !en[key].isNullOrBlank())
            assertTrue("missing Russian string " + key, !ru[key].isNullOrBlank())
            assertFalse("no emoji in " + key, (en[key] + ru[key]).any { it.code > 0x2600 && it.code !in listOf(0x2014, 0x2013, 0x2026, 0x00B7, 0x0451, 0x0401) })
        }
        assertTrue(en["chat_game_rules_show"] == "How to play")
        assertTrue(ru["chat_game_rules_show"] == "Как играть")
    }
}
