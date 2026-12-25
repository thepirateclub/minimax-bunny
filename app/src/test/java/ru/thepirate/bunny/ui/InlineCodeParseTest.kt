package ru.thepirate.bunny.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InlineCodeParseTest {
    private fun textPart(content: String): MessageSegment.TextPart =
        messageSegments(content).single() as MessageSegment.TextPart

    private fun codeStrings(part: MessageSegment.TextPart): List<String> =
        part.codeSpans.map { part.text.substring(it.start, it.end) }

    @Test
    fun inlineCodeIsShownWithoutQuotesAndMarkedAsSpan() {
        val content = "Запусти `npm ci` и открой `README.md`."
        val part = textPart(content)
        assertEquals("Запусти npm ci и открой README.md.", part.text)
        assertEquals(listOf("npm ci", "README.md"), codeStrings(part))
        assertFalse(part.text.contains("`"))
        assertEquals(part.text, displayMessageText(content))
    }

    @Test
    fun lineBreaksSurviveAroundInlineCode() {
        val content = "Первая строка\n`код`\nТретья строка"
        val part = textPart(content)
        assertEquals("Первая строка\nкод\nТретья строка", part.text)
        assertEquals(listOf("код"), codeStrings(part))
        assertEquals(part.text, displayMessageText(content))
    }

    @Test
    fun unclosedQuoteIsShownAsPlainCharacter() {
        val content = "Открой `файл и всё"
        val part = textPart(content)
        assertEquals(content, part.text)
        assertTrue(part.codeSpans.isEmpty())
        assertEquals(content, displayMessageText(content))
    }

    @Test
    fun oddBacktickCountKeepsClosedFragmentsAndLastQuoteLiterally() {
        val part = textPart("Запусти `npm ci` и проверь `отчёт")
        assertEquals("Запусти npm ci и проверь `отчёт", part.text)
        assertEquals(listOf("npm ci"), codeStrings(part))
    }

    @Test
    fun unclosedQuoteOnOneLineDoesNotSwallowNextLine() {
        val content = "Открой `файл\n`код`"
        val part = textPart(content)
        assertEquals("Открой `файл\nкод", part.text)
        assertEquals(listOf("код"), codeStrings(part))
    }

    @Test
    fun emptyFragmentDisappearsWithoutArtifacts() {
        val adjacent = textPart("До``После")
        assertEquals("ДоПосле", adjacent.text)
        assertTrue(adjacent.codeSpans.isEmpty())
        val spaced = textPart("До `` После")
        assertEquals("До После", spaced.text)
        assertTrue(spaced.codeSpans.isEmpty())
        assertTrue(messageSegments("``").isEmpty())
        assertEquals("", displayMessageText("``"))
    }

    @Test
    fun codeContentIsLiteralWithoutBoldLinkAndSpaceCleanup() {
        val content = "Запусти `npm run **все** [тут](https://example.com)  --flag`."
        val part = textPart(content)
        assertEquals("Запусти npm run **все** [тут](https://example.com)  --flag.", part.text)
        assertEquals(listOf("npm run **все** [тут](https://example.com)  --flag"), codeStrings(part))
    }

    @Test
    fun existingBoldLinksAndHeadingCleanupStayIntact() {
        val content = "**Жирный** и [ссылка](https://example.com)\n# Заголовок\nЗапусти `команду`"
        val part = textPart(content)
        assertEquals("Жирный и ссылка (https://example.com)\nЗаголовок\nЗапусти команду", part.text)
        assertEquals(listOf("команду"), codeStrings(part))
    }

    @Test
    fun codeAdjacentToDeliverAssetsStaysSeparateAndCardsIntact() {
        val content = """
            Запусти `gradlew.bat assembleDebug`
            <deliver-assets>
            <media role="deliverable" type="file" src="/tmp/report.pdf" name="report.pdf" caption="Отчёт" />
            </deliver-assets>
            Готово `ok`
        """.trimIndent()
        val segments = messageSegments(content)
        assertEquals(3, segments.size)
        val before = segments[0] as MessageSegment.TextPart
        assertEquals("Запусти gradlew.bat assembleDebug", before.text)
        assertEquals(listOf("gradlew.bat assembleDebug"), codeStrings(before))
        val item = (segments[1] as MessageSegment.Assets).items.single()
        assertEquals("report.pdf", item.name)
        assertEquals("Отчёт", item.caption)
        val after = segments[2] as MessageSegment.TextPart
        assertEquals("Готово ok", after.text)
        assertEquals(listOf("ok"), codeStrings(after))
        val display = displayMessageText(content)
        assertFalse(display.contains("<deliver-assets"))
        assertFalse(display.contains("`"))
    }

    @Test
    fun unclosedQuoteBeforeDeliverAssetsDoesNotBreakCards() {
        val content = """
            Открой `файл
            <deliver-assets>
            <media role="deliverable" type="file" src="/tmp/log.txt" name="log.txt" caption="Журнал" />
            </deliver-assets>
            После блока
        """.trimIndent()
        val segments = messageSegments(content)
        assertEquals(3, segments.size)
        val before = segments[0] as MessageSegment.TextPart
        assertEquals("Открой `файл", before.text)
        assertTrue(before.codeSpans.isEmpty())
        val item = (segments[1] as MessageSegment.Assets).items.single()
        assertEquals("log.txt", item.name)
        assertEquals("После блока", (segments[2] as MessageSegment.TextPart).text)
    }

    @Test
    fun markupTagsInsideInlineCodeStayLiteralText() {
        val content = """
            Пример: `<deliver-assets><media role="deliverable" src="/tmp/a" name="a" /></deliver-assets>` конец
        """.trimIndent()
        val segments = messageSegments(content)
        assertEquals(1, segments.size)
        val part = segments.single() as MessageSegment.TextPart
        val code = "<deliver-assets><media role=\"deliverable\" src=\"/tmp/a\" name=\"a\" /></deliver-assets>"
        assertEquals("Пример: $code конец", part.text)
        assertEquals(listOf(code), codeStrings(part))
    }
}
