package ru.thepirate.bunny.ui

import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import ru.thepirate.bunny.data.AuthUiState
import ru.thepirate.bunny.data.CloudModel
import ru.thepirate.bunny.data.ModelSettingsController
import ru.thepirate.bunny.data.ModelSettingsHost
import ru.thepirate.bunny.data.ModelSettingsStore
import ru.thepirate.bunny.data.ModelTarget
import ru.thepirate.bunny.data.RcDeviceBinding
import ru.thepirate.bunny.data.RcModelsGateway
import ru.thepirate.bunny.data.UiError
import ru.thepirate.bunny.data.toUiError
import ru.thepirate.bunny.ui.theme.BunnyTheme

/**
 * Поведенческие проверки списка моделей через настоящую композицию: список только с ПК,
 * группы провайдеров без бейджей Account и Computer, выбранная модель отдельным блоком.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w420dp-h1800dp-xhdpi")
class ModelSettingsGroupsBehaviorTest {
    @get:Rule
    val host = composeHostRule()

    private class FakeHost(var pcMainDialogId: String? = "mvs_main") : ModelSettingsHost {
        override val authState: AuthUiState get() = AuthUiState.LoggedIn
        override val pairedPcMainDialogId: String? get() = pcMainDialogId
        override suspend fun <T> authorized(block: suspend (String) -> T): T = block("token")
        override fun mapError(e: Exception): UiError = toUiError(e)
    }

    private class MemoryStore : ModelSettingsStore {
        val values = mutableStateMapOf<String, String>()
        override fun getString(key: String): String? = values[key]
        override fun putString(key: String, value: String) {
            values[key] = value
        }
        override fun clear() = values.clear()
    }

    private class FakeGateway(var pcModels: List<CloudModel> = emptyList()) : RcModelsGateway {
        var selectError: Exception? = null
        val selectCalls = mutableListOf<CloudModel>()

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

    private fun model(
        providerId: String,
        modelId: String,
        displayName: String = modelId,
        selected: Boolean = false,
        variant: String? = null,
        providerName: String? = null,
    ) = CloudModel(
        providerId = providerId,
        modelId = modelId,
        displayName = displayName,
        selected = selected,
        variant = variant,
        providerName = providerName,
    )

    private fun controller(
        store: MemoryStore,
        gateway: FakeGateway,
        host: FakeHost = FakeHost(),
    ): ModelSettingsController = ModelSettingsController(
        host = host,
        store = store,
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
        rcModels = gateway,
        deviceId = { "phone-1" },
    )

    private fun count(text: String): Int =
        host.compose.onAllNodesWithText(text, useUnmergedTree = true).fetchSemanticsNodes().size

    private fun top(text: String, index: Int = 0): Float {
        val nodes = host.compose.onAllNodesWithText(text, useUnmergedTree = true)
            .fetchSemanticsNodes()
            .sortedBy { it.boundsInRoot.top }
        assertTrue("нет текста \"" + text + "\" с номером " + index + ", найдено " + nodes.size, nodes.size > index)
        return nodes[index].boundsInRoot.top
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
        host.compose.waitForIdle()
        host.compose.mainClock.advanceTimeBy(300)
        host.compose.waitForIdle()
    }

    @Test
    fun modelsAreGroupedFromPcOnlyWithoutAccountOrComputerBadges() {
        val pc = listOf(
            model("minimax", "MiniMax-M4", "M4", selected = true, variant = "thinking", providerName = "MiniMax"),
            model("minimax", "DeepSeek-Flash-1214", "DeepSeek-Flash-1214", variant = "thinking", providerName = "MiniMax"),
            model("custom_provider:openrouter", "fireworks/ember-1", "Ember-1", providerName = "OpenRouter"),
            model("custom_provider:local", "local-1", "Local-1"),
        )
        val gateway = FakeGateway(pc)
        val controller = controller(MemoryStore(), gateway)
        render(controller, ModelTarget.ASSISTANT)

        assertEquals(listOf("MiniMax-M4", "DeepSeek-Flash-1214", "fireworks/ember-1", "local-1"), controller.state.models.map { it.modelId })
        assertEquals(1, count("Selected model"))
        assertEquals(1, count("MiniMax"))
        assertEquals(0, count("Account"))
        assertEquals(0, count("Computer"))
        assertEquals(1, count("OpenRouter"))
        assertEquals(1, count("custom_provider:local"))
        assertEquals(2, count("M4"))
        assertEquals(1, count("DeepSeek-Flash-1214"))
        assertEquals(1, count("Ember-1"))
        assertEquals(1, count("Local-1"))

        val selectedCaption = top("Selected model")
        val m4SelectedBlock = top("M4", 0)
        val firstGroup = top("MiniMax")
        val pcM4 = top("M4", 1)
        val pcDeepSeek = top("DeepSeek-Flash-1214")
        val openRouter = top("OpenRouter")
        val ember = top("Ember-1")
        val localProvider = top("custom_provider:local")
        val local = top("Local-1")

        assertTrue("блок выбранной модели выше списка", selectedCaption < firstGroup)
        assertTrue("выбранная модель в блоке выше списка", m4SelectedBlock < firstGroup)
        assertTrue("модель под своей группой", firstGroup < pcM4)
        assertTrue("порядок моделей внутри группы", pcM4 < pcDeepSeek)
        assertTrue("группа провайдера после MiniMax", pcDeepSeek < openRouter)
        assertTrue("модель провайдера под своей группой", openRouter < ember)
        assertTrue("провайдер без имени идёт как пришёл", ember < localProvider)
        assertTrue("модель под последней группой", localProvider < local)
    }

    @Test
    fun selectedModelBlockUpdatesAfterChoosingAnotherOnPc() {
        val store = MemoryStore()
        val pc = listOf(
            model("minimax", "MiniMax-M4", "M4", selected = true, providerName = "MiniMax"),
            model("minimax", "MiniMax-M3", "M3", providerName = "MiniMax"),
            model("minimax", "MiniMax-M2", "M2", providerName = "MiniMax"),
        )
        val gateway = FakeGateway(pc)
        val controller = controller(store, gateway)
        render(controller, ModelTarget.ASSISTANT)

        assertEquals(1, count("Selected model"))
        assertEquals(2, count("M4"))
        assertTrue(controller.state.assistant?.modelId == "MiniMax-M4")

        host.compose.onNodeWithText("M2").performClick()
        host.compose.waitForIdle()
        host.compose.mainClock.advanceTimeBy(300)
        host.compose.waitForIdle()

        assertEquals(1, gateway.selectCalls.size)
        assertEquals("MiniMax-M2", gateway.selectCalls.single().modelId)
        assertEquals("MiniMax-M2", controller.selected(ModelTarget.ASSISTANT)?.modelId)
        assertTrue(store.values["assistant_model"].orEmpty().contains("MiniMax-M2"))
        assertEquals(2, count("M2"))
        assertEquals(1, count("M4"))
        val selectedCaption = top("Selected model")
        val newBlockM2 = top("M2", 0)
        val group = top("MiniMax")
        val newListM2 = top("M2", 1)
        assertTrue("подпись блока выше модели", selectedCaption < newBlockM2)
        assertTrue("новый выбор в блоке выше списка", newBlockM2 < group)
        assertTrue("новая выбранная модель осталась в списке", group < newListM2)
    }
}
