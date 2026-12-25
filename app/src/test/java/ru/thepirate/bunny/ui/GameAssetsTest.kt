package ru.thepirate.bunny.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.abs
import kotlin.math.sqrt

/** Стражи графики мини-игры: герой с иконки, тайлы поля, препятствия и исходники генерации. */
class GameAssetsTest {
    private val moduleDir = listOf(File("."), File("app"))
        .firstOrNull { File(it, "src/main/res/values/strings.xml").isFile }
        ?: error("module directory not found")
    private val resDir = File(moduleDir, "src/main/res")
    private val drawableDir = File(resDir, "drawable-nodpi")
    private val repoRoot = generateSequence(moduleDir.absoluteFile) { it.parentFile }
        .first { File(it, "settings.gradle.kts").isFile }

    private data class Box(val w: Int, val h: Int)

    private data class Palette(
        val box: Box,
        val opaque: Int,
        val blue: Int,
        val white: Int,
        val pink: Int,
        val orange: Int,
        val avg: DoubleArray,
    )

    private fun readDrawable(name: String): BufferedImage =
        ImageIO.read(File(drawableDir, name)) ?: error("missing drawable " + name)

    private fun alphaAt(image: BufferedImage, x: Int, y: Int): Int = (image.getRGB(x, y) ushr 24) and 0xFF

    private fun alphaBox(image: BufferedImage, threshold: Int = 10): Box {
        var minX = image.width
        var minY = image.height
        var maxX = -1
        var maxY = -1
        for (y in 0 until image.height) {
            for (x in 0 until image.width) {
                if (alphaAt(image, x, y) > threshold) {
                    if (x < minX) minX = x
                    if (y < minY) minY = y
                    if (x > maxX) maxX = x
                    if (y > maxY) maxY = y
                }
            }
        }
        require(maxX >= minX && maxY >= minY) { "image has no visible pixels" }
        return Box(maxX - minX + 1, maxY - minY + 1)
    }

    private fun palette(image: BufferedImage): Palette {
        val box = alphaBox(image, threshold = 128)
        var blue = 0
        var white = 0
        var pink = 0
        var orange = 0
        var opaque = 0
        var r = 0.0
        var g = 0.0
        var b = 0.0
        for (y in 0 until image.height) {
            for (x in 0 until image.width) {
                val p = image.getRGB(x, y)
                if (((p ushr 24) and 0xFF) <= 128) continue
                val pr = (p shr 16) and 0xFF
                val pg = (p shr 8) and 0xFF
                val pb = p and 0xFF
                opaque++
                r += pr
                g += pg
                b += pb
                if (pb > pr + 40 && pb > 140 && pg > pr + 10) blue++
                if (pr > 215 && pg > 215 && pb > 215) white++
                if (pr > 200 && pr - pg > 40 && pb > 120 && pb < 225) pink++
                if (pr > pg + 30 && pg > pb + 20) orange++
            }
        }
        require(opaque > 0) { "image has no visible pixels" }
        return Palette(box, opaque, blue, white, pink, orange, doubleArrayOf(r / opaque, g / opaque, b / opaque))
    }

    private fun averageRgb(image: BufferedImage): DoubleArray {
        var r = 0.0
        var g = 0.0
        var b = 0.0
        var count = 0
        for (y in 0 until image.height) {
            for (x in 0 until image.width) {
                val p = image.getRGB(x, y)
                if (((p ushr 24) and 0xFF) <= 128) continue
                r += (p shr 16) and 0xFF
                g += (p shr 8) and 0xFF
                b += p and 0xFF
                count++
            }
        }
        require(count > 0) { "image has no visible pixels" }
        return doubleArrayOf(r / count, g / count, b / count)
    }

