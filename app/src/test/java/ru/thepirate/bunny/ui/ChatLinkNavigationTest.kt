package ru.thepirate.bunny.ui

import android.content.Context
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import ru.thepirate.bunny.R
import ru.thepirate.bunny.data.BunnyController
import ru.thepirate.bunny.data.ChatController
import ru.thepirate.bunny.data.ChatMessage
import ru.thepirate.bunny.data.CloudApiException
import ru.thepirate.bunny.data.CloudPage
import ru.thepirate.bunny.data.ConversationState
import ru.thepirate.bunny.data.FakeCloudApi
import ru.thepirate.bunny.data.FakeRcApi
import ru.thepirate.bunny.data.MessageOutcome
import ru.thepirate.bunny.data.RcAssignment
import ru.thepirate.bunny.data.RcCheckFailure
import ru.thepirate.bunny.data.RcCheckStore
import ru.thepirate.bunny.data.RcDeviceBinding
import ru.thepirate.bunny.data.RcPcSession
import ru.thepirate.bunny.data.RcProject
import ru.thepirate.bunny.data.RcProjectSessions
import ru.thepirate.bunny.data.RcSessionsUiState
import ru.thepirate.bunny.data.UiError
import ru.thepirate.bunny.data.cloudMessage
import ru.thepirate.bunny.data.idleMainLooper
import ru.thepirate.bunny.data.installProcessBunnyController
import ru.thepirate.bunny.data.loggedInBunnyController
import ru.thepirate.bunny.ui.theme.BunnyTheme

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w400dp-h1000dp-xhdpi")
class ChatLinkNavigationTest {
    @get:Rule
    val host = composeHostRule()

    private val targetId = "mvs_0123456789abcdef0123456789abcdef"
    private val missingId = "mvs_fedcba9876543210fedcba9876543210"
    private val binding = RcDeviceBinding(31L, "Workstation", "windows", online = true)
    private var restoreController: (() -> Unit)? = null

    @After
    fun restoreProcessController() {
        restoreController?.invoke()
        restoreController = null
    }

    private fun settle() {
        idleMainLooper()
        host.compose.waitForIdle()
        idleMainLooper()
        host.compose.waitForIdle()
    }

    private fun setupController(api: FakeRcApi): BunnyController {
        val context: Context = ApplicationProvider.getApplicationContext()
        val controller = loggedInBunnyController(context, api, FakeCloudApi())
        RcCheckStore(context).apply {
            resetForBinding(31L)
            saveFailed(31L, RcCheckFailure.Ui(UiError.Unknown))
        }
        controller.onboarding.skip()
        restoreController = installProcessBunnyController(controller)
        return controller
    }

    private fun seedCloudMessage(controller: BunnyController, content: String) {
        controller.chat.conversations[ChatController.NEW_CHAT_KEY] = ConversationState(
            historyLoaded = true,
            messages = listOf(
                ChatMessage(
                    id = "u1",
                    role = "user",
                    content = "Открой задачу",
                    timestampMs = 1_000L,
                ),
                ChatMessage(
                    id = "a1",
                    role = "assistant",
                    content = content,
                    timestampMs = 2_000L,
                    durationMs = 5_000L,
                    streaming = false,
                    outcome = MessageOutcome.DONE,
                ),
            ),
        )
    }

    private fun loadCatalog(controller: BunnyController) {
        controller.rc.loadBindings()
        idleMainLooper()
        controller.rcChat.loadSessions()
        idleMainLooper()
    }

    private fun renderApp() {
        host.compose.mainClock.autoAdvance = true
        host.compose.setContent { BunnyTheme { BunnyApp() } }
        settle()
    }

    private fun clickSubstring(fullText: String, substring: String) {
        val node = host.compose.onNodeWithText(fullText).fetchSemanticsNode()
        val results = mutableListOf<TextLayoutResult>()
        assertTrue(node.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(results))
        val layout = results.first()
        val text = layout.layoutInput.text
        val offset = text.text.indexOf(substring)
        assertTrue("substring not found: " + substring + " in " + text.text, offset >= 0)
        val box = layout.getBoundingBox(offset)
        host.compose.onNodeWithText(fullText).performTouchInput {
            click(Offset(box.left + box.width / 2f, box.top + box.height / 2f))
        }
        settle()
    }

    private fun targetSession() = RcPcSession(
        sessionId = targetId,
        title = "Target task",
        updatedAtMs = 4_000L,
        running = false,
        purpose = "bunny-assignment:root",
        assignment = RcAssignment("root", "bunny", 3_000L, "phone", 0, true),
        statusType = 0,
    )

