package ru.thepirate.bunny.ui

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Правило проекта: ни один файл кода не длиннее 500 строк. */
class SourceSizeTest {
    @Test
    fun noSourceFileIsLongerThanFiveHundredLines() {
        val moduleDir = listOf(File("."), File("app"))
            .firstOrNull { File(it, "src/main/java/ru/thepirate/bunny/MainActivity.kt").isFile }
            ?: error("module directory not found")
        val files = File(moduleDir, "src/main/java").walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
        assertTrue("исходники не найдены", files.size > 50)
        files.forEach { file ->
            val lines = file.readLines().size
            assertTrue(file.name + " is too long: " + lines, lines <= 500)
        }
    }
}