    private fun patchLuminance(image: BufferedImage, x0: Int, y0: Int, size: Int = 24): Double {
        var sum = 0.0
        var count = 0
        for (y in y0 until y0 + size) {
            for (x in x0 until x0 + size) {
                val p = image.getRGB(x, y)
                sum += 0.299 * ((p shr 16) and 0xFF) + 0.587 * ((p shr 8) and 0xFF) + 0.114 * (p and 0xFF)
                count++
            }
        }
        return sum / count
    }

    @Test
    fun heroSpriteMatchesAppIconCharacter() {
        val icon = ImageIO.read(File(resDir, "mipmap-xxxhdpi/ic_launcher_foreground.png")) ?: error("missing icon")
        val hero = readDrawable("game_hero.png")
        assertEquals(320, hero.width)
        assertEquals(320, hero.height)
        assertEquals("герой вырезан: угол прозрачный", 0, alphaAt(hero, 0, 0))
        assertEquals("герой вырезан: угол прозрачный", 0, alphaAt(hero, 319, 319))

        val iconPalette = palette(icon)
        val heroPalette = palette(hero)
        val iconAspect = iconPalette.box.w.toDouble() / iconPalette.box.h
        val heroAspect = heroPalette.box.w.toDouble() / heroPalette.box.h
        assertTrue(
            "пропорции героя как на иконке: иконка=" + iconAspect + " герой=" + heroAspect,
            abs(iconAspect - heroAspect) < 0.08,
        )
        listOf(
            "синее тело" to heroPalette.blue,
            "белый скафандр" to heroPalette.white,
            "розовые ушки" to heroPalette.pink,
        ).forEach { (name, count) ->
            assertTrue("герой должен показывать " + name + ", найдено " + count, count > 500)
        }
        listOf(
            "синее тело" to iconPalette.blue,
            "белый скафандр" to iconPalette.white,
            "розовые ушки" to iconPalette.pink,
        ).forEach { (name, count) ->
            assertTrue("иконка должна показывать " + name + ", найдено " + count, count > 500)
        }
        val distance = sqrt(
            (iconPalette.avg[0] - heroPalette.avg[0]) * (iconPalette.avg[0] - heroPalette.avg[0]) +
                (iconPalette.avg[1] - heroPalette.avg[1]) * (iconPalette.avg[1] - heroPalette.avg[1]) +
                (iconPalette.avg[2] - heroPalette.avg[2]) * (iconPalette.avg[2] - heroPalette.avg[2]),
        )
        assertTrue("цвета героя из иконки, расстояние=" + distance, distance < 45.0)
        assertTrue(
            "фон снят: оранжевых пикселей быть не должно",
            heroPalette.orange * 100 < heroPalette.opaque,
        )
    }

    @Test
    fun tilesFillTheWholeCellAndSpritesAreCutOut() {
        listOf("game_grass.jpg", "game_dirt.jpg").forEach { name ->
            val image = readDrawable(name)
            assertEquals(name + " width", 320, image.width)
            assertEquals(name + " height", 320, image.height)
            assertEquals(name + " без прозрачности", 255, alphaAt(image, 0, 0))
            val center = patchLuminance(image, 148, 148)
            listOf(0 to 0, 296 to 0, 0 to 296, 296 to 296, 148 to 0, 0 to 148, 296 to 148, 148 to 296)
                .forEach { (x, y) ->
                    val edge = patchLuminance(image, x, y)
                    assertTrue(
                        name + ": клетка без рамки и виньетки, край=" + edge + " центр=" + center,
                        abs(edge - center) < 40.0,
                    )
                }
        }
        listOf("game_hero.png", "game_stone.png", "game_fence.png").forEach { name ->
            val image = readDrawable(name)
            assertEquals(name + " width", 320, image.width)
            assertEquals(name + " height", 320, image.height)
            assertEquals(name + " угол прозрачный", 0, alphaAt(image, 0, 0))
            val box = alphaBox(image)
            assertTrue(name + " должен помещаться в клетку с полями", box.w < 320 && box.h < 320)
            assertTrue(name + " должен занимать большую часть клетки", box.w > 180 && box.h > 180)
        }
        val carrot = readDrawable("game_carrot.png")
        assertEquals("морковка остаётся прежней картинкой 240x240", 240, carrot.width)
        assertEquals("морковка остаётся прежней картинкой 240x240", 240, carrot.height)
        assertEquals("морковка вырезана", 0, alphaAt(carrot, 0, 0))
    }

