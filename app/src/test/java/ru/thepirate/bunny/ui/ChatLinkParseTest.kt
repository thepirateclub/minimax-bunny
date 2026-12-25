package ru.thepirate.bunny.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatLinkParseTest {
    private val id = "mvs_0123456789abcdef0123456789abcdef"
    private val otherId = "mvs_fedcba9876543210fedcba9876543210"

    private fun part(content: String): MessageSegment.TextPart =
        messageSegments(content).single() as MessageSegment.TextPart

    private fun linkLabels(part: MessageSegment.TextPart): List<String> =
        part.chatLinkSpans.map { part.text.substring(it.start, it.end) }

    private fun codeStrings(part: MessageSegment.TextPart): List<String> =
        part.codeSpans.map { part.text.substring(it.start, it.end) }

    @Test
    fun markdownLinkKeepsTitleAsActiveLinkWithSessionId() {
        val content = "Готово. Подробности в [отчёте по задаче](#bunny/task/$id)."
        val part = part(content)
        assertEquals("Готово. Подробности в отчёте по задаче.", part.text)
        assertEquals(listOf("отчёте по задаче"), linkLabels(part))
        assertEquals(listOf(id), part.chatLinkSpans.map { it.sessionId })
        assertFalse(part.text.contains("#bunny/task"))
        assertFalse(part.text.contains(id))
        assertEquals(part.text, displayMessageText(content))
    }

    @Test
    fun markdownLinkWithWebTaskAddressAlsoOpensChat() {
        val part = part("Итог: [Отчёт](https://bunny/task/$id)")
        assertEquals("Итог: Отчёт", part.text)
        assertEquals(listOf("Отчёт"), linkLabels(part))
        assertEquals(listOf(id), part.chatLinkSpans.map { it.sessionId })
    }

    @Test
    fun rawHashLinkStaysVisibleAndBecomesActiveLink() {
        val raw = "#bunny/task/$id"
        val part = part("Ссылка на задачу: $raw и всё.")
        assertEquals("Ссылка на задачу: $raw и всё.", part.text)
        assertEquals(listOf(raw), linkLabels(part))
        assertEquals(listOf(id), part.chatLinkSpans.map { it.sessionId })
    }

    @Test
    fun rawHttpsLinkStaysVisibleAndBecomesActiveLink() {
        val raw = "https://bunny/task/$id"
        val part = part("Открыть: $raw")
        assertEquals("Открыть: $raw", part.text)
        assertEquals(listOf(raw), linkLabels(part))
        assertEquals(listOf(id), part.chatLinkSpans.map { it.sessionId })
    }

    @Test
    fun multipleLinksKeepTheirOwnRangesAndIds() {
        val a = "#bunny/task/$id"
        val b = "https://bunny/task/$otherId"
        val content = "Первая [задача](#bunny/task/$id), вторая $a и третья $b"
        val part = part(content)
        assertEquals("Первая задача, вторая $a и третья $b", part.text)
        assertEquals(listOf("задача", a, b), linkLabels(part))
        assertEquals(listOf(id, id, otherId), part.chatLinkSpans.map { it.sessionId })
    }

    @Test
    fun serviceTaskLinkAndSessionIdLinesAreNotLinks() {
        val content = "Готово.\nTask link: #bunny/task/$id\nSession ID: $id"
        val part = part(content)
        assertEquals("Готово.", part.text)
        assertTrue(part.chatLinkSpans.isEmpty())
        assertEquals("Готово.", displayMessageText(content))
        assertFalse(part.text.contains("Task link"))
        assertFalse(part.text.contains(id))

        val bullet = part("Готово\n- Task link: https://bunny/task/$id\nSession ID: $id")
        assertEquals("Готово", bullet.text)
        assertTrue(bullet.chatLinkSpans.isEmpty())
    }

    @Test
    fun inlineSessionLabelAndBareSessionIdAreRemovedWithoutLinks() {
        val inline = part("Готово, Session ID: $id")
        assertEquals("Готово", inline.text)
        assertTrue(inline.chatLinkSpans.isEmpty())
        val bare = part("Готово. ID: $id")
        assertEquals("Готово. ID:", bare.text)
        assertTrue(bare.chatLinkSpans.isEmpty())
    }

    @Test
    fun linkInsideInlineCodeStaysLiteralAndIsNotActive() {
        val raw = "#bunny/task/$id"
        val content = "Команда: `$raw` конец"
        val part = part(content)
        assertEquals("Команда: $raw конец", part.text)
        assertEquals(listOf(raw), codeStrings(part))
        assertTrue(part.chatLinkSpans.isEmpty())

        val markdown = "[Отчёт](#bunny/task/$id)"
        val quoted = part("Пример: `$markdown`")
        assertEquals("Пример: $markdown", quoted.text)
        assertEquals(listOf(markdown), codeStrings(quoted))
        assertTrue(quoted.chatLinkSpans.isEmpty())
    }

    @Test
    fun boldWebLinksAndInlineCodeStayIntactAroundChatLink() {
        val content = "**Жирный** и [сайт](https://example.com) и [Отчёт](#bunny/task/$id) и `код`"
        val part = part(content)
        assertEquals("Жирный и сайт (https://example.com) и Отчёт и код", part.text)
        assertEquals(listOf("Отчёт"), linkLabels(part))
        assertEquals(listOf("код"), codeStrings(part))
        assertFalse(part.text.contains("**"))
        assertFalse(part.text.contains("`"))
    }

    @Test
    fun boldLabelAndPunctuationAroundLinkAreCleaned() {
        val part = part("Смотри [**Отчёт**](#bunny/task/$id) .")
        assertEquals("Смотри Отчёт.", part.text)
        assertEquals(listOf("Отчёт"), linkLabels(part))
    }

    @Test
    fun unclosedBacktickBeforeLinkDoesNotBreakActiveLink() {
        val part = part("Открой `файл и [Отчёт](#bunny/task/$id)")
        assertEquals("Открой `файл и Отчёт", part.text)
        assertEquals(listOf("Отчёт"), linkLabels(part))
        assertTrue(part.codeSpans.isEmpty())
    }

    @Test
    fun invalidTaskPathWithoutSessionIdDoesNotBecomeChatLink() {
        val part = part("Пример [Задача](#bunny/task/abc123)")
        assertEquals("Пример Задача", part.text)
        assertTrue(part.chatLinkSpans.isEmpty())
    }

    @Test
    fun deliverAssetsCardsStayIntactNextToChatLink() {
        val content = "Итог: [Отчёт](#bunny/task/$id)\n" +
            "<deliver-assets><media role=\"deliverable\" type=\"file\" src=\"/tmp/report.pdf\" name=\"report.pdf\" caption=\"Готово\" /></deliver-assets>\n" +
            "Конец"
        val segments = messageSegments(content)
        assertEquals(3, segments.size)
        val before = segments[0] as MessageSegment.TextPart
        assertEquals("Итог: Отчёт", before.text)
        assertEquals(listOf("Отчёт"), linkLabels(before))
        val item = (segments[1] as MessageSegment.Assets).items.single()
        assertEquals("report.pdf", item.name)
        assertEquals("Готово", item.caption)
        val after = segments[2] as MessageSegment.TextPart
        assertEquals("Конец", after.text)
    }
}
