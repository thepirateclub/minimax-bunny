package ru.thepirate.bunny.data

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Разбор вложений истории: адрес берётся только из ответа шлюза, чужой адрес не считается ссылкой. */
class AttachmentsParseTest {
    @Test
    fun fileFormWithAddressBecomesAvailableImage() {
        val item = JSONObject(
            """
            {"attachments":[{"attachment_type":1,"attachment":"https://cdn.hailuoai.com/a.png",
            "file":{"file_url":"https://cdn.hailuoai.com/a.png","file_name":"Схема.png","object_key":"k/1"}}]}
            """.trimIndent(),
        )

        val attachment = parseMessageAttachments(item, "m1").single()

        assertEquals("Схема.png", attachment.name)
        assertEquals("https://cdn.hailuoai.com/a.png", attachment.url)
        assertEquals("image/png", attachment.mimeType)
        assertTrue(attachment.isImage)
        assertTrue(attachment.isAvailable)
    }

    @Test
    fun metaFormWithoutAddressStaysUnavailable() {
        val item = JSONObject(
            """
            {"attachments":[{"meta":{"attachment_type":2,"file_name":"report.pdf",
            "mime_type":"application/pdf","size_bytes":2048}}]}
            """.trimIndent(),
        )

        val attachment = parseMessageAttachments(item, "m2").single()

        assertEquals("report.pdf", attachment.name)
        assertEquals("application/pdf", attachment.mimeType)
        assertEquals(2048L, attachment.sizeBytes)
        assertFalse(attachment.isImage)
        assertFalse(attachment.isAvailable)
        assertNull(attachment.url)
    }

    @Test
    fun relativePreviewAndForeignSchemesAreNotAddresses() {
        val item = JSONObject(
            """
            {"attachments":[{"attachment_type":1,"attachment":"/mavis/api/file/preview?x=1",
            "preview_url":"javascript:alert(1)","file":{"file_name":"a.png"}}]}
            """.trimIndent(),
        )

        val attachment = parseMessageAttachments(item, "m3").single()

        assertFalse(attachment.isAvailable)
        assertNull(attachment.url)
        assertEquals("a.png", attachment.name)
        assertTrue(attachment.isImage)
    }

    @Test
    fun nameFallsBackToAddressAndObjectKey() {
        val byUrl = parseAttachment(JSONObject("""{"attachment":"https://cdn.hailuoai.com/files/otchet.docx"}"""), "x")
        assertEquals("otchet.docx", byUrl?.name)

        val byKey = parseAttachment(JSONObject("""{"file":{"object_key":"bucket/2026/scan.pdf"}}"""), "y")
        assertEquals("scan.pdf", byKey?.name)
        assertEquals("application/pdf", byKey?.mimeType)
    }

    @Test
    fun imageIsDetectedByTypeMimeAndExtension() {
        assertTrue(isImageAttachment(1L, null, "application/octet-stream", "blob"))
        assertTrue(isImageAttachment(null, "image", "application/octet-stream", "blob"))
        assertTrue(isImageAttachment(null, null, "image/webp", "blob"))
        assertTrue(isImageAttachment(null, null, "application/octet-stream", "photo.JPEG"))
        assertFalse(isImageAttachment(2L, "file", "application/pdf", "report.pdf"))
    }

    @Test
    fun messageWithoutUsableEntriesHasNoAttachments() {
        assertTrue(parseMessageAttachments(JSONObject("""{"content":"текст"}"""), "m4").isEmpty())
        assertTrue(parseMessageAttachments(JSONObject("""{"attachments":[null,{}]}"""), "m5").isEmpty())
    }

    @Test
    fun historyMessageWithOnlyAttachmentsIsKept() {
        val files = listOf(ChatAttachment("a1", "f.txt", "text/plain", 10L, null, false))

        val user = mapHistoryMessage(CloudMessage("u1", "user", 1L, "", 1, "", emptyList(), files))
        val assistant = mapHistoryMessage(CloudMessage("a1", "assistant", 2L, "", 1, "", emptyList(), files))
        val empty = mapHistoryMessage(CloudMessage("u2", "user", 3L, "   ", 1, "", emptyList()))

        assertNotNull(user)
        assertEquals(files, user?.attachments)
        assertNotNull(assistant)
        assertEquals(files, assistant?.attachments)
        assertNull(empty)
    }
}
