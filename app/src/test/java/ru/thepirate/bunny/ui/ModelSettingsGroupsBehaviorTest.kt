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
import ru.thepirate.bunny.data.ModelOrigin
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
 * Поведенческие проверки списка моделей через настоящую композицию: группы провайдеров и
 * источников видны в заголовках, выбранная модель стоит отдельным блоком над списком.
 * Без группировки пропадают заголовки и порядок групп, без блока - подпись и отдельное место.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w420dp-h1800dp-xhdpi")
class ModelSettingsGroupsBehaviorTest {
    @get:Rule
    val host = composeHostRule()

    private class FakeHost : ModelSettingsHost {
        override val authState: AuthUiState get() = AuthUiState.LoggedIn
        override val pairedPcMainDialogId: String? get() = null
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
        ) = Unit
    }

    private fun model(
        providerId: String,
        modelId: String,
        displayName: String = modelId,
        selected: Boolean = false,
        variant: String? = null,
        origin: ModelOrigin = ModelOrigin.ACCOUNT,
        providerName: String? = null,
    ) = CloudModel(
        providerId = providerId,
        modelId = modelId,
        displayName = displayName,
        selected = selected,
        variant = variant,
        origin = origin,
        fromPcCatalog = origin == ModelOrigin.PC,
        providerName = providerName,
    )

    private fun controller(
        store: MemoryStore,
        account: List<CloudModel>,
        pc: List<CloudModel>,
    ): ModelSettingsController = ModelSettingsController(
        host = FakeHost(),
        store = store,
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
        cloudSource = { account },
        rcModels = FakeGateway(pc),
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
        controller.load()
        host.compose.mainClock.autoAdvance = true
        host.compose.setContent {
            BunnyTheme {
                ModelSettingsContent(
                    settings = controller,
                    loggedIn = true,
                    pcMainId = null,
                    target = target,
                )
            }
        }
        host.compose.waitForIdle()
        host.compose.mainClock.advanceTimeBy(300)
        host.compose.waitForIdle()
    }

    @Test
    fun modelsAreGroupedByProviderAndSourceWithOtherGroupAtTheEnd() {
        val account = listOf(
            model("minimax", "MiniMax-M4", "M4", selected = true),
            model("minimax", "DeepSeek-Flash-1214", "DeepSeek-Flash-1214"),
        )
        val pc = listOf(
            model("minimax", "MiniMax-M4", "M4", variant = "thinking", origin = ModelOrigin.PC, providerName = "MiniMax"),
            model("minimax", "DeepSeek-Flash-1214", "DeepSeek-Flash-1214", variant = "thinking", origin = ModelOrigin.PC, providerName = "MiniMax"),
            model("custom_provider:openrouter", "fireworks/ember-1", "Ember-1", origin = ModelOrigin.PC, providerName = "OpenRouter"),
            model("custom_provider:", "unknown", "Mystery", origin = ModelOrigin.PC),
        )
        render(controller(MemoryStore(), account, pc), ModelTarget.ASSISTANT)

        assertEquals(1, count("Selected model"))
        assertEquals(2, count("MiniMax"))
        assertEquals(1, count("Account"))
        assertEquals(2, count("Computer"))
        assertEquals(1, count("OpenRouter"))
        assertEquals(1, count("Other"))
        assertEquals(3, count("M4"))
        assertEquals(2, count("DeepSeek Flash 1214"))
        assertEquals(2, count("Thinking"))
        assertEquals(1, count("Ember 1"))
        assertEquals(1, count("Mystery"))

        val selectedCaption = top("Selected model")
        val m4SelectedBlock = top("M4", 0)
        val firstGroup = top("MiniMax", 0)
        val accountM4 = top("M4", 1)
        val accountDeepSeek = top("DeepSeek Flash 1214", 0)
        val secondGroup = top("MiniMax", 1)
        val pcM4 = top("M4", 2)
        val pcM4Variant = top("Thinking", 0)
        val pcDeepSeek = top("DeepSeek Flash 1214", 1)
        val pcDeepSeekVariant = top("Thinking", 1)
        val openRouter = top("OpenRouter")
        val ember = top("Ember 1")
        val other = top("Other")
        val mystery = top("Mystery")

        assertTrue("блок выбранной модели выше списка", selectedCaption < firstGroup)
        assertTrue("выбранная модель в блоке выше списка", m4SelectedBlock < firstGroup)
        assertTrue("модель аккаунта под своей группой", firstGroup < accountM4)
        assertTrue("порядок моделей внутри группы аккаунта", accountM4 < accountDeepSeek)
        assertTrue("группа ПК после группы аккаунта", accountDeepSeek < secondGroup)
        assertTrue("модель ПК под своей группой", secondGroup < pcM4)
        assertTrue("вариант подписан у записи ПК", pcM4 < pcM4Variant)
        assertTrue("порядок моделей внутри группы ПК", pcM4Variant < pcDeepSeek)
        assertTrue("вариант второй записи ПК", pcDeepSeek < pcDeepSeekVariant)
        assertTrue("группа провайдера после MiniMax", pcDeepSeekVariant < openRouter)
        assertTrue("модель провайдера под своей группой", openRouter < ember)
        assertTrue("группа без провайдера в конце", ember < other)
        assertTrue("модель без провайдера под последней группой", other < mystery)
    }

    @Test
    fun selectedModelBlockIsAboveListAndUpdatesAfterChoosingAnotherModel() {
        val store = MemoryStore()
        val account = listOf(
            model("minimax", "MiniMax-M4", "M4", selected = true),
            model("minimax", "MiniMax-M3", "M3"),
            model("minimax", "MiniMax-M2", "M2"),
        )
        val controller = controller(store, account, emptyList())
        controller.load()
        controller.select(ModelTarget.TASK, account[1])
        renderForTest(controller, ModelTarget.TASK)

        assertEquals(1, count("Selected model"))
        assertEquals(2, count("M3"))
        assertEquals(1, count("MiniMax · Account"))
        val caption = top("Selected model")
        val blockM3 = top("M3", 0)
        val group = top("MiniMax")
        val listM3 = top("M3", 1)
        assertTrue("подпись блока выше модели", caption < blockM3)
        assertTrue("выбранная модель в блоке выше списка", blockM3 < group)
        assertTrue("строка списка под заголовком группы", group < listM3)

        host.compose.onNodeWithText("M2").performClick()
        host.compose.waitForIdle()
        host.compose.mainClock.advanceTimeBy(300)
        host.compose.waitForIdle()

        assertEquals("MiniMax-M2", controller.selected(ModelTarget.TASK)?.modelId)
        assertTrue(
            "выбор сохранён в хранилище",
            store.values["task_model"].orEmpty().contains("MiniMax-M2"),
        )
        assertEquals(2, count("M2"))
        assertEquals(1, count("M3"))
        val newBlockM2 = top("M2", 0)
        val newListM2 = top("M2", 1)
        assertTrue("новый выбор в блоке выше списка", newBlockM2 < group)
        assertTrue("новая выбранная модель осталась в списке", group < newListM2)
    }

    private fun renderForTest(controller: ModelSettingsController, target: ModelTarget) {
        host.compose.mainClock.autoAdvance = true
        host.compose.setContent {
            BunnyTheme {
                ModelSettingsContent(
                    settings = controller,
                    loggedIn = true,
                    pcMainId = null,
                    target = target,
                )
            }
        }
        host.compose.waitForIdle()
        host.compose.mainClock.advanceTimeBy(300)
        host.compose.waitForIdle()
    }
}
