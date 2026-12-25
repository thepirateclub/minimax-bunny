package ru.thepirate.bunny.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.thepirate.bunny.data.UiLanguage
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
    private val enFile = File(moduleDir, "src/main/res/values/strings.xml")
    private val ruFile = File(moduleDir, "src/main/res/values-ru/strings.xml")
    private val stringsFile = enFile
    private val uiDir = File(moduleDir, "src/main/java/ru/thepirate/bunny/ui")
    private val srcDir = File(moduleDir, "src/main/java")

    private val allowedLatin = setOf("Bunny", "MiniMax", "dp")
    private val allowedWithoutCyrillic = setOf("app_name", "nav_bunny", "title_bunny", "chat_wait_separator", "settings_language_english")
    private val formatSpec = Regex("%(\\d+\\$)?[sd]")
    private val indexedSpec = Regex("%(\\d+)\\$[sd]")
    private val stringLiteral = Regex("\"((?:\\\\.|[^\"\\\\])*)\"")

    private fun entries(file: File = stringsFile): Map<String, String> {
        val document = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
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
    fun resourcesAreWellFormedInBothLanguages() {
        val en = entries(enFile)
        val ru = entries(ruFile)
        assertTrue("expected many English strings, got " + en.size, en.size > 150)
        assertEquals("English and Russian must have the same keys", en.keys, ru.keys)
        assertEquals(setOf("en", "ru"), setOf(UiLanguage.ENGLISH.tag, UiLanguage.RUSSIAN.tag))
        assertEquals(UiLanguage.ENGLISH, UiLanguage.fromTag(null))
        assertEquals(UiLanguage.ENGLISH, UiLanguage.fromTag("en"))
        assertEquals(UiLanguage.RUSSIAN, UiLanguage.fromTag("ru"))
        assertEquals(UiLanguage.ENGLISH, UiLanguage.fromTag("de"))
        en.forEach { (name, value) -> checkEntry(name, value, english = true) }
        ru.forEach { (name, value) -> checkEntry(name, value, english = false) }
        assertEquals("English", en["settings_language_english"])
        assertEquals("Русский", en["settings_language_russian"])
        assertEquals("English", ru["settings_language_english"])
        assertEquals("Русский", ru["settings_language_russian"])
    }

    private fun checkEntry(name: String, value: String, english: Boolean) {
        assertTrue("empty string " + name, value.isNotBlank())
        assertFalse("apostrophe needs escaping in " + name, value.contains("'"))
        val withoutSpec = value.replace(formatSpec, " ")
        if (english) {
            if (name != "settings_language_russian") {
                assertFalse("Cyrillic in English " + name + ": " + value, Regex("[А-Яа-яЁё]").containsMatchIn(value))
            }
            assertFalse("bad format specifier in " + name + ": " + value, withoutSpec.contains('%'))
        } else {
            if (name != "settings_language_english") {
                val latin = Regex("[A-Za-z]+").findAll(withoutSpec).map { it.value }.toList()
                latin.forEach { word ->
                    assertTrue("Latin word in " + name + ": " + value, word in allowedLatin)
                }
            }
            if (name !in allowedWithoutCyrillic) {
                assertTrue(
                    "no Cyrillic in " + name + ": " + value,
                    value.any { it in 'А'..'я' || it == 'Ё' || it == 'ё' },
                )
            }
            assertFalse("bad format specifier in " + name + ": " + value, withoutSpec.contains('%'))
        }
        checkPlaceholders(name, value)
        val other = if (english) ruOrNull(name) else enOrNull(name)
        if (other != null) {
            assertEquals("format placeholders differ for " + name, placeholderSignature(other), placeholderSignature(value))
        }
    }

    private fun ruOrNull(name: String): String? = entriesRuCache[name]
    private fun enOrNull(name: String): String? = entriesEnCache[name]
    private val entriesEnCache: Map<String, String> by lazy { entries(enFile) }
    private val entriesRuCache: Map<String, String> by lazy { entries(ruFile) }

    @Test
    fun kotlinUiHasNoHardcodedUserText() {
        val files = srcDir.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
        assertTrue("production sources not found in " + srcDir, files.size > 50)
        // Exact server-side system phrases allowed only as dictionary keys in the step summary files.
        val allowedKeys = systemPhraseKeys()
        val allowedSentinels = setOf("No project selected", "stream input is not available")
        files.forEach { file ->
            val isSummary = file.name in setOf("ActivitySummary.kt", "StepLogic.kt")
            val code = stripComments(file.readText())
            val literals = stringLiteral.findAll(code).map { it.groupValues[1] }.toList()
            fun isTechnical(lit: String): Boolean {
                val trimmed = lit.trim()
                return lit in allowedSentinels ||
                    (isSummary && lit.lowercase() in allowedKeys) ||
                    Regex("^https?://\\S+$").matches(trimmed) ||
                    Regex("^[A-Za-z][A-Za-z0-9+.-]*://\\S+$").matches(trimmed) ||
                    Regex("^[A-Za-z0-9_./-]+$").matches(trimmed) ||
                    Regex("^[A-Za-z0-9_]+$").matches(trimmed) ||
                    Regex("^\\.[A-Za-z]+$").matches(trimmed) ||
                    trimmed.all { it in " .·-—–0123456789" }
            }
            val cyrillic = literals.filter { lit ->
                lit.any { it in 'А'..'я' || it == 'Ё' || it == 'ё' } && !isTechnical(lit)
            }
            assertTrue(file.name + " has hardcoded Cyrillic literal: " + cyrillic, cyrillic.isEmpty())
            val englishSentence = literals.filter { lit ->
                val words = Regex("[A-Za-z]+").findAll(lit).map { it.value }.toList()
                val shortPhrase = words.size in 1..2 && words.all { it.length >= 3 } && lit.contains(' ')
                val sentence = words.size >= 3 && words.all { it.length >= 2 } && lit.any { it == ' ' }
                (shortPhrase || sentence) && !isTechnical(lit) && !lit.startsWith("Bearer ") && !lit.contains('$') && lit !in setOf("chat", "en", "ru") && !lit.startsWith("%") && !lit.contains("%1") && !lit.contains('(') && !lit.contains('=') && !lit.contains(",")
            }
            assertTrue(file.name + " has hardcoded English sentence literal: " + englishSentence, englishSentence.isEmpty())
            val patterns = listOf(
                "Text literal" to "\\bText\\s*\\(\\s*\"[^\"]*[A-Za-zА-Яа-яЁё][^\"]*\"",
                "UI parameter literal" to
                    "\\b(?:text|title|message|description|contentDescription|actionLabel|retryLabel|subtitle|subject|placeholder|hint)" +
                    "\\s*=\\s*\"[^\"]*[A-Za-zА-Яа-яЁё][^\"]*\"",
                "clipboard label literal" to "ClipData\\.newPlainText\\s*\\(\\s*\"[^\"]*[A-Za-zА-Яа-яЁё][^\"]*\"",
                "toast literal" to "Toast\\.makeText\\s*\\(\\s*[^,]*,\\s*\"[^\"]*[A-Za-zА-Яа-яЁё]",
            )
            patterns.forEach { (label, pattern) ->
                val hit = Regex(pattern).find(code)
                assertTrue(file.name + " has hardcoded " + label + ": " + hit?.value, hit == null)
            }
        }
    }

    /** Точные исходные фразы словаря системных шагов (нормализованы в нижний регистр). */
    private fun systemPhraseKeys(): Set<String> {
        val summary = File(uiDir, "ActivitySummary.kt").readText() + "\n" + File(uiDir, "StepLogic.kt").readText()
        val block = summary.substringAfter("SystemDescriptionDonePhrases").substringBefore("fun cleanStepDetail")
        return Regex("\"([^\"]+)\"").findAll(block).map { it.groupValues[1].lowercase() }.toSet()
    }

    @Test
    fun everyRStringReferenceExists() {
        val all = entries(enFile).keys + entries(ruFile).keys
        val files = srcDir.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
        val used = mutableSetOf<String>()
        files.forEach { file ->
            Regex("R\\.string\\.([A-Za-z0-9_]+)").findAll(file.readText()).forEach { used.add(it.groupValues[1]) }
        }
        assertTrue("expected string references", used.size > 50)
        used.forEach { name -> assertTrue("missing R.string." + name, name in all) }
    }

    private fun placeholderSignature(value: String): List<Pair<Int, Char>> {
        val indexed = indexedSpec.findAll(value).map { it.groupValues[1].toInt() to it.value.last() }.toList()
        val bare = Regex("%[sd]").findAll(value.replace(indexedSpec, " ")).map { it.value.last() }.toList()
        val bareIndexed = bare.mapIndexed { i, type -> (indexed.size + i + 1) to type }
        return (indexed + bareIndexed).sortedWith(compareBy({ it.first }, { it.second }))
    }

    private fun checkPlaceholders(name: String, value: String) {
        val sig = placeholderSignature(value)
        val indices = sig.map { it.first }.toSet()
        if (indices.isNotEmpty()) {
            assertEquals("format args must be 1..N in " + name + ": " + value, (1..indices.size).toSet(), indices)
        }
        val withoutIndexed = value.replace(indexedSpec, " ")
        sig.groupBy({ it.first }, { it.second }).forEach { (index, types) ->
            assertEquals("placeholder type conflict for %" + index + " in " + name + ": " + value, 1, types.distinct().size)
        }
        assertFalse("stray percent in " + name + ": " + value, Regex("%(?!\\d+\\\$[sd]|[sd])").containsMatchIn(withoutIndexed.replace("%s", " ").replace("%d", " ")))
    }

    @Test
    fun placeholderTypeConflictIsRejected() {
        var rejected = false
        try {
            checkPlaceholders("conflict_sample", "Value %1\$s and %1\$d")
        } catch (e: AssertionError) {
            rejected = true
        }
        assertTrue("conflicting placeholder types must be rejected", rejected)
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
