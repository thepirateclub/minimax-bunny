package ru.thepirate.bunny.ui

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.onNodeWithText
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import ru.thepirate.bunny.R
import ru.thepirate.bunny.data.BunnyController
import ru.thepirate.bunny.data.ChatMessage
import ru.thepirate.bunny.data.CloudPage
import ru.thepirate.bunny.data.ConversationState
import ru.thepirate.bunny.data.FakeCloudApi
import ru.thepirate.bunny.data.FakeRcApi
import ru.thepirate.bunny.data.RcAssignment
import ru.thepirate.bunny.data.RcDeviceBinding
import ru.thepirate.bunny.data.RcPcSession
import ru.thepirate.bunny.data.RcProject
import ru.thepirate.bunny.data.RcProjectSessions
import ru.thepirate.bunny.data.RcSessionsUiState
import ru.thepirate.bunny.data.advanceMainLooper
import ru.thepirate.bunny.data.chatMessage
import ru.thepirate.bunny.data.cloudMessage
import ru.thepirate.bunny.data.idleMainLooper
import ru.thepirate.bunny.data.loggedInBunnyController
import ru.thepirate.bunny.ui.theme.BunnyTheme

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SyncScreensBehaviorTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private val key = "mvs_main"
    private val binding = RcDeviceBinding(31L, "Workstation", "windows", online = true)

    private fun activity(): ComponentActivity =
        Robolectric.buildActivity(ComponentActivity::class.java).setup().get()

    private fun settle(activity: ComponentActivity) {
        idleMainLooper()
        compose.waitForIdle()
        activityRuleIdle()
    }

    private fun activityRuleIdle() {
        idleMainLooper()
    }

    private fun catalog(vararg sessions: RcPcSession, projectName: String = "Project Alpha"): RcProjectSessions {
        val group = RcProject(
            key = "project-1",
            name = projectName,
            workspaceDir = null,
            sessionCount = sessions.size,
            latestActivityAtMs = System.currentTimeMillis(),
            sessions = sessions.toList(),
        )
        return RcProjectSessions(
            sessions = sessions.toList(),
            assignerIds = emptyList(),
            projects = emptyList(),
            groups = listOf(group),
        )
    }

    private fun seedSyncedConversation(controller: BunnyController, remoteRunning: Boolean) {
        controller.rcChat.conversations[key] = ConversationState(
            sessionId = key,
            historyLoaded = true,
            remoteRunning = remoteRunning,
            messages = listOf(
                chatMessage("u1", "user", "Question", 1_000L),
                chatMessage("a1", "assistant", "Answer", 2_000L),
            ),
        )
    }

    @Test
    fun conversationScreenShowsRemoteWaitWhenDialogRunsOnPc() {
        val context: Context = RuntimeEnvironment.getApplication()
        val api = FakeRcApi()
        val controller = loggedInBunnyController(context, api, FakeCloudApi())
        seedSyncedConversation(controller, remoteRunning = true)
        api.bindingsHandler = { listOf(binding) }
        api.sessionHandler = {
            RcPcSession(key, "Main", 4_000L, running = true, isMain = true, statusType = 1)
        }
        api.messagesHandler = { _, _ ->
            ru.thepirate.bunny.data.CloudPage(
                listOf(
                    cloudMessage("u1", "user", "Question", 1_000L),
                    cloudMessage("a1", "assistant", "Answer", 2_000L),
                ),
                null,
                false,
            )
        }

        val activity = activity()
        activity.setContent {
            BunnyTheme {
                ConversationScreen(
                    chat = controller.rcChat,
                    loggedIn = true,
                    chatKey = key,
                    sessionId = key,
                    onNewChat = null,
                    onSessionExpired = {},
                )
            }
        }
        settle(activity)

        compose.onNodeWithText(activity.getString(R.string.chat_wait_waiting)).assertExists()
        assertTrue("screen opens conversation for sync", api.sessionCalls.contains(key))
    }

    @Test
    fun conversationScreenHidesRemoteWaitWhenDialogIsIdle() {
        val context: Context = RuntimeEnvironment.getApplication()
        val api = FakeRcApi()
        val controller = loggedInBunnyController(context, api, FakeCloudApi())
        seedSyncedConversation(controller, remoteRunning = false)
        api.bindingsHandler = { listOf(binding) }
        api.sessionHandler = {
            RcPcSession(key, "Main", 4_000L, running = false, isMain = true, statusType = 0)
        }
        api.messagesHandler = { _, _ ->
            ru.thepirate.bunny.data.CloudPage(
                listOf(
                    cloudMessage("u1", "user", "Question", 1_000L),
                    cloudMessage("a1", "assistant", "Answer", 2_000L),
                ),
                null,
                false,
            )
        }

        val activity = activity()
        activity.setContent {
            BunnyTheme {
                ConversationScreen(
                    chat = controller.rcChat,
                    loggedIn = true,
                    chatKey = key,
                    sessionId = key,
                    onNewChat = null,
                    onSessionExpired = {},
                )
            }
        }
        settle(activity)

        compose.onNodeWithText(activity.getString(R.string.chat_wait_waiting)).assertDoesNotExist()
    }

    @Test
    fun conversationScreenStopsSyncWhenClosed() {
        val context: Context = RuntimeEnvironment.getApplication()
        val api = FakeRcApi()
        val controller = loggedInBunnyController(context, api, FakeCloudApi())
        seedSyncedConversation(controller, remoteRunning = true)
        api.bindingsHandler = { listOf(binding) }
        api.sessionHandler = {
            RcPcSession(key, "Main", 4_000L, running = true, isMain = true, statusType = 1)
        }
        api.messagesHandler = { _, _ ->
            CloudPage(
                listOf(
                    cloudMessage("u1", "user", "Question", 1_000L),
                    cloudMessage("a1", "assistant", "Answer", 2_000L),
                ),
                null,
                false,
            )
        }
        val visible = mutableStateOf(true)
        val activity = activity()
        activity.setContent {
            BunnyTheme {
                if (visible.value) {
                    ConversationScreen(
                        chat = controller.rcChat,
                        loggedIn = true,
                        chatKey = key,
                        sessionId = key,
                        onNewChat = null,
                        onSessionExpired = {},
                    )
                }
            }
        }
        settle(activity)
        val callsWhileOpen = api.sessionCalls.size
        assertTrue("open screen syncs conversation", callsWhileOpen > 0)

        visible.value = false
        settle(activity)
        advanceMainLooper(6)
        settle(activity)

        assertEquals("closed screen stops polling", callsWhileOpen, api.sessionCalls.size)
    }

    @Test
    fun conversationScreenLoadsMissingHistoryOnEnter() {
        val context: Context = RuntimeEnvironment.getApplication()
        val api = FakeRcApi()
        val controller = loggedInBunnyController(context, api, FakeCloudApi())
        api.bindingsHandler = { listOf(binding) }
        val never = CompletableDeferred<ru.thepirate.bunny.data.RcPcSession?>()
        api.sessionHandler = { never.await() }
        api.messagesHandler = { _, _ ->
            CloudPage(
                listOf(
                    cloudMessage("u1", "user", "Question", 1_000L),
                    cloudMessage("a1", "assistant", "Answer", 2_000L),
                ),
                null,
                false,
            )
        }

        val activity = activity()
        activity.setContent {
            BunnyTheme {
                ConversationScreen(
                    chat = controller.rcChat,
                    loggedIn = true,
                    chatKey = key,
                    sessionId = key,
                    onNewChat = null,
                    onSessionExpired = {},
                )
            }
        }
        settle(activity)

        assertTrue("screen requests missing history through controller", api.messageCalls.any { it.sessionId == key })
        val state = controller.rcChat.conversations[key]
        assertTrue("loaded history is shown", state?.historyLoaded == true)
        assertEquals(listOf("u1", "a1"), state?.messages?.map { it.id })
    }

    @Test
    fun conversationScreenRefreshesMissingAnswerWhenVisible() {
        val context: Context = RuntimeEnvironment.getApplication()
        val api = FakeRcApi()
        val controller = loggedInBunnyController(context, api, FakeCloudApi())
        controller.rcChat.conversations[key] = ConversationState(
            sessionId = key,
            historyLoaded = true,
            messages = listOf(
                chatMessage("u1", "user", "Question", 1_000L),
                chatMessage("a1", "assistant", "Completed answer", 2_000L),
            ),
        )
        api.bindingsHandler = { listOf(binding) }
        val never = CompletableDeferred<ru.thepirate.bunny.data.RcPcSession?>()
        api.sessionHandler = { never.await() }
        api.messagesHandler = { _, _ ->
            CloudPage(
                listOf(
                    cloudMessage("u1", "user", "Question", 1_000L),
                    cloudMessage("a1", "assistant", "Late answer", 2_000L),
                ),
                null,
                false,
            )
        }

        val activity = activity()
        activity.setContent {
            BunnyTheme {
                ConversationScreen(
                    chat = controller.rcChat,
                    loggedIn = true,
                    chatKey = key,
                    sessionId = key,
                    onNewChat = null,
                    onSessionExpired = {},
                )
            }
        }
        settle(activity)
        assertTrue("no refresh while latest answer is complete", api.messageCalls.isEmpty())

        controller.rcChat.conversations[key] = ConversationState(
            sessionId = key,
            historyLoaded = true,
            messages = listOf(
                chatMessage("u1", "user", "Question", 1_000L),
                ChatMessage("a1", "assistant", "", timestampMs = 2_000L),
            ),
        )
        settle(activity)
        advanceMainLooper(3)
        settle(activity)

        val answer = controller.rcChat.conversations.getValue(key).messages.last()
        assertEquals("Late answer", answer.content)
        assertTrue(api.messageCalls.any { it.sessionId == key })
    }

    @Test
    fun chatScreenRefreshesPcStateOnEnter() {
        val context: Context = RuntimeEnvironment.getApplication()
        val api = FakeRcApi()
        val controller = loggedInBunnyController(context, api, FakeCloudApi())
        api.bindingsHandler = { listOf(binding) }
        api.projectsHandler = {
            catalog(
                RcPcSession("session-1", "First title", 1_000L, running = false),
            )
        }
        controller.rcChat.loadSessions()
        idleMainLooper()
        val ready = controller.rcChat.sessionsState as RcSessionsUiState.Ready
        assertEquals("First title", ready.sessions.single().title)
        val bindingCallsBefore = api.bindingCalls.size
        val projectCallsBefore = api.projectCalls.size

        api.projectsHandler = {
            catalog(
                RcPcSession("session-1", "Refreshed title", 2_000L, running = false),
            )
        }
        val activity = activity()
        activity.setContent {
            BunnyTheme { ChatScreen(controller = controller) }
        }
        settle(activity)

        assertTrue("main chat entry refreshes PC bindings", api.bindingCalls.size > bindingCallsBefore)
        assertEquals(listOf(binding), controller.rc.state.bindings)
        assertTrue("main chat entry refreshes loaded PC catalog", api.projectCalls.size > projectCallsBefore)
        val refreshed = controller.rcChat.sessionsState as RcSessionsUiState.Ready
        assertEquals("Refreshed title", refreshed.sessions.single().title)
    }

    @Test
    fun projectsScreenLoadsBindingsAndSessionsOnEnter() {
        val context: Context = RuntimeEnvironment.getApplication()
        val api = FakeRcApi()
        val controller = loggedInBunnyController(context, api, FakeCloudApi())
        api.bindingsHandler = { listOf(binding) }
        api.projectsHandler = {
            catalog(
                RcPcSession("session-1", "Project chat", 1_000L, running = false),
                projectName = "Project Alpha",
            )
        }

        val activity = activity()
        activity.setContent {
            BunnyTheme {
                ProjectsScreen(
                    controller = controller,
                    onOpenSession = {},
                    onOpenRemoteControl = {},
                    onSessionExpired = {},
                    searchOpen = false,
                )
            }
        }
        settle(activity)

        assertEquals(listOf(binding), controller.rc.state.bindings)
        assertTrue("projects screen loaded PC catalog", controller.rcChat.sessionsState is RcSessionsUiState.Ready)
        val ready = controller.rcChat.sessionsState as RcSessionsUiState.Ready
        assertEquals(listOf("session-1"), ready.sessions.map { it.sessionId })
        compose.onNodeWithText("Project Alpha").assertExists()
    }

    @Test
    fun workbenchScreenLoadsBindingsAndSessionsOnEnter() {
        val context: Context = RuntimeEnvironment.getApplication()
        val api = FakeRcApi()
        val controller = loggedInBunnyController(context, api, FakeCloudApi())
        api.bindingsHandler = { listOf(binding) }
        api.projectsHandler = {
            catalog(
                RcPcSession(
                    sessionId = "task-1",
                    title = "Generated task",
                    updatedAtMs = 1_000L,
                    running = false,
                    purpose = "local-task:demo",
                    assignment = RcAssignment(
                        assignerSessionId = "mvs_main",
                        assignerAgentName = "bunny",
                        assignedAtMs = 1_000L,
                        via = null,
                        depth = 1,
                        reportBack = null,
                    ),
                ),
            )
        }

        val activity = activity()
        activity.setContent {
            BunnyTheme {
                WorkbenchScreen(
                    controller = controller,
                    onOpenTask = {},
                    onOpenRemoteControl = {},
                    onSessionExpired = {},
                )
            }
        }
        settle(activity)

        assertEquals(listOf(binding), controller.rc.state.bindings)
        assertTrue("history screen loaded PC catalog", controller.rcChat.sessionsState is RcSessionsUiState.Ready)
        compose.onNodeWithText("Generated task").assertExists()
    }
}
