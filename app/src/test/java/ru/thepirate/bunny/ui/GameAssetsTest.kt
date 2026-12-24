package ru.thepirate.bunny.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.abs
import kotlin.math.sqrt

/** Стражи графики мини-игры: герой с иконки, новая морковка, атлас и поле. */
class GameAssetsTest {
    private val moduleDir = listOf(File("."), File("app"))
        .firstOrNull { File(it, "src/main/res/values/strings.xml").isFile }
        ?: error("module directory not found")
    private val resDir = File(moduleDir, "src/main/res")
    private val drawableDir = File(resDir, "drawable-nodpi")
    private val assetsDir = File(moduleDir, "src/main/assets/game")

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

    /**
     * Манифест и атлас - артефакты сборки графики, рендер их не читает: геометрию поля задают константы
     * GameBoard, сетку - GameLevelGenerator, картинки берутся из drawable-nodpi. Поэтому манифест здесь
     * только описание артефактов, а не источник истины для рендера: тест сверяет его с атласом и PNG,
     * а раскладку настоящего поля с манифестом сверяет GameBoardLayoutTest.
     */
    @Test
    fun atlasManifestMatchesDrawablesAndBoard() {
        val atlas = ImageIO.read(File(assetsDir, "atlas.png")) ?: error("atlas.png missing")
        val manifest = JsonReader(File(assetsDir, "atlas-manifest.json").readText()).parse().jsonObject()
        assertEquals("atlas.png", manifest.jsonString("atlas"))
        val atlasSize = manifest.jsonObject("atlasSize")
        val cell = manifest.jsonObject("cell")
        val cols = manifest.jsonInt("cols")
        val rows = manifest.jsonInt("rows")
        val cellW = cell.jsonInt("w")
        val cellH = cell.jsonInt("h")
        val margin = manifest.jsonInt("margin")
        val extrude = manifest.jsonInt("extrude")
        assertEquals("atlas width matches atlasSize", atlasSize.jsonInt("w"), atlas.width)
        assertEquals("atlas height matches atlasSize", atlasSize.jsonInt("h"), atlas.height)
        assertEquals("atlas width matches cell grid", cols * cellW, atlas.width)
        assertEquals("atlas height matches cell grid", rows * cellH, atlas.height)
        assertTrue("margin and extrude must be positive", margin > 0 && extrude in 1..margin)
        val frames = manifest.jsonObject("frames")
        val expected = listOf("hero", "carrot", "stone", "fence", "arrow", "pit", "goal", "grass", "bed")
        assertEquals("frame names", expected.toSet(), frames.keys)
        val usedCells = mutableSetOf<Int>()
        expected.forEachIndexed { expectedCell, name ->
            val frame = frames.jsonObject(name)
            val cellIndex = frame.jsonInt("cell")
            assertEquals(name + " cell index", expectedCell, cellIndex)
            assertTrue(name + " cell must be unique", usedCells.add(cellIndex))
            val x = frame.jsonInt("x")
            val y = frame.jsonInt("y")
            val w = frame.jsonInt("w")
            val h = frame.jsonInt("h")
            assertEquals(name + " x from grid", margin + (cellIndex % cols) * cellW, x)
            assertEquals(name + " y from grid", margin + (cellIndex / cols) * cellH, y)
            assertEquals(name + " width from cell and margin", cellW - 2 * margin, w)
            assertEquals(name + " height from cell and margin", cellH - 2 * margin, h)
            assertTrue(name + " frame must be inside atlas with extrude", x >= extrude && y >= extrude && x + w + extrude <= atlas.width && y + h + extrude <= atlas.height)
            val sprite = readDrawable("game_" + name + ".png")
            assertEquals(name + " sprite width", w, sprite.width)
            assertEquals(name + " sprite height", h, sprite.height)
            for (py in 0 until h) {
                for (px in 0 until w) {
                    if (!samePixel(atlas.getRGB(x + px, y + py), sprite.getRGB(px, py))) {
                        fail("atlas frame " + name + " differs from game_" + name + ".png at " + px + "," + py)
                    }
                }
            }
            for (d in 1..extrude) {
                assertTrue(name + " extrude left " + d, samePixel(atlas.getRGB(x - d, y + h / 2), atlas.getRGB(x, y + h / 2)))
                assertTrue(name + " extrude right " + d, samePixel(atlas.getRGB(x + w - 1 + d, y + h / 2), atlas.getRGB(x + w - 1, y + h / 2)))
                assertTrue(name + " extrude top " + d, samePixel(atlas.getRGB(x + w / 2, y - d), atlas.getRGB(x + w / 2, y)))
                assertTrue(name + " extrude bottom " + d, samePixel(atlas.getRGB(x + w / 2, y + h - 1 + d), atlas.getRGB(x + w / 2, y + h - 1)))
            }
            val source = frame.jsonString("source")
            assertTrue("missing source " + source, File(assetsDir, "src-original/" + source).isFile)
        }
        val board = manifest.jsonObject("board")
        val boardDrawable = board.jsonString("drawable")
        assertEquals("game_board_bg", boardDrawable)
        val boardImage = readDrawable(boardDrawable + ".png")
        assertEquals("board drawable width", board.jsonInt("w"), boardImage.width)
        assertEquals("board drawable height", board.jsonInt("h"), boardImage.height)
        assertEquals("board w geometry", board.jsonInt("cols") * board.jsonInt("cell") + 2 * board.jsonInt("border"), board.jsonInt("w"))
        assertEquals("board h geometry", board.jsonInt("rows") * board.jsonInt("cell") + 2 * board.jsonInt("border"), board.jsonInt("h"))
        assertTrue(File(assetsDir, "src-original/icon_hero.png").isFile)
        assertTrue(!File(assetsDir, "src-original/icon_hero.jpg").exists())
        assertFalse("stale normalized folder must be gone", File(assetsDir, "normalized").exists())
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

}
