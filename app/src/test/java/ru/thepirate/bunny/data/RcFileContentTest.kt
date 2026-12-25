package ru.thepirate.bunny.data

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

/** Чтение файла с компьютера через шлюз: папка и имя из пути, байты из ответа. */
class RcFileContentTest {
    @Test
    fun pathIsSplitIntoFolderAndName() {
        assertEquals(
            RcFileRef("C:\\Users\\me\\.minimax\\v2\\assets\\2026\\12\\25", "image-1.png"),
            rcFileRef("C:\\Users\\me\\.minimax\\v2\\assets\\2026\\12\\25\\image-1.png"),
        )
        assertEquals(RcFileRef("/home/me/assets", "a b.png"), rcFileRef(" /home/me/assets/a b.png "))
        assertEquals(RcFileRef("\\\\server\\share\\dir", "file.txt"), rcFileRef("\\\\server\\share\\dir\\file.txt"))
    }

    @Test
    fun namesLinksAndRootsAreNotRead() {
        assertNull(rcFileRef("image-1.png"))
        assertNull(rcFileRef("https://cdn.hailuoai.com/a.png"))
        assertNull(rcFileRef("/mavis/api/file/preview?x=1"))
        assertNull(rcFileRef("C:\\image-1.png"))
        assertNull(rcFileRef("C:\\dir\\"))
        assertNull(rcFileRef("C:\\dir\\.."))
        assertNull(rcFileRef(""))
    }

    @Test
    fun binaryAnswerIsDecodedAndTextIsKept() {
        val raw = byteArrayOf(0, 1, 2, 127, -1, -128)
        val binary = JSONObject()
            .put("type", "binary")
            .put("content", Base64.getEncoder().encodeToString(raw))
            .put("base_resp", JSONObject().put("status_code", 0))

        assertTrue(raw.contentEquals(parseRcFileContent(binary, 1024L)))
        val text = parseRcFileContent(JSONObject().put("type", "text").put("content", "abc"), 1024L)
        assertTrue(byteArrayOf(97, 98, 99).contentEquals(text))
    }

    @Test
    fun missingFileAndRefusalsGiveNothing() {
        val missing = JSONObject()
            .put("type", "binary")
            .put("content", "")
            .put("error", "not found")
            .put("base_resp", JSONObject().put("status_code", 0))
        assertNull(parseRcFileContent(missing, 1024L))
        assertNull(parseRcFileContent(JSONObject().put("type", "binary").put("content", "!!!"), 1024L))
        assertNull(parseRcFileContent(JSONObject().put("type", "folder").put("content", "x"), 1024L))
        assertNull(parseRcFileContent(JSONObject(), 1024L))
        val refused = JSONObject()
            .put("type", "text")
            .put("content", "secret")
            .put("base_resp", JSONObject().put("status_code", 1402020181))
        assertNull(parseRcFileContent(refused, 1024L))
    }

    @Test
    fun fileAboveTheLimitIsRefused() {
        val big = JSONObject().put("type", "text").put("content", "x".repeat(2048))
        val code = try {
            parseRcFileContent(big, 1024L)
            "no_failure"
        } catch (e: AttachmentTooLargeException) {
            "too_large"
        }
        assertEquals("too_large", code)
    }
}