    @Test
    fun clickingChatLinkOpensTaskChatInApp() {
        val api = FakeRcApi()
        val target = targetSession()
        api.bindingsHandler = { listOf(binding) }
        api.projectsHandler = {
            RcProjectSessions(
                sessions = listOf(target),
                assignerIds = emptyList(),
                projects = emptyList(),
                groups = listOf(
                    RcProject(
                        key = "project-1",
                        name = "Project",
                        workspaceDir = null,
                        sessionCount = 1,
                        latestActivityAtMs = 4_000L,
                        sessions = listOf(target),
                    ),
                ),
            )
        }
        api.sessionHandler = { id -> if (id == targetId) target else null }
        api.messagesHandler = { sessionId, _ ->
            if (sessionId == targetId) {
                CloudPage(
                    listOf(
                        cloudMessage("u1", "user", "Вопрос целевой задачи", 1_000L),
                        cloudMessage("a1", "assistant", "Ответ целевой задачи", 2_000L),
                    ),
                    null,
                    false,
                )
            } else {
                CloudPage(emptyList(), null, false)
            }
        }
        val controller = setupController(api)
        loadCatalog(controller)
        assertTrue(controller.rcChat.sessionsState is RcSessionsUiState.Ready)
        seedCloudMessage(controller, "Готово: [Целевая задача](#bunny/task/$targetId).")
        renderApp()

        val visible = "Готово: Целевая задача."
        host.compose.onNodeWithText(visible).assertExists()
        clickSubstring(visible, "Целевая задача")

        settle()
        assertTrue(
            "нажатие на ссылку должно запросить переписку целевого чата",
            api.messageCalls.any { it.sessionId == targetId },
        )
        host.compose.onNodeWithText("Ответ целевой задачи").assertExists()
        host.compose.onNodeWithText("Target task").assertExists()
    }

    @Test
    fun clickingMissingChatShowsHonestMessage() {
        val api = FakeRcApi()
        val other = RcPcSession("mvs_11111111111111111111111111111111", "Other", 1_000L, running = false)
        api.bindingsHandler = { listOf(binding) }
        api.projectsHandler = {
            RcProjectSessions(
                sessions = listOf(other),
                assignerIds = emptyList(),
                projects = emptyList(),
                groups = listOf(
                    RcProject("project-1", "Project", null, 1, 1_000L, sessions = listOf(other)),
                ),
            )
        }
        val controller = setupController(api)
        loadCatalog(controller)
        assertTrue(controller.rcChat.sessionsState is RcSessionsUiState.Ready)
        seedCloudMessage(controller, "Готово: [Нет такого чата](#bunny/task/$missingId).")
        renderApp()

        val visible = "Готово: Нет такого чата."
        host.compose.onNodeWithText(visible).assertExists()
        clickSubstring(visible, "Нет такого чата")

        val context: Context = ApplicationProvider.getApplicationContext()
        host.compose.onNodeWithText(context.getString(R.string.chat_link_missing_title)).assertExists()
        host.compose.onNodeWithText(context.getString(R.string.chat_link_missing_text)).assertExists()
        host.compose.onNodeWithText(visible).assertExists()
        host.compose.onNodeWithText(context.getString(R.string.chat_link_notice_close)).performClick()
        settle()
        host.compose.onNodeWithText(context.getString(R.string.chat_link_missing_title)).assertDoesNotExist()
    }

    @Test
    fun failedChatCatalogShowsHonestMessage() {
        val api = FakeRcApi()
        api.bindingsHandler = { listOf(binding) }
        api.projectsHandler = { throw CloudApiException(500, "catalog_failed", null, null) }
        val controller = setupController(api)
        loadCatalog(controller)
        assertTrue(controller.rcChat.sessionsState is RcSessionsUiState.Failed)
        seedCloudMessage(controller, "Готово: [Чат из ссылки](#bunny/task/$targetId).")
        renderApp()

        val visible = "Готово: Чат из ссылки."
        host.compose.onNodeWithText(visible).assertExists()
        clickSubstring(visible, "Чат из ссылки")

        val context: Context = ApplicationProvider.getApplicationContext()
        host.compose.onNodeWithText(context.getString(R.string.chat_link_unavailable_title)).assertExists()
        val expected = context.getString(
            R.string.chat_link_unavailable_error,
            context.getString(R.string.error_server),
        )
        host.compose.onNodeWithText(expected).assertExists()
        host.compose.onNodeWithText(visible).assertExists()
    }
}
