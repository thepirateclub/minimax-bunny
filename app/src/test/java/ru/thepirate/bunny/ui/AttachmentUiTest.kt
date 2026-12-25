package ru.thepirate.bunny.ui

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import ru.thepirate.bunny.R
import ru.thepirate.bunny.data.ChatAttachment
import ru.thepirate.bunny.data.ChatUiController
import ru.thepirate.bunny.data.ConversationState
import ru.thepirate.bunny.data.LocalAttachment
import ru.thepirate.bunny.data.UiError
import ru.thepirate.bunny.ui.theme.BunnyTheme
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

/** Вложения в переписке и поле ввода: карточки, честная заглушка, файлы на отправку. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class AttachmentUiTest : RoboComposeTest() {
    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    private class RecordingChat : ChatUiController {
        override val conversations = mutableMapOf<String, ConversationState>()
        override val supportsAttachments = true
        var sendCalls = 0
        val removed = mutableListOf<String>()
        val added = mutableListOf<LocalAttachment>()
        var computerBytes: ByteArray? = null
        val requested = mutableListOf<String>()

        override suspend fun attachmentBytes(attachment: ChatAttachment): ByteArray? {
            requested += attachment.displayName
            return computerBytes
        }

        override fun updateDraft(key: String, text: String) = Unit
        override fun ensureConversationLoaded(key: String, sessionId: String) = Unit
        override fun loadHistory(key: String, sessionId: String) = Unit
        override fun loadOlder(key: String, sessionId: String) = Unit
        override fun sendMessage(key: String, knownSessionId: String?) {
            sendCalls++
        }

        override fun retry(key: String) = Unit
        override fun stop(key: String) = Unit
        override fun repeat(key: String, assistantMessageId: String) = Unit
        override fun newChat(key: String) = Unit
        override fun addAttachment(key: String, attachment: LocalAttachment) {
            added += attachment
        }

        override fun removeAttachment(key: String, id: String) {
            removed += id
        }
    }

    private fun show(content: @Composable () -> Unit) {
        compose.setContent {
            BunnyTheme(darkTheme = false) {
                Surface(modifier = Modifier.fillMaxSize()) { content() }
            }
        }
        settle()
    }

    private fun showInput(chat: ChatUiController, state: ConversationState) {
        show {
            ChatInputBar(
                chat = chat,
                key = "c",
                sessionId = null,
                state = state,
                enabled = true,
                onNewChat = null,
                festive = false,
            )
        }
    }

    private fun phoneDocument(name: String, mime: String, size: Long) =
        LocalAttachment("content://test/$name", name, mime, size, "content://test/$name")

    @Test
    fun attachmentWithoutAddressShowsHonestReason() {
        show {
            MessageAttachments(listOf(ChatAttachment("a1", "report.pdf", "application/pdf", 2048L, null, false)))
        }

        compose.onNodeWithText("report.pdf").assertExists()
        compose.onNodeWithText(context.getString(R.string.attachment_unavailable)).assertExists()
        compose.onNodeWithText(context.getString(R.string.attachment_open)).assertDoesNotExist()
    }

    @Test
    fun fileWithAddressShowsNameSizeAndOpenAction() {
        show {
            MessageAttachments(
                listOf(
                    ChatAttachment(
                        "a2",
                        "report.pdf",
                        "application/pdf",
                        2048L,
                        "https://cdn.hailuoai.com/report.pdf",
                        false,
                    ),
                ),
            )
        }

        compose.onNodeWithText("report.pdf").assertExists()
        compose.onNodeWithText(context.getString(R.string.attachment_size_kb, 2)).assertExists()
        compose.onNodeWithText(context.getString(R.string.attachment_open)).assertExists()
    }

    @Test
    fun imageKeepsProportionsWithinLimits() {
        val wide = attachmentImageSize(1000, 500)
        assertEquals(280.dp, wide.first)
        assertEquals(140.dp, wide.second)

        val tall = attachmentImageSize(500, 1000)
        assertEquals(180.dp, tall.first)
        assertEquals(360.dp, tall.second)

        val square = attachmentImageSize(800, 800)
        assertEquals(280.dp, square.first)
        assertEquals(280.dp, square.second)

        val unknown = attachmentImageSize(0, 0)
        assertEquals(280.dp, unknown.first)
        assertEquals(360.dp, unknown.second)
    }

    private fun pngBytes(): ByteArray {
        val bitmap = Bitmap.createBitmap(40, 20, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(android.graphics.Color.RED)
        val bytes = ByteArrayOutputStream()
        assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, bytes))
        return bytes.toByteArray()
    }

    @Test
    fun sentImageIsShownFromThePhoneDocument() {
        val bytes = pngBytes()
        val uri = "content://test/photo.png"
        Shadows.shadowOf(context.contentResolver)
            .registerInputStream(Uri.parse(uri), ByteArrayInputStream(bytes))

        show {
            MessageAttachments(
                listOf(ChatAttachment(uri, "photo.png", "image/png", bytes.size.toLong(), uri, true)),
            )
        }
        compose.waitUntil(5_000L) {
            compose.onAllNodesWithContentDescription("photo.png").fetchSemanticsNodes().isNotEmpty()
        }

        compose.onNodeWithContentDescription("photo.png").assertExists()
        compose.onNodeWithText(context.getString(R.string.attachment_load_failed)).assertDoesNotExist()
    }

    @Test
    fun imageFromTheComputerIsShownAndOpensFullScreen() {
        val chat = RecordingChat()
        chat.computerBytes = pngBytes()
        val attachment = ChatAttachment(
            "a3",
            "photo.png",
            "image/png",
            10L,
            null,
            true,
            "C:\\Users\\me\\.minimax\\v2\\assets\\photo.png",
        )

        show {
            CompositionLocalProvider(LocalAttachmentSource provides chat) {
                MessageAttachments(listOf(attachment))
            }
        }
        compose.waitUntil(5_000L) {
            compose.onAllNodesWithContentDescription("photo.png").fetchSemanticsNodes().isNotEmpty()
        }

        compose.onNodeWithText(context.getString(R.string.attachment_unavailable)).assertDoesNotExist()
        compose.onNodeWithContentDescription("photo.png").performClick()
        compose.onNodeWithContentDescription(context.getString(R.string.attachment_close)).assertExists()
        assertEquals(listOf("photo.png"), chat.requested)
    }

    @Test
    fun fileFromTheComputerCanBeOpened() {
        val chat = RecordingChat()
        chat.computerBytes = byteArrayOf(1, 2, 3)
        val attachment = ChatAttachment(
            "a4",
            "report.pdf",
            "application/pdf",
            3L,
            null,
            false,
            "C:\\Users\\me\\.minimax\\v2\\assets\\report.pdf",
        )

        show {
            CompositionLocalProvider(LocalAttachmentSource provides chat) {
                MessageAttachments(listOf(attachment))
            }
        }

        compose.onNodeWithText("report.pdf").assertExists()
        compose.onNodeWithText(context.getString(R.string.attachment_open)).assertExists()
        compose.onNodeWithText(context.getString(R.string.attachment_unavailable)).assertDoesNotExist()
    }

    @Test
    fun missingFileOnTheComputerShowsHonestFailure() {
        val chat = RecordingChat()
        val attachment = ChatAttachment(
            "a5",
            "photo.png",
            "image/png",
            10L,
            null,
            true,
            "C:\\Users\\me\\.minimax\\v2\\assets\\photo.png",
        )

        show {
            CompositionLocalProvider(LocalAttachmentSource provides chat) {
                MessageAttachments(listOf(attachment))
            }
        }
        compose.waitUntil(5_000L) {
            compose.onAllNodesWithText(context.getString(R.string.attachment_load_failed))
                .fetchSemanticsNodes().isNotEmpty()
        }

        compose.onNodeWithText(context.getString(R.string.attachment_load_failed)).assertExists()
    }

    @Test
    fun attachButtonIsHiddenWhereFilesCannotBeSent() {
        showInput(FakeChatUiController(), ConversationState())

        compose.onNodeWithContentDescription(context.getString(R.string.attachment_attach)).assertDoesNotExist()
    }

    @Test
    fun attachButtonIsShownWhereFilesCanBeSent() {
        showInput(RecordingChat(), ConversationState())

        compose.onNodeWithContentDescription(context.getString(R.string.attachment_attach)).assertExists()
    }

    @Test
    fun pendingFilesAreListedAndCanBeRemoved() {
        val chat = RecordingChat()
        val file = phoneDocument("a.pdf", "application/pdf", 1024L)
        showInput(chat, ConversationState(pendingAttachments = listOf(file)))

        compose.onNodeWithText("a.pdf").assertExists()
        compose.onNodeWithText(context.getString(R.string.attachment_size_kb, 1)).assertExists()
        compose.onNodeWithContentDescription(context.getString(R.string.attachment_remove)).performClick()

        assertEquals(listOf(file.id), chat.removed)
    }

    @Test
    fun filesAloneCanBeSent() {
        val chat = RecordingChat()
        val file = phoneDocument("a.pdf", "application/pdf", 1024L)
        showInput(chat, ConversationState(pendingAttachments = listOf(file)))

        compose.onNodeWithContentDescription(context.getString(R.string.chat_send)).performClick()

        assertEquals(1, chat.sendCalls)
    }

    @Test
    fun nothingToSendKeepsSendDisabled() {
        val chat = RecordingChat()
        showInput(chat, ConversationState())

        compose.onNodeWithContentDescription(context.getString(R.string.chat_send)).performClick()

        assertEquals(0, chat.sendCalls)
    }

    @Test
    fun refusedFileShowsItsReasonInTheInput() {
        showInput(RecordingChat(), ConversationState(attachmentError = UiError.AttachmentTooLarge))

        compose.onNodeWithText(context.getString(R.string.error_attachment_too_large)).assertExists()
    }

    @Test
    fun uploadingRowExplainsTheWait() {
        show { AttachmentUploadingRow() }

        compose.onNodeWithText(context.getString(R.string.attachment_uploading)).assertExists()
    }
}
