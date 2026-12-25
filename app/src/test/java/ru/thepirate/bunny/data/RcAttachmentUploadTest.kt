package ru.thepirate.bunny.data

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Загрузка вложения: инструкция шлюза проверяется до отправки байтов, как в ПК-клиенте. */
class RcAttachmentUploadTest {
    private val objectKey = "3f2504e0-4f89-11d3-9a0c-0305e82c3301"

    private fun instruction(
        url: String = "https://matrix-internal.oss-us-east-1.aliyuncs.com/",
        method: String = "POST",
        key: String = objectKey,
        size: String = "12",
        mime: String = "text/plain",
        purpose: String = REMOTE_CONTROL_PURPOSE_NAME,
        status: String = "204",
        acl: String = "private",
        overwrite: String = "true",
        signature: String = "signature",
        extra: Map<String, String> = emptyMap(),
    ) = RcUploadInstruction(
        objectKey = key,
        url = url,
        method = method,
        formFields = linkedMapOf(
            "key" to key,
            "policy" to "policy",
            "OSSAccessKeyId" to "access",
            "Signature" to signature,
            "success_action_status" to status,
            "Content-Type" to mime,
            "x-oss-content-type" to mime,
            "x-oss-meta-mxa-size" to size,
            "x-oss-meta-mxa-purpose" to purpose,
            "x-oss-object-acl" to acl,
            "x-oss-forbid-overwrite" to overwrite,
        ) + extra,
    )

    private fun failureCode(block: () -> Unit): String = try {
        block()
        "no_failure"
    } catch (e: RcAttachmentUploadError) {
        e.code
    } catch (e: Exception) {
        "unexpected:" + e::class.java.simpleName
    }

    private class FakeGateway(private val instruction: RcUploadInstruction) : RcAttachmentUploadGateway {
        val prepared = mutableListOf<Triple<String, String, Long>>()
        val uploaded = mutableListOf<Pair<String, ByteArray>>()

        override suspend fun prepare(
            accessToken: String,
            name: String,
            mimeType: String,
            sizeBytes: Long,
        ): RcUploadInstruction {
            prepared += Triple(name, mimeType, sizeBytes)
            return instruction
        }

        override suspend fun upload(
            instruction: RcUploadInstruction,
            name: String,
            mimeType: String,
            bytes: ByteArray,
        ) {
            uploaded += name to bytes
        }
    }

    @Test
    fun validInstructionIsAccepted() {
        validateUploadInstruction(instruction(), "text/plain", 12L)
    }

    @Test
    fun addressWithoutTrailingSlashIsTheStorageRoot() {
        validateUploadInstruction(
            instruction(url = "https://matrix-internal.oss-us-east-1.aliyuncs.com"),
            "text/plain",
            12L,
        )
        validateUploadInstruction(
            instruction(url = "https://matrix-internal-cn.oss-cn-shanghai.aliyuncs.com"),
            "text/plain",
            12L,
        )
    }

    @Test
    fun untrustedAddressIsRejected() {
        val cases = mapOf(
            "plain http" to instruction(url = "http://matrix-internal.oss-us-east-1.aliyuncs.com/"),
            "other host" to instruction(url = "https://files.example.com/"),
            "host that only looks trusted" to instruction(url = "https://matrix-internal.oss-us-east-1.aliyuncs.com.example.com/"),
            "credentials" to instruction(url = "https://user:pass@matrix-internal.oss-us-east-1.aliyuncs.com/"),
            "port" to instruction(url = "https://matrix-internal.oss-us-east-1.aliyuncs.com:8443/"),
            "path" to instruction(url = "https://matrix-internal.oss-us-east-1.aliyuncs.com/bucket"),
            "query" to instruction(url = "https://matrix-internal.oss-us-east-1.aliyuncs.com/?x=1"),
        )
        cases.forEach { (what, candidate) ->
            assertEquals(what, "untrusted_upload_url", failureCode { validateUploadInstruction(candidate, "text/plain", 12L) })
        }
    }

    @Test
    fun keyAndMethodMustBeValid() {
        assertEquals(
            "invalid_object_key",
            failureCode { validateUploadInstruction(instruction(key = "not-a-uuid"), "text/plain", 12L) },
        )
        assertEquals(
            "invalid_method",
            failureCode { validateUploadInstruction(instruction(method = "PUT"), "text/plain", 12L) },
        )
    }

    @Test
    fun formMustMatchTheFileAndPurpose() {
        val cases = mapOf(
            "size" to instruction(size = "13"),
            "mime" to instruction(mime = "image/png"),
            "purpose" to instruction(purpose = "MESSAGE_ATTACHMENT"),
            "status" to instruction(status = "200"),
            "acl" to instruction(acl = "public-read"),
            "overwrite" to instruction(overwrite = "false"),
            "signature" to instruction(signature = ""),
            "file field" to instruction(extra = mapOf("file" to "x")),
        )
        cases.forEach { (what, candidate) ->
            assertEquals(what, "invalid_form_fields", failureCode { validateUploadInstruction(candidate, "text/plain", 12L) })
        }
    }

    @Test
    fun bytesAreSentOnlyAfterValidation() = runBlocking {
        val good = FakeGateway(instruction())
        val uploader = RcAttachmentUploader(good)
        val bytes = ByteArray(12) { it.toByte() }

        val key = uploader.upload("token", "notes.txt", "Text/Plain; charset=utf-8", bytes)

        assertEquals(objectKey, key)
        assertEquals(listOf(Triple("notes.txt", "text/plain", 12L)), good.prepared)
        assertEquals(1, good.uploaded.size)
        assertEquals("notes.txt", good.uploaded.single().first)
        assertTrue(good.uploaded.single().second.contentEquals(bytes))

        val bad = FakeGateway(instruction(url = "https://files.example.com/"))
        val code = failureCode { runBlocking { RcAttachmentUploader(bad).upload("token", "notes.txt", "text/plain", bytes) } }
        assertEquals("untrusted_upload_url", code)
        assertTrue("bytes must not leave the phone", bad.uploaded.isEmpty())
    }

    @Test
    fun emptyFileIsNotUploaded() = runBlocking {
        val gateway = FakeGateway(instruction())
        val code = failureCode {
            runBlocking { RcAttachmentUploader(gateway).upload("token", "notes.txt", "text/plain", ByteArray(0)) }
        }
        assertEquals("empty_attachment", code)
        assertTrue(gateway.prepared.isEmpty())
    }
}
