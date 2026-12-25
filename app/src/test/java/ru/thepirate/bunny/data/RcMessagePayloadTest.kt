package ru.thepirate.bunny.data

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/** Тело сообщения в диалог ПК: вложения уходят ключом объекта, без data_url. */
class RcMessagePayloadTest {
    private val first = "3f2504e0-4f89-11d3-9a0c-0305e82c3301"
    private val second = "3f2504e0-4f89-11d3-9a0c-0305e82c3302"

    @Test
    fun textOnlyPayloadHasNoAttachments() {
        val json = JSONObject(rcSendPayload("Привет", emptyList()))

        assertEquals("Привет", json.getString("content"))
        assertFalse(json.has("attachments"))
    }

    @Test
    fun attachmentsAreSentByObjectKey() {
        val json = JSONObject(
            rcSendPayload(
                "",
                listOf(
                    RcSendAttachment("image", "a.png", "image/png", first),
                    RcSendAttachment("file", "b.pdf", "application/pdf", second),
                ),
            ),
        )

        assertEquals("", json.getString("content"))
        val array = json.getJSONArray("attachments")
        assertEquals(2, array.length())
        val image = array.getJSONObject(0)
        assertEquals("image", image.getString("type"))
        assertEquals("a.png", image.getString("file_path"))
        assertEquals("a.png", image.getString("file_name"))
        assertEquals("image/png", image.getString("mime_type"))
        assertEquals(first, image.getString("object_key"))
        assertFalse(image.has("data_url"))
        val file = array.getJSONObject(1)
        assertEquals("file", file.getString("type"))
        assertEquals("b.pdf", file.getString("file_name"))
        assertEquals(second, file.getString("object_key"))
    }
}
