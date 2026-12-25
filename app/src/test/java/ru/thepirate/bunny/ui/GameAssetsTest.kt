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

/** Стражи графики мини-игры: герой с иконки, тайлы, атлас и поле. */
class GameAssetsTest {
    private val moduleDir = listOf(File("."), File("app"))
        .firstOrNull { File(it, "src/main/res/values/strings.xml").isFile }
        ?: error("module directory not found")
    private val resDir = File(moduleDir, "src/main/res")
    private val drawableDir = File(resDir, "drawable-nodpi")
    private val assetsDir = File(moduleDir, "src/main/assets/game")
    private val repoRoot = generateSequence(moduleDir.absoluteFile) { it.parentFile }
        .first { File(it, "settings.gradle.kts").isFile }

    private companion object {
        /** Размер уменьшенных копий для сравнения фигур. */
        const val COMPARE_SIZE = 64
        /**
         * Предел расхождения с эталоном. Замеры на уменьшенных копиях 64x64: наш герой 5,9,
         * передний план принятой иконки 8,7, сгенерированный персонаж с белым пластиковым шлемом 23,6,
         * осьминог без наушников и шлема 74. Порог 14 отделяет нашего маскота от любого другого персонажа.
         */
        const val HERO_MAX_DIFFERENCE = 14.0
        /** Минимальное совпадение силуэтов: у чужого персонажа оно около 0,70. */
        const val HERO_MIN_SILHOUETTE = 0.97
        /** Клетка героя в игре: герой заменён в 43ae335, остальные тайлы атласа остались 240x240. */
        const val HERO_SIZE = 320
        const val TILE_SIZE = 240
    }

    private data class Box(val x: Int, val y: Int, val w: Int, val h: Int)

    private data class Palette(
        val box: Box,
        val opaque: Int,
        val blue: Int,
        val white: Int,
        val pink: Int,
        val orange: Int,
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
        return Box(minX, minY, maxX - minX + 1, maxY - minY + 1)
    }

    /** Пиксель на границе с прозрачным фоном: именно там после снятия фона остаётся кайма. */
    private fun touchesTransparency(image: BufferedImage, x: Int, y: Int): Boolean =
        listOf(x - 1 to y, x + 1 to y, x to y - 1, x to y + 1).any { (nx, ny) ->
            nx !in 0 until image.width || ny !in 0 until image.height || alphaAt(image, nx, ny) <= 20
        }

    private fun palette(image: BufferedImage): Palette {
        val box = alphaBox(image, threshold = 128)
        var blue = 0
        var white = 0
        var pink = 0
        var orange = 0
        var opaque = 0
        for (y in 0 until image.height) {
            for (x in 0 until image.width) {
                val p = image.getRGB(x, y)
                if (((p ushr 24) and 0xFF) <= 128) continue
                val pr = (p shr 16) and 0xFF
                val pg = (p shr 8) and 0xFF
                val pb = p and 0xFF
                opaque++
                if (pb > pr + 40 && pb > 140 && pg > pr + 10) blue++
                if (pr > 215 && pg > 215 && pb > 215) white++
                if (pr > 200 && pr - pg > 40 && pb > 120 && pb < 225) pink++
                if (pr > pg + 30 && pg > pb + 20) orange++
            }
        }
        require(opaque > 0) { "image has no visible pixels" }
        return Palette(box, opaque, blue, white, pink, orange)
    }

