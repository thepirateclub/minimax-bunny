package ru.thepirate.bunny.data

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStream

/** Отправка файлов с телефона в диалог ПК через настоящий контроллер: состояние, загрузка, повтор. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class RcChatAttachmentsTest {
    private lateinit var context: Context
    private lateinit var api: FakeRcApi
    private lateinit var owner: BunnyController
    private lateinit var uploads: FakeUploadGateway
    private lateinit var chat: RcChatController

    private val key = "mvs_main"
    private val binding = RcDeviceBinding(21L, "Workstation", "windows", online = true)

    private class FakeUploadGateway : RcAttachmentUploadGateway {
        val prepared = mutableListOf<Triple<String, String, Long>>()
        val uploaded = mutableListOf<Pair<String, ByteArray>>()
        var failWith: Exception? = null

        override suspend fun prepare(
            accessToken: String,
            name: String,
            mimeType: String,
            sizeBytes: Long,
        ): RcUploadInstruction {
            failWith?.let { throw it }
            prepared += Triple(name, mimeType, sizeBytes)
            val objectKey = "3f2504e0-4f89-11d3-9a0c-0305e82c33" + "%02d".format(prepared.size)
            return RcUploadInstruction(
                objectKey = objectKey,
                url = "https://matrix-internal.oss-us-east-1.aliyuncs.com/",
                method = "POST",
                formFields = mapOf(
                    "key" to objectKey,
                    "policy" to "policy",
                    "OSSAccessKeyId" to "access",
                    "Signature" to "signature",
                    "success_action_status" to "204",
                    "Content-Type" to mimeType,
                    "x-oss-content-type" to mimeType,
                    "x-oss-meta-mxa-size" to sizeBytes.toString(),
                    "x-oss-meta-mxa-purpose" to REMOTE_CONTROL_PURPOSE_NAME,
                    "x-oss-object-acl" to "private",
                    "x-oss-forbid-overwrite" to "true",
                ),
            )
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

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        api = FakeRcApi()
        api.bindingsHandler = { listOf(binding) }
        owner = loggedInBunnyController(context, api)
        uploads = FakeUploadGateway()
        chat = RcChatController(context.applicationContext, owner, api, RcAttachmentUploader(uploads))
        chat.conversations[key] = ConversationState(
            sessionId = key,
            historyLoaded = true,
            messages = listOf(
                chatMessage("u1", "user", "Old question", 1_000L),
                chatMessage("a1", "assistant", "Old answer", 2_000L),
            ),
        )
    }

    private fun document(name: String, mime: String, bytes: ByteArray): LocalAttachment {
        val uri = "content://test/$name"
        Shadows.shadowOf(context.contentResolver).registerInputStream(Uri.parse(uri), ByteArrayInputStream(bytes))
        return LocalAttachment(id = uri, name = name, mimeType = mime, sizeBytes = bytes.size.toLong(), uri = uri)
    }

    private fun answerFromPc() {
        api.sendStreamHandler = { flowOf(StreamEvent.TextDelta("Answer from the PC", "a2"), StreamEvent.Done) }
    }

    private fun awaitSettled(what: String, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 10_000L
        while (System.currentTimeMillis() < deadline) {
            idleMainLooper()
            if (condition()) return
            Thread.sleep(10L)
        }
        error("waiting too long: $what")
    }

    private fun state(): ConversationState = chat.conversations.getValue(key)

    @Test
    fun filesOnlySendUploadsThemAndKeepsThemOnTheQuestion() {
        val image = document("photo.png", "image/png", byteArrayOf(1, 2, 3, 4))
        val report = document("report.pdf", "application/pdf", byteArrayOf(5, 6, 7))
        answerFromPc()
        chat.addAttachment(key, image)
        chat.addAttachment(key, report)
        assertEquals(listOf(image, report), state().pendingAttachments)

        chat.sendMessage(key)
        awaitSettled("send settled") { !state().sending }

        assertEquals(1, api.sendCalls.size)
        assertEquals("", api.sendCalls.single().content)
        assertEquals(
            listOf(
                RcSendAttachment("image", "photo.png", "image/png", "3f2504e0-4f89-11d3-9a0c-0305e82c3301"),
                RcSendAttachment("file", "report.pdf", "application/pdf", "3f2504e0-4f89-11d3-9a0c-0305e82c3302"),
            ),
            api.sendCalls.single().attachments,
        )
        assertEquals(listOf("photo.png", "report.pdf"), uploads.uploaded.map { it.first })
        assertTrue(uploads.uploaded[0].second.contentEquals(byteArrayOf(1, 2, 3, 4)))
        assertTrue(uploads.uploaded[1].second.contentEquals(byteArrayOf(5, 6, 7)))
        assertTrue(state().pendingAttachments.isEmpty())
        assertFalse(state().uploadingAttachments)
        val question = state().messages.last { it.role == "user" }
        assertEquals("", question.content)
        assertEquals(listOf("photo.png", "report.pdf"), question.attachments.map { it.name })
        assertEquals(listOf(image.uri, report.uri), question.attachments.map { it.url })
        assertEquals(listOf(true, false), question.attachments.map { it.isImage })
        assertEquals(MessageOutcome.DONE, state().messages.last().outcome)
        assertNull(state().sendError)
    }

    @Test
    fun limitsOfThePcAreEnforcedBeforeSending() {
        val tooBig = LocalAttachment("content://test/big", "big.bin", "application/octet-stream", 21L * 1024 * 1024, "content://test/big")
        chat.addAttachment(key, tooBig)
        assertTrue(state().pendingAttachments.isEmpty())
        assertEquals(UiError.AttachmentTooLarge, state().attachmentError)

        val part = 18L * 1024 * 1024
        (1..3).forEach { index ->
            chat.addAttachment(
                key,
                LocalAttachment("content://test/$index", "$index.bin", "application/octet-stream", part, "content://test/$index"),
            )
        }
        assertEquals(2, state().pendingAttachments.size)
        assertEquals(UiError.AttachmentTotalTooLarge, state().attachmentError)
        assertEquals("nothing is sent on its own", 0, api.sendStreamCalls)
    }

    @Test
    fun sameDocumentIsAddedOnceAndCanBeRemoved() {
        val image = document("photo.png", "image/png", byteArrayOf(1))
        chat.addAttachment(key, image)
        chat.addAttachment(key, image)
        assertEquals(1, state().pendingAttachments.size)

        chat.removeAttachment(key, image.id)
        assertTrue(state().pendingAttachments.isEmpty())
        assertNull(state().attachmentError)
    }

    @Test
    fun failedUploadKeepsFilesOnTheQuestionAndRetrySendsThemAgain() {
        val report = document("report.pdf", "application/pdf", byteArrayOf(9, 9))
        answerFromPc()
        uploads.failWith = RcAttachmentUploadError("upload_failed")
        chat.addAttachment(key, report)

        chat.sendMessage(key)
        awaitSettled("failed send settled") { !state().sending }

        assertEquals(UiError.AttachmentUploadFailed, state().sendError)
        assertEquals(0, api.sendStreamCalls)
        assertTrue(state().pendingAttachments.isEmpty())
        val question = state().messages.last { it.role == "user" }
        assertEquals(listOf("report.pdf"), question.attachments.map { it.name })

        uploads.failWith = null
        // Поток документа открывается заново при каждой отправке, как в системе.
        Shadows.shadowOf(context.contentResolver)
            .registerInputStream(Uri.parse(report.uri), ByteArrayInputStream(byteArrayOf(9, 9)))
        chat.retry(key)
        awaitSettled("retry settled") { !state().sending }

        assertEquals(1, api.sendStreamCalls)
        assertEquals(
            listOf(RcSendAttachment("file", "report.pdf", "application/pdf", "3f2504e0-4f89-11d3-9a0c-0305e82c3301")),
            api.sendCalls.single().attachments,
        )
        assertEquals(listOf("u1", question.id), state().messages.filter { it.role == "user" }.map { it.id })
        assertNull(state().sendError)
        assertEquals(MessageOutcome.DONE, state().messages.last().outcome)
    }

    @Test
    fun busyDialogDoesNotDeliverFilesAsPlainText() {
        val report = document("report.pdf", "application/pdf", byteArrayOf(9))
        api.sendStreamHandler = { flow { throw CloudApiException(409, "local_session_busy", 0, "busy") } }
        chat.addAttachment(key, report)

        chat.sendMessage(key)
        awaitSettled("busy send settled") { !state().sending }

        assertEquals(UiError.AttachmentBusy, state().sendError)
        assertEquals(0, api.deliverRemoteCalls)
        assertEquals(1, api.sendStreamCalls)
        assertNotNull(state().failedUserText)
        assertEquals(listOf("report.pdf"), state().messages.last { it.role == "user" }.attachments.map { it.name })
    }

    @Test
    fun attachmentWithoutAddressIsReadFromTheComputerByPath() = runBlocking {
        api.fileContentHandler = { byteArrayOf(1, 2, 3) }
        val onComputer = ChatAttachment(
            "a1",
            "image-1.png",
            "image/png",
            3L,
            null,
            true,
            "C:\\Users\\me\\.minimax\\v2\\assets\\image-1.png",
        )

        val bytes = chat.attachmentBytes(onComputer)

        assertTrue(bytes!!.contentEquals(byteArrayOf(1, 2, 3)))
        assertEquals(listOf("C:\\Users\\me\\.minimax\\v2\\assets\\image-1.png"), api.fileContentCalls)
        assertNull(chat.attachmentBytes(ChatAttachment("a2", "x.png", "image/png", 1L, null, true)))
        assertEquals(1, api.fileContentCalls.size)
    }

    @Test
    fun unreadableDocumentGivesAnHonestErrorAndNothingIsUploaded() {
        val uri = "content://test/gone.bin"
        Shadows.shadowOf(context.contentResolver).registerInputStream(
            Uri.parse(uri),
            object : InputStream() {
                override fun read(): Int = throw IOException("gone")
            },
        )
        chat.addAttachment(key, LocalAttachment(uri, "gone.bin", "application/octet-stream", 10L, uri))

        chat.sendMessage(key)
        awaitSettled("unreadable send settled") { !state().sending }

        assertEquals(UiError.AttachmentUnreadable, state().sendError)
        assertTrue(uploads.prepared.isEmpty())
        assertEquals(0, api.sendStreamCalls)
    }
}
