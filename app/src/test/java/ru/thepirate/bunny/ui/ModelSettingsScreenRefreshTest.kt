package ru.thepirate.bunny.ui

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ModelSettingsScreenRefreshTest {
    private class Host : ModelSettingsHost {
        override val authState: AuthUiState get() = AuthUiState.LoggedIn
        override val pairedPcMainDialogId: String? get() = null
        override suspend fun <T> authorized(block: suspend (String) -> T): T = block("token")
        override fun mapError(e: Exception): UiError = toUiError(e)
    }

    private class Store : ModelSettingsStore {
        private val values = mutableMapOf<String, String>()
        override fun getString(key: String): String? = values[key]
        override fun putString(key: String, value: String) {
            values[key] = value
        }
        override fun clear() = values.clear()
    }

    private class Gateway : RcModelsGateway {
        override suspend fun listConsumerBindings(
            accessToken: String,
            deviceId: String,
            consumerType: String,
        ): List<RcDeviceBinding> = emptyList()

        override suspend fun listModels(
            accessToken: String,
            deviceId: String,
            bindingId: Long,
            sessionId: String?,
        ): List<CloudModel> = emptyList()

        override suspend fun selectModel(
            accessToken: String,
            deviceId: String,
            bindingId: Long,
            sessionId: String,
            model: CloudModel,
        ) = Unit
    }

    @Test
    fun openingModelScreenReloadsCatalog() {
        var cloud = listOf(CloudModel("minimax", "MiniMax-M4", "M4", false, null))
        val controller = ModelSettingsController(
            host = Host(),
            store = Store(),
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
            cloudSource = { cloud },
            rcModels = Gateway(),
            deviceId = { "phone-1" },
        )
        val first = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        first.setContent {
            ModelSettingsContent(
                settings = controller,
                loggedIn = true,
                pcMainId = null,
                target = ModelTarget.ASSISTANT,
            )
        }
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(listOf("MiniMax-M4"), controller.state.models.map { it.modelId })

        cloud = listOf(
            CloudModel("minimax", "MiniMax-M4", "M4", false, null),
            CloudModel("minimax", "MiniMax-M3", "M3", false, null),
        )
        val reopened = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        reopened.setContent {
            ModelSettingsContent(
                settings = controller,
                loggedIn = true,
                pcMainId = null,
                target = ModelTarget.ASSISTANT,
            )
        }
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(
            listOf("MiniMax-M4", "MiniMax-M3"),
            controller.state.models.map { it.modelId },
        )
    }
}
