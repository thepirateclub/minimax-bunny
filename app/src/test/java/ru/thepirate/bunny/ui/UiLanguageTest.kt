package ru.thepirate.bunny.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Детерминированная проверка русской локализации: ресурсы корректны и без английских фраз,
 * форматные аргументы целые, UI-строки не зашиты в Kotlin.
 */
class UiLanguageTest {
    private val moduleDir = listOf(File("."), File("app"))
        .firstOrNull { File(it, "src/main/res/values/strings.xml").isFile }
        ?: error("module directory with strings.xml not found")
    private val stringsFile = File(moduleDir, "src/main/res/values/strings.xml")
    private val uiDir = File(moduleDir, "src/main/java/ru/thepirate/bunny/ui")
    private val srcDir = File(moduleDir, "src/main/java")

    private val allowedLatin = setOf("Bunny", "MiniMax", "dp")
    private val allowedWithoutCyrillic = setOf("app_name", "nav_bunny", "title_bunny", "chat_wait_separator")
    private val formatSpec = Regex("%(\\d+\\$)?[sd]")
    private val indexedSpec = Regex("%(\\d+)\\$[sd]")
    private val stringLiteral = Regex("\"((?:\\\\.|[^\"\\\\])*)\"")

    private fun entries(): Map<String, String> {
        val document = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(stringsFile)
        val nodes = document.getElementsByTagName("string")
        val result = linkedMapOf<String, String>()
        for (i in 0 until nodes.length) {
            val element = nodes.item(i) as Element
            val name = element.getAttribute("name")
            assertTrue("duplicate string " + name, result.put(name, element.textContent) == null)
        }
        return result
    }

    @Test
    fun resourcesAreWellFormedAndRussian() {
        val all = entries()
        assertTrue("expected many strings, got " + all.size, all.size > 150)
        all.forEach { (name, value) ->
            assertTrue("empty string " + name, value.isNotBlank())
            assertFalse("apostrophe needs escaping in " + name, value.contains("'"))
            val withoutSpec = value.replace(formatSpec, " ")
            val latin = Regex("[A-Za-z]+").findAll(withoutSpec).map { it.value }.toList()
            latin.forEach { word ->
                assertTrue("Latin word in " + name + ": " + value, word in allowedLatin)
            }
            if (name !in allowedWithoutCyrillic) {
                assertTrue(
                    "no Cyrillic in " + name + ": " + value,
                    value.any { it in 'А'..'я' || it == 'Ё' || it == 'ё' },
                )
            }
            assertFalse("bad format specifier in " + name + ": " + value, withoutSpec.contains('%'))
            val indices = indexedSpec.findAll(value).map { it.groupValues[1].toInt() }.toSet()
            if (indices.isNotEmpty()) {
                assertEquals("format args must be 1..N in " + name + ": " + value, (1..indices.size).toSet(), indices)
            }
        }
    }

    @Test
    fun kotlinUiHasNoHardcodedUserText() {
        val files = uiDir.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
        assertTrue("UI sources not found in " + uiDir, files.size > 10)
        files.forEach { file ->
            val code = stripComments(file.readText())
            val cyrillic = stringLiteral.findAll(code)
                .map { it.groupValues[1] }
                .filter { lit -> lit.any { it in 'А'..'я' || it == 'Ё' || it == 'ё' } }
                .toList()
            assertTrue(file.name + " has hardcoded Cyrillic literal: " + cyrillic, cyrillic.isEmpty())
            val patterns = listOf(
                "Text literal" to "\\bText\\s*\\(\\s*\"[^\"]*\"",
                "UI parameter literal" to
                    "\\b(?:text|title|message|description|contentDescription|actionLabel|retryLabel|subtitle|subject)" +
                    "\\s*=\\s*\"[^\"]*[A-Za-zА-Яа-яЁё][^\"]*\"",
                "clipboard label literal" to "ClipData\\.newPlainText\\s*\\(\\s*\"[^\"]*\"",
            )
            patterns.forEach { (label, pattern) ->
                val hit = Regex(pattern).find(code)
                assertTrue(file.name + " has hardcoded " + label + ": " + hit?.value, hit == null)
            }
        }
    }

    @Test
    fun everyRStringReferenceExists() {
        val all = entries().keys
        val files = srcDir.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
        val used = mutableSetOf<String>()
        files.forEach { file ->
            Regex("R\\.string\\.([A-Za-z0-9_]+)").findAll(file.readText()).forEach { used.add(it.groupValues[1]) }
        }
        assertTrue("expected string references", used.size > 50)
        used.forEach { name -> assertTrue("missing R.string." + name, name in all) }
    }

    /** Убирает комментарии, не трогая содержимое строковых литералов (например, URL). */
    private fun stripComments(source: String): String {
        val out = StringBuilder()
        var i = 0
        var state = 0
        while (i < source.length) {
            val c = source[i]
            val next = source.getOrNull(i + 1)
            when (state) {
                0 -> when {
                    c == '/' && next == '/' -> { state = 1; i += 2 }
                    c == '/' && next == '*' -> { state = 2; i += 2 }
                    c == '"' -> { out.append(c); state = 3; i++ }
                    c == '\'' -> { out.append(c); state = 4; i++ }
                    else -> { out.append(c); i++ }
                }
                1 -> if (c == '\n') { out.append(c); state = 0; i++ } else i++
                2 -> if (c == '*' && next == '/') { state = 0; i += 2 } else i++
                3 -> {
                    out.append(c)
                    if (c == '\\' && next != null) { out.append(next); i += 2 } else {
                        if (c == '"') state = 0
                        i++
                    }
                }
                4 -> {
                    out.append(c)
                    if (c == '\\' && next != null) { out.append(next); i += 2 } else {
                        if (c == '\'') state = 0
                        i++
                    }
                }
                else -> i++
            }
        }
        return out.toString()
    }
}