    /**
     * Уменьшенная копия видимой части картинки размером size x size.
     * Цвет усредняется с весом альфы: у прозрачных пикселей маскота цвет зелёный,
     * и без веса он дал бы кайму по краям.
     */
    private fun normalized(image: BufferedImage, size: Int = COMPARE_SIZE): BufferedImage {
        val box = alphaBox(image, threshold = 0)
        val result = BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB)
        val cellWidth = box.w.toDouble() / size
        val cellHeight = box.h.toDouble() / size
        val sums = DoubleArray(size * size * 4)
        val counts = DoubleArray(size * size)
        for (y in box.y until box.y + box.h) {
            val cellY = minOf(size - 1, ((y - box.y) / cellHeight).toInt())
            for (x in box.x until box.x + box.w) {
                val cellX = minOf(size - 1, ((x - box.x) / cellWidth).toInt())
                val pixel = image.getRGB(x, y)
                val alpha = ((pixel ushr 24) and 0xFF) / 255.0
                val index = cellY * size + cellX
                sums[index * 4] += ((pixel shr 16) and 0xFF) * alpha
                sums[index * 4 + 1] += ((pixel shr 8) and 0xFF) * alpha
                sums[index * 4 + 2] += (pixel and 0xFF) * alpha
                sums[index * 4 + 3] += alpha
                counts[index] += 1.0
            }
        }
        for (index in 0 until size * size) {
            if (counts[index] == 0.0) continue
            val weight = sums[index * 4 + 3]
            val alpha = (weight / counts[index] * 255.0).toInt()
            val color = if (weight > 0.0) {
                val red = (sums[index * 4] / weight).toInt()
                val green = (sums[index * 4 + 1] / weight).toInt()
                val blue = (sums[index * 4 + 2] / weight).toInt()
                (red shl 16) or (green shl 8) or blue
            } else {
                0
            }
            result.setRGB(index % size, index / size, (alpha shl 24) or color)
        }
        return result
    }

    /** Среднее расхождение цветов двух картинок одного размера: 0 - полное совпадение. */
    private fun meanColorDifference(first: BufferedImage, second: BufferedImage): Double {
        var total = 0.0
        var count = 0
        for (y in 0 until first.height) {
            for (x in 0 until first.width) {
                val a = first.getRGB(x, y)
                val b = second.getRGB(x, y)
                total += abs(((a shr 16) and 0xFF) - ((b shr 16) and 0xFF)) +
                    abs(((a shr 8) and 0xFF) - ((b shr 8) and 0xFF)) +
                    abs((a and 0xFF) - (b and 0xFF))
                count += 3
            }
        }
        return total / count
    }

    /** Совпадение силуэтов: пересечение видимых клеток к их объединению. */
    private fun silhouetteOverlap(first: BufferedImage, second: BufferedImage): Double {
        var both = 0
        var either = 0
        for (y in 0 until first.height) {
            for (x in 0 until first.width) {
                val inFirst = alphaAt(first, x, y) > 128
                val inSecond = alphaAt(second, x, y) > 128
                if (inFirst && inSecond) both++
                if (inFirst || inSecond) either++
            }
        }
        return both.toDouble() / maxOf(either, 1)
    }

    /**
     * Герой мини-игры - тот же персонаж, что на иконке приложения.
     * Эталон - исходник artwork/game/hero_src.png: оригинальный маскот из ассетов ПК-версии,
     * из которого собран передний план иконки. Сравнение идёт по всей фигуре, а не по палитре:
     * сгенерированный персонаж с белым пластиковым шлемом даёт расхождение больше 23,
     * осьминог без наушников и шлема - больше 70, наш маскот - около 6.
     */
    @Test
    fun heroSpriteMatchesAppIconCharacter() {
        val reference = ImageIO.read(File(repoRoot, "artwork/game/hero_src.png")) ?: error("missing hero source")
        assertEquals("эталон - маскот 498x498", 498, reference.width)
        assertEquals("эталон - маскот 498x498", 498, reference.height)
        val hero = readDrawable("game_hero.png")
        assertEquals(HERO_SIZE, hero.width)
        assertEquals(HERO_SIZE, hero.height)
        assertEquals("герой вырезан: угол прозрачный", 0, alphaAt(hero, 0, 0))
        assertEquals("герой вырезан: угол прозрачный", 0, alphaAt(hero, HERO_SIZE - 1, HERO_SIZE - 1))

        val referenceBox = alphaBox(reference, threshold = 0)
        val heroBox = alphaBox(hero, threshold = 0)
        val referenceAspect = referenceBox.w.toDouble() / referenceBox.h
        val heroAspect = heroBox.w.toDouble() / heroBox.h
        assertTrue(
            "пропорции героя как у персонажа иконки: эталон=" + referenceAspect + " герой=" + heroAspect,
            abs(referenceAspect - heroAspect) < 0.03,
        )
        assertTrue("герой занимает клетку по высоте, получено " + heroBox.h, heroBox.h >= 280)

        val referenceSmall = normalized(reference)
        val heroSmall = normalized(hero)
        val difference = meanColorDifference(referenceSmall, heroSmall)
        assertTrue(
            "герой должен быть тем же персонажем, что на иконке приложения: расхождение с эталоном " + difference,
            difference < HERO_MAX_DIFFERENCE,
        )
        val overlap = silhouetteOverlap(referenceSmall, heroSmall)
        assertTrue(
            "силуэт героя должен совпадать с персонажем иконки: совпадение " + overlap,
            overlap > HERO_MIN_SILHOUETTE,
        )

        val heroPalette = palette(hero)
        listOf(
            "синее тело" to heroPalette.blue,
            "белый скафандр" to heroPalette.white,
            "розовые ушки" to heroPalette.pink,
        ).forEach { (name, count) ->
            assertTrue("герой должен показывать " + name + ", найдено " + count, count > 500)
        }
        assertEquals("фон снят: оранжевых пикселей быть не должно", 0, heroPalette.orange)
    }

    @Test
    fun allSpritesFitSquareCellsAndCarrotIsSmaller() {
        val sprites = listOf(
            "hero", "carrot", "bed", "stone", "fence", "arrow", "pit", "goal", "grass",
            "key", "gate", "gate_open", "barrier", "lever", "lever_on", "bridge", "hole",
        )
        sprites.forEach { name ->
            val image = readDrawable("game_" + name + ".png")
            val size = if (name == "hero") HERO_SIZE else TILE_SIZE
            assertEquals(name + " width", size, image.width)
            assertEquals(name + " height", size, image.height)
            assertTrue(name + " must have transparent margin", alphaBox(image).w < size || alphaBox(image).h < size)
        }
        val carrot = alphaBox(readDrawable("game_carrot.png"))
        val stone = alphaBox(readDrawable("game_stone.png"))
        val bed = alphaBox(readDrawable("game_bed.png"))
        assertTrue("carrot must stay small inside the cell, got " + maxOf(carrot.w, carrot.h), maxOf(carrot.w, carrot.h) in 120..160)
        assertTrue("carrot must be plump, got w=" + carrot.w + " h=" + carrot.h, carrot.w >= 110)
        assertTrue("carrot must be smaller than a stone obstacle, carrot=" + maxOf(carrot.w, carrot.h) + " stone=" + maxOf(stone.w, stone.h), maxOf(stone.w, stone.h) >= 195)
        assertTrue("garden bed must fill the cell, got " + maxOf(bed.w, bed.h), maxOf(bed.w, bed.h) >= 215)
        val key = alphaBox(readDrawable("game_key.png"))
        assertTrue("key must stay small inside the cell, got " + maxOf(key.w, key.h), maxOf(key.w, key.h) in 120..160)
        assertTrue("key must be smaller than a stone obstacle", maxOf(key.w, key.h) < maxOf(stone.w, stone.h))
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
            if (name == "hero") {
                // Кадр героя в атласе остался от набора V2 (240x240): герой игры заменён в 43ae335 на 320x320,
                // поэтому кадр сверяется не с drawable, а с палитрой нашего осьминога.
                val framePalette = palette(atlas.getSubimage(x, y, w, h))
                assertTrue("hero frame must show the blue octopus, blue=" + framePalette.blue, framePalette.blue > 500)
                assertTrue("hero frame must show the suit, white=" + framePalette.white, framePalette.white > 500)
                assertEquals("hero frame must not be the old orange octopus", 0, framePalette.orange)
            } else {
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
        val sprites = listOf(
            "hero", "carrot", "bed", "stone", "fence", "arrow", "pit", "goal", "grass",
            "key", "gate", "gate_open", "barrier", "lever", "lever_on", "bridge", "hole",
        )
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
                    if (r > 130 && b > 110 && g < r * 0.72 && g < b * 0.85 && touchesTransparency(image, x, y)) bad++
                }
            }
            assertEquals(name + " must have no magenta fringe pixels", 0, bad)
        }
    }

    /**
     * У каждого нового элемента есть исходник сгенерированной картинки рядом с остальными исходниками
     * графики: без него перерисовать элемент в том же стиле нечем.
     */
    @Test
    fun newElementSourcesAreStoredNextToOtherArtwork() {
        val names = listOf("key", "gate", "gate_open", "barrier", "lever", "lever_on", "bridge", "hole")
        names.forEach { name ->
            val source = File(assetsDir, "src-original/icon_" + name + ".jpg")
            assertTrue("missing source for " + name, source.isFile)
            assertTrue(name + " source must not be empty", source.length() > 10_000L)
            val image = ImageIO.read(source) ?: error("unreadable source for " + name)
            assertTrue(
                name + " source must be a real picture, got " + image.width + "x" + image.height,
                image.width >= TILE_SIZE && image.height >= TILE_SIZE,
            )
        }
    }

}
