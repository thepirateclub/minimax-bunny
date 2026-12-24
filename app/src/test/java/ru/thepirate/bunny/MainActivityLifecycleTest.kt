package ru.thepirate.bunny

import android.content.Context
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import ru.thepirate.bunny.data.BunnyController
import ru.thepirate.bunny.data.CloudPage
import ru.thepirate.bunny.data.ConversationState
import ru.thepirate.bunny.data.FakeRcApi
import ru.thepirate.bunny.data.RcDeviceBinding
import ru.thepirate.bunny.data.RcPcSession
import ru.thepirate.bunny.data.advanceMainLooper
import ru.thepirate.bunny.data.chatMessage
import ru.thepirate.bunny.data.cloudMessage
import ru.thepirate.bunny.data.idleMainLooper
import ru.thepirate.bunny.data.installProcessBunnyController
import ru.thepirate.bunny.data.loggedInBunnyController

/**
 * Жизненный цикл MainActivity: возврат в приложение обновляет привязки и синхронизацию
 * открытого диалога, уход в фон ставит опрос на паузу. Имена методов жизненного цикла
 * не упоминаются: тест управляет Activity и смотрит на запросы к ПК.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MainActivityLifecycleTest {
    private lateinit var context: Context
    private lateinit var api: FakeRcApi
    private lateinit var owner: BunnyController
    private var restoreController: (() -> Unit)? = null
    private var activity: ActivityController<MainActivity>? = null

    private val key = "mvs_main"
    private val binding = RcDeviceBinding(21L, "Workstation", "windows", online = true)

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        // Свежая установка: экран знакомства не трогает контроллеры, тест видит только проводку Activity.
        context.getSharedPreferences("bunny_onboarding", Context.MODE_PRIVATE).edit().clear().commit()
        api = FakeRcApi()
        api.bindingsHandler = { listOf(binding) }
        api.sessionHandler = { pcMeta(running = true) }
        api.messagesHandler = { _, _ -> page("a1") }
        owner = loggedInBunnyController(context, api)
        restoreController = installProcessBunnyController(owner)
    }

    @After
    fun tearDown() {
        activity?.destroy()
        owner.rcChat.reset()
        owner.rc.reset()
        restoreController?.invoke()
    }

    private fun pcMeta(running: Boolean, updatedAtMs: Long = 5_000L) = RcPcSession(
        sessionId = key,
        title = "Main",
        updatedAtMs = updatedAtMs,
        running = running,
        isMain = true,
        statusType = if (running) 1 else 0,
        statusMessage = if (running) "running" else null,
    )

    private fun page(vararg ids: String) = CloudPage(
        ids.map { id ->
            when (id) {
                "u1" -> cloudMessage("u1", "user", "Old question", 1_000L)
                "a1" -> cloudMessage("a1", "assistant", "Old answer", 2_000L)
                else -> cloudMessage(id, "assistant", "Arrived in background", 3_000L)
            }
        },
        null,
        false,
    )

    private fun seedLoadedConversation() {
        owner.rcChat.conversations[key] = ConversationState(
            sessionId = key,
            historyLoaded = true,
            messages = listOf(
                chatMessage("u1", "user", "Old question", 1_000L),
                chatMessage("a1", "assistant", "Old answer", 2_000L),
            ),
        )
    }

    private fun openApp(): ActivityController<MainActivity> {
        // Без visible(): окно не прикрепляется, композиция BunnyApp не создаётся, и тест
        // проверяет только проводку жизненного цикла активности. Композиция держит
        // статический диспетчер главного потока, а её остановка и уничтожение оставляют
        // в нём запланированную отправку, которую Robolectric снимает между тестами.
        val controller = Robolectric.buildActivity(MainActivity::class.java).create().start().resume()
        activity = controller
        idleMainLooper()
        return controller
    }

    @Test
    fun returningToAppRefreshesBindingsAndSyncsOpenDialog() {
        seedLoadedConversation()
        val controller = openApp()
        owner.rcChat.setConversationVisible(key)
        idleMainLooper()
        val callsAtOpen = api.sessionCalls.size
        assertTrue("open dialog is synced", callsAtOpen >= 1)
        assertTrue(owner.rcChat.conversations.getValue(key).remoteRunning)

        controller.stop()
        val bindingsBeforeReturn = api.bindingCalls.size
        api.sessionHandler = { pcMeta(running = false, updatedAtMs = 7_000L) }
        api.messagesHandler = { _, _ -> page("u1", "a1", "m2") }

        controller.resume()
        idleMainLooper()

        assertTrue("return to app refreshes PC bindings", api.bindingCalls.size > bindingsBeforeReturn)
        assertEquals("return to app syncs the open dialog once", callsAtOpen + 1, api.sessionCalls.size)
        val state = owner.rcChat.conversations.getValue(key)
        assertEquals("missed message is loaded on return", "m2", state.messages.last().id)
        assertFalse(state.remoteRunning)
        assertEquals(7_000L, state.remoteUpdatedAtMs)
    }

    @Test
    fun leavingAppStopsPollingOfOpenDialog() {
        seedLoadedConversation()
        val controller = openApp()
        owner.rcChat.setConversationVisible(key)
        idleMainLooper()
        val callsAtOpen = api.sessionCalls.size
        assertTrue("open dialog is synced", callsAtOpen >= 1)

        controller.stop()
        advanceMainLooper(6)

        assertEquals("backgrounded app does not poll the open dialog", callsAtOpen, api.sessionCalls.size)
    }
}
