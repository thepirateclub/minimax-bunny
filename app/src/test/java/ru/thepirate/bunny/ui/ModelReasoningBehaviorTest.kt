package ru.thepirate.bunny.ui

import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import ru.thepirate.bunny.data.AuthUiState
import ru.thepirate.bunny.data.CloudApiException
import ru.thepirate.bunny.data.CloudModel
import ru.thepirate.bunny.data.ModelSettingsController
import ru.thepirate.bunny.data.ModelSettingsHost
import ru.thepirate.bunny.data.ModelSettingsStore
import ru.thepirate.bunny.data.ModelTarget
import ru.thepirate.bunny.data.RcDeviceBinding
import ru.thepirate.bunny.data.RcModelsGateway
import ru.thepirate.bunny.data.UiError
import ru.thepirate.bunny.data.currentThinkingOn
import ru.thepirate.bunny.data.toUiError
import ru.thepirate.bunny.ui.theme.BunnyTheme

/**
 * Поведение выбора рассуждений на экране моделей: усилия, переключатель без/с рассуждениями,
 * отсутствие выбора у моделей без рассуждений и честные отказы применить выбор.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w420dp-h1400dp-xhdpi")
class ModelReasoningBehaviorTest {
    @get:Rule
    val host = composeHostRule()

    private class FakeHost : ModelSettingsHost {
        override val authState: AuthUiState get() = AuthUiState.LoggedIn
        override val pairedPcMainDialogId: String? get() = "mvs_main"
        override suspend fun <T> authorized(block: suspend (String) -> T): T = block("token")
        override fun mapError(e: Exception): UiError = toUiError(e)
    }

    private class MemoryStore : ModelSettingsStore {
        val values = mutableMapOf<String, String>()
        override fun getString(key: String): String? = values[key]
        override fun putString(key: String, value: String) {
            values[key] = value
        }
        override fun clear() = values.clear()
    }

    private class FakeGateway(var pcModels: List<CloudModel> = emptyList()) : RcModelsGateway {
        val selectCalls = mutableListOf<CloudModel>()
        var selectError: Exception? = null

        override suspend fun listConsumerBindings(
            accessToken: String,
            deviceId: String,
            consumerType: String,
        ): List<RcDeviceBinding> = listOf(RcDeviceBinding(22L, "PC", "windows", true))

        override suspend fun listModels(
            accessToken: String,
            deviceId: String,
            bindingId: Long,
            sessionId: String?,
        ): List<CloudModel> = pcModels

        override suspend fun selectModel(
            accessToken: String,
            deviceId: String,
            bindingId: Long,
            sessionId: String,
            model: CloudModel,
        ) {
            selectCalls.add(model)
            selectError?.let { throw it }
        }
    }

    private val effortModel = CloudModel(
        providerId = "minimax",
        modelId = "MiniMax-M4",
        displayName = "M4",
        selected = true,
        variant = "thinking",
        providerName = "MiniMax",
        supportedVariants = listOf("thinking", "none-thinking"),
        thinkingMode = "switchable",
        thinkingDefault = "true",
        effortOptions = listOf("low", "high"),
        defaultEffort = "low",
        thinkingEffort = "low",
    )

    private val toggleModel = CloudModel(
        providerId = "custom_provider:deepseek",
        modelId = "deepseek-r1",
        displayName = "DeepSeek R1",
        selected = false,
        variant = "thinking",
        providerName = "DeepSeek",
        supportedVariants = listOf("thinking", "none-thinking"),
        thinkingMode = "switchable",
        thinkingDefault = "true",
    )

    private val plainModel = CloudModel(
        providerId = "custom_provider:local",
        modelId = "plain-1",
        displayName = "Plain-1",
        selected = true,
        variant = null,
        providerName = "Local",
    )

    private fun controller(store: MemoryStore, gateway: FakeGateway): ModelSettingsController =
        ModelSettingsController(
            host = FakeHost(),
            store = store,
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
            rcModels = gateway,
            deviceId = { "phone-1" },
        )

    private fun count(text: String): Int =
        host.compose.onAllNodesWithText(text, useUnmergedTree = true).fetchSemanticsNodes().size

    private fun settle() {
        host.compose.waitForIdle()
        host.compose.mainClock.advanceTimeBy(300)
        host.compose.waitForIdle()
    }

    private fun render(controller: ModelSettingsController, target: ModelTarget) {
        host.compose.mainClock.autoAdvance = true
        host.compose.setContent {
            BunnyTheme {
                ModelSettingsContent(
                    settings = controller,
                    loggedIn = true,
                    pcMainId = "mvs_main",
                    target = target,
                )
            }
        }
        settle()
    }

    @Test
    fun effortModelShowsEffortChipsAndAppliesChosenEffortOnPc() {
        val store = MemoryStore()
        val gateway = FakeGateway(listOf(effortModel, plainModel.copy(selected = false)))
        val controller = controller(store, gateway)
        render(controller, ModelTarget.ASSISTANT)

        assertEquals(1, count("Reasoning"))
        assertEquals(1, count("Low"))
        assertEquals(1, count("High"))
        assertEquals(1, count("MiniMax · Low"))

        host.compose.onNodeWithText("High").performClick()
        settle()

        assertEquals(1, gateway.selectCalls.size)
        assertEquals("high", gateway.selectCalls.single().thinkingEffort)
        assertEquals("thinking", gateway.selectCalls.single().variant)
        assertEquals("high", controller.state.assistant?.thinkingEffort)
        assertEquals(1, count("MiniMax · High"))
        assertEquals(1, count("Low"))
        assertEquals(1, count("High"))
        assertNull(controller.state.selectError)
    }

    @Test
    fun toggleModelSwitchesReasoningOffOnPc() {
        val store = MemoryStore()
        val gateway = FakeGateway(listOf(toggleModel.copy(selected = true)))
        val controller = controller(store, gateway)
        render(controller, ModelTarget.ASSISTANT)

        assertEquals(1, count("Reasoning"))
        assertEquals(2, count("With reasoning"))
        assertEquals(1, count("Without reasoning"))

        host.compose.onNodeWithText("Without reasoning").performClick()
        settle()

        assertEquals(1, gateway.selectCalls.size)
        assertEquals("none-thinking", gateway.selectCalls.single().variant)
        assertEquals("none-thinking", controller.state.assistant?.variant)
        assertEquals(false, currentThinkingOn(controller.state.assistant!!))
        assertEquals(1, count("DeepSeek · Without reasoning"))
        assertEquals(2, count("With reasoning"))
        assertEquals(1, count("Without reasoning"))
    }

    @Test
    fun modelWithoutReasoningShowsNoSelector() {
        val gateway = FakeGateway(listOf(plainModel))
        val controller = controller(MemoryStore(), gateway)
        render(controller, ModelTarget.ASSISTANT)

        assertEquals(0, count("Reasoning"))
        assertEquals(0, count("With reasoning"))
        assertEquals(0, count("Without reasoning"))
        assertEquals(0, count("Low"))
        assertEquals(0, count("High"))
        assertEquals(1, count("Selected model"))
        assertEquals(2, count("Plain-1"))
    }

    @Test
    fun failedReasoningApplyShowsHonestMessageAndKeepsOldSelection() {
        val store = MemoryStore()
        val gateway = FakeGateway(listOf(effortModel)).apply {
            selectError = CloudApiException(400, "MODEL_SELECTION_REJECTED", null, "rejected")
        }
        val controller = controller(store, gateway)
        render(controller, ModelTarget.ASSISTANT)

        host.compose.onNodeWithText("High").performClick()
        settle()

        assertEquals(1, gateway.selectCalls.size)
        assertEquals("high", gateway.selectCalls.single().thinkingEffort)
        assertEquals("low", controller.state.assistant?.thinkingEffort)
        assertEquals(
            1,
            count("Could not apply the model to the current chat. The selection is unchanged."),
        )
        assertEquals(1, count("MiniMax · Low"))
        assertEquals(1, count("Low"))
        assertEquals(1, count("High"))
    }

    @Test
    fun taskModelClickShowsHonestMessageAndDoesNotChangeSelection() {
        val store = MemoryStore()
        val gateway = FakeGateway(listOf(effortModel, toggleModel))
        val controller = controller(store, gateway)
        render(controller, ModelTarget.TASK)

        assertEquals(1, count("Default model"))
        assertEquals(0, count("Reasoning"))

        host.compose.onNodeWithText("DeepSeek R1").performClick()
        settle()

        assertEquals(
            1,
            count("The task model is changed on the computer. It cannot be changed from the phone."),
        )
        assertEquals(0, gateway.selectCalls.size)
        assertNull(controller.selected(ModelTarget.TASK))
        assertEquals(1, count("Default model"))
        assertEquals(0, count("Reasoning"))
    }
}
