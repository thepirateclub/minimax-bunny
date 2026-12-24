package ru.thepirate.bunny.ui

import android.content.ComponentName
import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.saveable.SaveableStateRegistry
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Rule
import org.junit.rules.ExternalResource
import org.junit.rules.RuleChain
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows
import ru.thepirate.bunny.data.ChatUiController
import ru.thepirate.bunny.data.ConversationState

/** Test-only registration of the activity host used by the Compose test rule. */
class RegisterComponentActivityRule : ExternalResource() {
    override fun before() {
        val app = RuntimeEnvironment.getApplication()
        Shadows.shadowOf(app.packageManager)
            .addActivityIfNotPresent(ComponentName(app.packageName, ComponentActivity::class.java.name))
    }
}

@Suppress("DEPRECATION")
abstract class RoboComposeTest {
    protected val compose: ComposeContentTestRule = createComposeRule()

    @get:Rule
    val composeRules: RuleChain = RuleChain.outerRule(RegisterComponentActivityRule()).around(compose)

    protected fun settle(extraMs: Long = 400L) {
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(extraMs)
        compose.waitForIdle()
    }
}

/** In-memory chat controller: screens observe real ConversationState updates without network. */
class FakeChatUiController : ChatUiController {
    override val conversations = mutableStateMapOf<String, ConversationState>()

    override fun updateDraft(key: String, text: String) {
        val current = conversations[key] ?: ConversationState()
        conversations[key] = current.copy(draft = text)
    }

    override fun ensureConversationLoaded(key: String, sessionId: String) = Unit

    override fun loadHistory(key: String, sessionId: String) = Unit

    override fun loadOlder(key: String, sessionId: String) = Unit

    override fun sendMessage(key: String, knownSessionId: String?) = Unit

    override fun retry(key: String) = Unit

    override fun stop(key: String) = Unit

    override fun repeat(key: String, assistantMessageId: String) = Unit

    override fun newChat(key: String) {
        conversations.remove(key)
    }
}

/** Captures rememberSaveable values registered below it, without restoring anything. */
class CapturingSaveableRegistry : SaveableStateRegistry {
    private val providers = mutableMapOf<String, () -> Any?>()
    var consumeRestoredCount: Int = 0
        private set

    override fun canBeSaved(value: Any): Boolean = true

    override fun consumeRestored(key: String): Any? {
        consumeRestoredCount++
        return null
    }

    override fun registerProvider(key: String, valueProvider: () -> Any?): SaveableStateRegistry.Entry {
        providers[key] = valueProvider
        return object : SaveableStateRegistry.Entry {
            override fun unregister() {
                providers.remove(key)
            }
        }
    }

    override fun performSave(): Map<String, List<Any?>> =
        providers.mapValues { (_, provider) -> listOf(provider()) }
}
