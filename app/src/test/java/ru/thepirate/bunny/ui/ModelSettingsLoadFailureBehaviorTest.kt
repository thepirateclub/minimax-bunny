package ru.thepirate.bunny.ui

import android.app.Application
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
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
import ru.thepirate.bunny.R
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
import ru.thepirate.bunny.data.toUiError
import ru.thepirate.bunny.ui.theme.BunnyTheme

/**
 * Поведение экрана моделей, когда список с ПК не загрузился или пуст:
 * прямоугольная панель с прямым объяснением и повтором, без подмены другим списком.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w420dp-h1400dp-xhdpi")
class ModelSettingsLoadFailureBehaviorTest {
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
        var listError: Exception? = null
        var listCalls = 0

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
        ): List<CloudModel> {
            listCalls += 1
            listError?.let { throw it }
            return pcModels
        }

        override suspend fun selectModel(
            accessToken: String,
            deviceId: String,
            bindingId: Long,
            sessionId: String,
            model: CloudModel,
        ) = Unit
    }

    private fun pc(modelId: String, selected: Boolean = false) = CloudModel(
        providerId = "minimax",
        modelId = modelId,
        displayName = modelId,
        selected = selected,
        variant = "thinking",
        providerName = "MiniMax",
    )

    private fun controller(gateway: FakeGateway): ModelSettingsController = ModelSettingsController(
        host = FakeHost(),
        store = MemoryStore(),
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
        rcModels = gateway,
        deviceId = { "phone-1" },
    )

    private fun count(text: String): Int =
        host.compose.onAllNodesWithText(text, useUnmergedTree = true).fetchSemanticsNodes().size

    private fun render(controller: ModelSettingsController) {
        host.compose.mainClock.autoAdvance = true
        host.compose.setContent {
            BunnyTheme {
                ModelSettingsContent(
                    settings = controller,
                    loggedIn = true,
                    pcMainId = "mvs_main",
                    target = ModelTarget.ASSISTANT,
                )
            }
        }
        host.compose.waitForIdle()
        host.compose.mainClock.advanceTimeBy(300)
        host.compose.waitForIdle()
    }

    private fun app(): Application = ApplicationProvider.getApplicationContext()

    @Test
    fun failedLoadShowsErrorPanelWithCauseAndRetryThenLoadsPcList() {
        val gateway = FakeGateway(listOf(pc("MiniMax-M4", selected = true))).apply {
            listError = CloudApiException(409, "DEVICE_OFFLINE", null, "offline")
        }
        val controller = controller(gateway)
        render(controller)

        val expectedText = app().getString(
            R.string.models_load_failed_text,
            app().getString(R.string.error_pc_offline),
        )
        assertEquals(1, count("Could not load the model list"))
        assertEquals(1, count(expectedText))
        assertEquals(1, count("Retry"))
        assertEquals(0, count("MiniMax-M4"))
        assertEquals(0, count("Account"))
        assertEquals(0, count("Computer"))

        val root = host.compose.onRoot().fetchSemanticsNode().boundsInRoot
        val title = host.compose.onNodeWithText("Could not load the model list")
            .fetchSemanticsNode().boundsInRoot
        val body = host.compose.onNodeWithText(expectedText).fetchSemanticsNode().boundsInRoot
        assertTrue("заголовок панели не обрезан по ширине", title.width > 100f)
        assertTrue("заголовок панели внутри экрана слева", title.left >= root.left)
        assertTrue("заголовок панели внутри экрана справа", title.right <= root.right)
        assertTrue("текст ошибки внутри экрана слева", body.left >= root.left)
        assertTrue("текст ошибки внутри экрана справа", body.right <= root.right)

        gateway.listError = null
        host.compose.onNodeWithText("Retry").performClick()
        host.compose.waitForIdle()
        host.compose.mainClock.advanceTimeBy(300)
        host.compose.waitForIdle()

        assertEquals(2, gateway.listCalls)
        assertEquals(0, count("Could not load the model list"))
        assertEquals(0, count("Retry"))
        assertEquals(2, count("MiniMax-M4"))
        assertEquals(1, count("MiniMax"))
    }

    @Test
    fun emptyPcListShowsExplanationAndRetryLoadsModels() {
        val gateway = FakeGateway(emptyList())
        val controller = controller(gateway)
        render(controller)

        assertEquals(1, count("The computer sent no models"))
        assertEquals(1, count("Check the model list on the computer and refresh."))
        assertEquals(1, count("Retry"))
        assertEquals(0, count("Account"))
        assertEquals(0, count("Computer"))

        gateway.pcModels = listOf(pc("MiniMax-M4", selected = true))
        host.compose.onNodeWithText("Retry").performClick()
        host.compose.waitForIdle()
        host.compose.mainClock.advanceTimeBy(300)
        host.compose.waitForIdle()

        assertEquals(2, gateway.listCalls)
        assertEquals(0, count("The computer sent no models"))
        assertEquals(2, count("MiniMax-M4"))
    }
}
