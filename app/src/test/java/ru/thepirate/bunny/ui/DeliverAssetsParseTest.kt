package ru.thepirate.bunny.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeliverAssetsParseTest {
    @Test
    fun blockAtEndIsRemovedFromTextAndParsed() {
        val content = """
            Готово. Файл собран.
            <deliver-assets>
            <media role="deliverable" type="file" src="H:\work\report.pdf" name="report.pdf" caption="Итоговый отчёт" />
            </deliver-assets>
        """.trimIndent()
        val segments = messageSegments(content)
        assertEquals(2, segments.size)
        assertTrue(segments[0] is MessageSegment.TextPart)
        assertEquals("Готово. Файл собран.", (segments[0] as MessageSegment.TextPart).text)
        val item = (segments[1] as MessageSegment.Assets).items.single()
        assertEquals("deliverable", item.role)
        assertEquals(DeliverableType.FILE, item.type)
        assertEquals("H:\\work\\report.pdf", item.src)
        assertEquals("report.pdf", item.name)
        assertEquals("Итоговый отчёт", item.caption)
        val text = displayMessageText(content)
        assertEquals("Готово. Файл собран.", text)
        assertFalse(text.contains("<deliver-assets"))
        assertFalse(text.contains("<media"))
    }

    @Test
    fun blockInMiddleKeepsTextBeforeAndAfter() {
        val content = "До блока\n<deliver-assets>\n" +
            "<media role=\"deliverable\" type=\"image\" src=\"/tmp/a.png\" name=\"a.png\" caption=\"Схема\" />\n" +
            "</deliver-assets>\nПосле блока"
        val segments = messageSegments(content)
        assertEquals(3, segments.size)
        assertEquals("До блока", (segments[0] as MessageSegment.TextPart).text)
        val item = (segments[1] as MessageSegment.Assets).items.single()
        assertEquals(DeliverableType.IMAGE, item.type)
        assertEquals("Схема", item.caption)
        assertEquals("После блока", (segments[2] as MessageSegment.TextPart).text)
        assertEquals("До блока\nПосле блока", displayMessageText(content))
    }

    @Test
    fun multipleItemsKeepOrderTypesAndCaptions() {
        val content = """
            Перед выдачей
            <deliver-assets>
            <media role="deliverable" type="file" src="C:\out\one.pdf" name="one.pdf" caption="Первый" />
            <media role="deliverable" type="image" src="C:\out\two.png" name="two.png" caption="Второй" />
            <media role="deliverable" type="link" src="https://example.com/doc" name="Документ" caption="Третий" />
            <media role="evidence" type="file" src="C:\out\log.txt" name="log.txt" caption="Четвёртый" />
            </deliver-assets>
            После выдачи
        """.trimIndent()
        val segments = messageSegments(content)
        assertEquals(3, segments.size)
        val items = (segments[1] as MessageSegment.Assets).items
        assertEquals(listOf("one.pdf", "two.png", "Документ", "log.txt"), items.map { it.name })
        assertEquals(listOf("Первый", "Второй", "Третий", "Четвёртый"), items.map { it.caption })
        assertEquals(
            listOf(DeliverableType.FILE, DeliverableType.IMAGE, DeliverableType.LINK, DeliverableType.FILE),
            items.map { it.type },
        )
        assertTrue(items[3].isEvidence)
        assertFalse(items[0].isEvidence)
        assertEquals("Перед выдачей\nПосле выдачи", displayMessageText(content))
    }

    @Test
    fun attributesInAnyOrderSingleQuotesAndEntitiesAreParsed() {
        val content = "<deliver-assets><media caption=\"Tom &amp; Jerry\" src='C:\\a\\b.png' type='image' name=\"\" role='evidence' /></deliver-assets>"
        val item = messageDeliverables(content).single()
        assertEquals(DeliverableType.IMAGE, item.type)
        assertEquals("Tom & Jerry", item.caption)
        assertEquals("C:\\a\\b.png", item.src)
        assertEquals("b.png", item.displayName)
        assertTrue(item.isEvidence)
        assertEquals("", displayMessageText(content))
    }

    @Test
    fun streamingPartialBlockNeverLeaksRawTags() {
        val partial = "Начинаю выдачу\n<deliver-assets>\n" +
            "<media role=\"deliverable\" type=\"file\" src=\"H:\\a.txt\" name=\"a.txt\" caption=\"A\" />\n" +
            "<media role=\"deliverable\" type=\"file\" src=\"H:\\b.tx"
        val segments = messageSegments(partial)
        assertEquals("Начинаю выдачу", (segments.first() as MessageSegment.TextPart).text)
        val items = segments.filterIsInstance<MessageSegment.Assets>().flatMap { it.items }
        assertEquals(1, items.size)
        assertEquals("a.txt", items[0].name)
        val display = displayMessageText(partial)
        assertEquals("Начинаю выдачу", display)
        assertFalse(display.contains("<deliver-assets"))
        assertFalse(display.contains("<media"))
        val cut = displayMessageText("Текст <deliver-a")
        assertEquals("Текст", cut)
        assertFalse(cut.contains("<deliver"))
    }

    @Test
    fun blockOnlyMessageHasVisibleContentButNoPlainText() {
        val content = "<deliver-assets>\n" +
            "<media role=\"deliverable\" type=\"file\" src=\"C:\\x\\doc.txt\" name=\"doc.txt\" caption=\"Документ\" />\n" +
            "</deliver-assets>"
        assertTrue(hasVisibleMessageContent(content))
        assertEquals("", displayMessageText(content))
        assertEquals(1, messageDeliverables(content).size)
        assertFalse(hasVisibleMessageContent("  \n "))
    }

    @Test
    fun strayMediaTagOutsideBlockBecomesCardNotText() {
        val content = "Файл: <media role=\"deliverable\" type=\"file\" src=\"/tmp/a.txt\" name=\"a.txt\" caption=\"A\" /> готов"
        val segments = messageSegments(content)
        assertEquals(3, segments.size)
        assertEquals("Файл:", (segments[0] as MessageSegment.TextPart).text)
        assertEquals("a.txt", (segments[1] as MessageSegment.Assets).items.single().name)
        assertEquals("готов", (segments[2] as MessageSegment.TextPart).text)
        val display = displayMessageText(content)
        assertEquals("Файл:\nготов", display)
        assertFalse(display.contains("<media"))
        assertFalse(display.contains("deliver-assets"))
    }

    @Test
    fun multipleBlocksKeepOrderAndAllItems() {
        val first = "<deliver-assets><media role=\"deliverable\" type=\"file\" src=\"/a\" name=\"a\" caption=\"A\" /></deliver-assets>"
        val second = "<deliver-assets><media role=\"deliverable\" type=\"image\" src=\"/b\" name=\"b\" caption=\"B\" /></deliver-assets>"
        val content = "Старт\n" + first + "\nСередина\n" + second + "\nФиниш"
        val segments = messageSegments(content)
        assertEquals(5, segments.size)
        assertEquals("Старт", (segments[0] as MessageSegment.TextPart).text)
        assertEquals("a", (segments[1] as MessageSegment.Assets).items.single().name)
        assertEquals("Середина", (segments[2] as MessageSegment.TextPart).text)
        assertEquals("b", (segments[3] as MessageSegment.Assets).items.single().name)
        assertEquals("Финиш", (segments[4] as MessageSegment.TextPart).text)
        assertEquals(2, messageDeliverables(content).size)
    }
}