    @Test
    fun tileAndSpriteColorsMatchTheirRoles() {
        val grass = averageRgb(readDrawable("game_grass.jpg"))
        assertTrue("изгородь зелёная: " + grass.toList(), grass[1] > grass[0] + 15 && grass[1] > grass[2] + 40)
        val dirt = averageRgb(readDrawable("game_dirt.jpg"))
        assertTrue("тропинка светло-песочная: " + dirt.toList(), dirt[0] > dirt[1] + 15 && dirt[1] > dirt[2] + 25)
        val stone = averageRgb(readDrawable("game_stone.png"))
        assertTrue(
            "камень серый: " + stone.toList(),
            abs(stone[0] - stone[1]) < 14 && abs(stone[1] - stone[2]) < 18 && stone[0] in 80.0..200.0,
        )
        val fence = averageRgb(readDrawable("game_fence.png"))
        assertTrue("забор коричневый: " + fence.toList(), fence[0] > fence[1] + 20 && fence[1] > fence[2] + 20)
        val carrot = averageRgb(readDrawable("game_carrot.png"))
        assertTrue("морковка оранжевая: " + carrot.toList(), carrot[0] > carrot[1] + 40 && carrot[1] > carrot[2] + 40)
    }

    /**
     * Пурпурная кайма от снятия фона: красный и синий близки и оба яркие, а зелёного мало.
     * Тёмно-розовая внутренняя часть ушек героя (красный заметно ярче синего) каймой не считается.
     */
    private fun countMagentaFringe(image: BufferedImage): Int {
        var bad = 0
        for (y in 0 until image.height) {
            for (x in 0 until image.width) {
                val p = image.getRGB(x, y)
                if (((p ushr 24) and 0xFF) <= 20) continue
                val r = (p shr 16) and 0xFF
                val g = (p shr 8) and 0xFF
                val b = p and 0xFF
                if (r > 120 && b > 120 && g < minOf(r, b) * 0.7 && b > r * 0.8 && r > b * 0.8) bad++
            }
        }
        return bad
    }

    @Test
    fun spritesHaveNoMagentaFringe() {
        listOf("game_hero.png", "game_carrot.png", "game_stone.png", "game_fence.png").forEach { name ->
            assertEquals(name + ": пурпурной каймы быть не должно", 0, countMagentaFringe(readDrawable(name)))
        }
    }

    @Test
    fun magentaFringeDetectorSeesFringeAndIgnoresPinkEars() {
        val fringe = BufferedImage(8, 8, BufferedImage.TYPE_INT_ARGB)
        val ear = BufferedImage(8, 8, BufferedImage.TYPE_INT_ARGB)
        for (y in 0 until 8) {
            for (x in 0 until 8) {
                val edge = x == 0 || y == 0
                fringe.setRGB(x, y, if (edge) 0x80FF00FF.toInt() else 0xFFFFFFFF.toInt())
                ear.setRGB(x, y, if (edge) 0xFFCE6A7D.toInt() else 0xFFFFFFFF.toInt())
            }
        }
        assertTrue("детектор должен видеть пурпурную кайму", countMagentaFringe(fringe) > 0)
        assertEquals("тёмно-розовые ушки каймой не считаются", 0, countMagentaFringe(ear))
    }

    @Test
    fun generatedSourcesAreKeptOutsideTheApk() {
        listOf("hero_src.jpg", "stone_src.jpg", "fence_src.jpg", "grass.jpg", "dirt.jpg").forEach { name ->
            assertTrue("исходник генерации не найден: " + name, File(repoRoot, "artwork/game/" + name).isFile)
        }
    }
}
