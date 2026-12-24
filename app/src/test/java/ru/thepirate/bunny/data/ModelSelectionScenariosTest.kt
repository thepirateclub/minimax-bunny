package ru.thepirate.bunny.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Сценарии выбора модели ассистента на реальном пути загрузки каталога.
 * Выбор аккаунта и выбор ПК независимы: слияние не даёт одному источнику
 * замаскировать выбор другого, а записи с разными variant остаются разными записями.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ModelSelectionScenariosTest {
    private class Host(var pcMainDialogId: String? = null) : ModelSettingsHost {
        override val authState: AuthUiState get() = AuthUiState.LoggedIn
        override val pairedPcMainDialogId: String? get() = pcMainDialogId
        override suspend fun <T> authorized(block: suspend (String) -> T): T = block("token")
        override fun mapError(e: Exception): UiError = toUiError(e)
    }

    private class Store(private val assistant: String? = null) : ModelSettingsStore {
        private val values = mutableMapOf<String, String>()
        override fun getString(key: String): String? = values[key]
        override fun putString(key: String, value: String) {
            values[key] = value
        }

        override fun clear() = values.clear()

        init {
            if (assistant != null) values["assistant_model"] = assistant
        }
    }

    private class Gateway(
        private val pcModels: List<CloudModel>,
        private val failure: Exception? = null,
    ) : RcModelsGateway {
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
            failure?.let { throw it }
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

    private fun account(modelId: String, selected: Boolean = false, variant: String? = null) =
        CloudModel("minimax", modelId, modelId, selected, variant, ModelOrigin.ACCOUNT)

    private fun pc(
        modelId: String,
        selected: Boolean = false,
        variant: String? = null,
        providerId: String = "minimax",
    ) = CloudModel(providerId, modelId, modelId, selected, variant, ModelOrigin.PC, fromPcCatalog = true)

    private fun load(
        pcMainDialogId: String?,
        account: List<CloudModel>,
        pc: List<CloudModel> = emptyList(),
        pcFailure: Exception? = null,
        storedAssistant: String? = null,
    ): ModelSettingsController = ModelSettingsController(
        host = Host(pcMainDialogId),
        store = Store(storedAssistant),
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
        cloudSource = { account },
        rcModels = Gateway(pc, pcFailure),
        deviceId = { "phone-1" },
    ).also { it.load() }

    private fun ModelSettingsController.assistantId(): String? = state.assistant?.modelId

    private fun ModelSettingsController.assistantVariant(): String? = state.assistant?.variant

    private fun ModelSettingsController.entries(modelId: String): List<CloudModel> =
        state.models.filter { it.modelId == modelId }

    /** Запись, которую каталог ПК отмечает выбранной для главного диалога. */
    private fun ModelSettingsController.pcChosen(): CloudModel? = pcSelection(state.models)

    /** Запись, которую config аккаунта отмечает выбранной. */
    private fun ModelSettingsController.accountChosen(): CloudModel? = accountSelection(state.models)

    /** Сценарий 1: главного диалога ПК нет; аккаунт [M4, M3 выбрана]; каталог ПК [M3 не выбрана]. */
    @Test
    fun cloudChatKeepsAccountSelectionAndVariantWhenPcCatalogRepeatsModel() {
        val models = load(
            pcMainDialogId = null,
            account = listOf(
                account("MiniMax-M4"),
                account("MiniMax-M3", selected = true, variant = "thinking"),
            ),
            pc = listOf(pc("MiniMax-M3")),
        )
        assertEquals("MiniMax-M3", models.assistantId())
        assertEquals("thinking", models.assistantVariant())
        assertEquals("MiniMax-M3", models.accountChosen()?.modelId)
        assertEquals("MiniMax-M3", models.accountFallbackModel()?.modelId)
        assertNull(models.pcChosen())
        assertEquals(2, models.entries("MiniMax-M3").size)
    }

    /** Сценарий 2: главный диалог ПК активен; каталог ПК [ember-1 выбрана, variant thinking]; аккаунт [M4 выбрана]. */
    @Test
    fun pcMainDialogUsesPcSelectedModelWithItsVariant() {
        val models = load(
            pcMainDialogId = "mvs_main",
            account = listOf(account("MiniMax-M4", selected = true)),
            pc = listOf(
                pc(
                    "fireworks/ember-1",
                    selected = true,
                    variant = "thinking",
                    providerId = "custom_provider:openrouter",
                ),
            ),
        )
        assertEquals("fireworks/ember-1", models.assistantId())
        assertEquals("thinking", models.assistantVariant())
        assertEquals("fireworks/ember-1", models.pcChosen()?.modelId)
    }

    /** Сценарий 3: главный диалог ПК активен; каталог ПК [M4 выбрана, ember-1]; аккаунт [M4 не выбрана]. */
    @Test
    fun pcMainDialogUsesPcSelectionOfModelSharedWithAccount() {
        val models = load(
            pcMainDialogId = "mvs_main",
            account = listOf(account("MiniMax-M4")),
            pc = listOf(
                pc("MiniMax-M4", selected = true),
                pc("fireworks/ember-1", providerId = "custom_provider:openrouter"),
            ),
        )
        assertEquals("MiniMax-M4", models.assistantId())
        assertEquals(1, models.entries("MiniMax-M4").size)
        assertEquals(ModelOrigin.ACCOUNT, models.entries("MiniMax-M4").single().origin)
        assertEquals("MiniMax-M4", models.pcChosen()?.modelId)
        assertNull("аккаунт не выбирал M4", models.accountChosen())
    }

    /** Сценарий 4: главный диалог ПК активен; каталог ПК [ember-1 thinking выбрана, ember-1 без variant]. */
    @Test
    fun pcMainDialogKeepsBothVariantsAndSelectsTheChosenOne() {
        val models = load(
            pcMainDialogId = "mvs_main",
            account = emptyList(),
            pc = listOf(
                pc(
                    "fireworks/ember-1",
                    selected = true,
                    variant = "thinking",
                    providerId = "custom_provider:openrouter",
                ),
                pc("fireworks/ember-1", providerId = "custom_provider:openrouter"),
            ),
        )
        assertEquals("fireworks/ember-1", models.assistantId())
        assertEquals("thinking", models.assistantVariant())
        assertEquals("thinking", models.pcChosen()?.variant)
        assertEquals(listOf("thinking", null), models.entries("fireworks/ember-1").map { it.variant })
    }

    /** Сценарий 5: главный диалог ПК активен; каталог ПК пуст; аккаунт [M3, M4 выбрана]. */
    @Test
    fun pcMainDialogWithEmptyPcCatalogUsesAccountSelection() {
        val models = load(
            pcMainDialogId = "mvs_main",
            account = listOf(account("MiniMax-M3"), account("MiniMax-M4", selected = true)),
            pc = emptyList(),
        )
        assertEquals("MiniMax-M4", models.assistantId())
        assertEquals("MiniMax-M4", models.accountChosen()?.modelId)
        assertNull(models.pcChosen())
        assertEquals("MiniMax-M4", models.accountFallbackModel()?.modelId)
    }

    /** Сценарий 6: главного диалога ПК нет; каталог ПК [M4 выбрана]; аккаунт [M4, M3 выбрана]. */
    @Test
    fun cloudChatIgnoresPcSelectionFlagOnModelSharedWithAccount() {
        val models = load(
            pcMainDialogId = null,
            account = listOf(account("MiniMax-M4"), account("MiniMax-M3", selected = true)),
            pc = listOf(pc("MiniMax-M4", selected = true)),
        )
        assertEquals("MiniMax-M3", models.assistantId())
        assertEquals("MiniMax-M3", models.accountChosen()?.modelId)
        assertEquals("MiniMax-M3", models.accountFallbackModel()?.modelId)
        assertEquals("MiniMax-M4", models.pcChosen()?.modelId)
        assertEquals(1, models.entries("MiniMax-M4").size)
    }

    /** Сценарий 7: каталог ПК недоступен (ошибка); аккаунт [M3 выбрана]. */
    @Test
    fun pcCatalogFailureUsesAccountSelection() {
        val models = load(
            pcMainDialogId = "mvs_main",
            account = listOf(account("MiniMax-M3", selected = true)),
            pcFailure = CloudApiException(409, "DEVICE_OFFLINE", null, "offline"),
        )
        assertEquals("MiniMax-M3", models.assistantId())
        assertNotNull(models.state.pcError)
        assertNull(models.state.error)
        assertEquals(listOf("MiniMax-M3"), models.state.models.map { it.modelId })
    }

    /** Сценарий 8: главный диалог ПК активен; в каталоге ПК нет выбранной записи; аккаунт [M4 выбрана]. */
    @Test
    fun pcMainDialogWithoutSelectedPcEntryUsesAccountSelection() {
        val models = load(
            pcMainDialogId = "mvs_main",
            account = listOf(account("MiniMax-M4", selected = true)),
            pc = listOf(pc("fireworks/ember-1", providerId = "custom_provider:openrouter")),
        )
        assertEquals("MiniMax-M4", models.assistantId())
        assertEquals("MiniMax-M4", models.accountChosen()?.modelId)
        assertNull(models.pcChosen())
        assertEquals("MiniMax-M4", models.accountFallbackModel()?.modelId)
    }

    /** Дополнение к сценарию 1: каталог ПК повторяет модель аккаунта с тем же variant. */
    @Test
    fun cloudChatKeepsAccountSelectionWhenPcRepeatsSameVariant() {
        val models = load(
            pcMainDialogId = null,
            account = listOf(
                account("MiniMax-M4"),
                account("MiniMax-M3", selected = true, variant = "thinking"),
            ),
            pc = listOf(pc("MiniMax-M3", variant = "thinking")),
        )
        assertEquals("MiniMax-M3", models.assistantId())
        assertEquals("thinking", models.assistantVariant())
        assertEquals(1, models.entries("MiniMax-M3").size)
        assertEquals("MiniMax-M3", models.accountChosen()?.modelId)
        assertNull(models.pcChosen())
        assertEquals("MiniMax-M3", models.accountFallbackModel()?.modelId)
    }

    /** Облачный чат без выбора аккаунта: выбранная на ПК модель не становится выбором аккаунта. */
    @Test
    fun cloudChatWithoutAccountSelectionIgnoresPcOnlySelection() {
        val models = load(
            pcMainDialogId = null,
            account = listOf(account("MiniMax-M4")),
            pc = listOf(
                pc(
                    "fireworks/ember-1",
                    selected = true,
                    providerId = "custom_provider:openrouter",
                ),
            ),
        )
        assertEquals("MiniMax-M4", models.assistantId())
        assertEquals("fireworks/ember-1", models.pcChosen()?.modelId)
    }

    /** Каталог ПК недоступен при активном диалоге ПК: берётся выбор аккаунта, а не первая модель. */
    @Test
    fun pcCatalogFailureWithActiveDialogUsesAccountSelectionNotFirstModel() {
        val models = load(
            pcMainDialogId = "mvs_main",
            account = listOf(account("MiniMax-M4"), account("MiniMax-M3", selected = true)),
            pcFailure = CloudApiException(409, "DEVICE_OFFLINE", null, "offline"),
        )
        assertEquals("MiniMax-M3", models.assistantId())
    }

    /** В каталоге ПК нет выбранной записи: берётся выбор аккаунта, а не первая модель аккаунта. */
    @Test
    fun pcMainDialogWithoutPcSelectionUsesAccountSelectionNotFirstModel() {
        val models = load(
            pcMainDialogId = "mvs_main",
            account = listOf(account("MiniMax-M3"), account("MiniMax-M4", selected = true)),
            pc = listOf(pc("fireworks/ember-1", providerId = "custom_provider:openrouter")),
        )
        assertEquals("MiniMax-M4", models.assistantId())
        assertNull(models.pcChosen())
    }

    /** Устоявшееся поведение: сохранённый выбор пользователя важнее флага выбора в config. */
    @Test
    fun storedAccountChoiceSurvivesReloadInCloudChat() {
        val models = load(
            pcMainDialogId = null,
            account = listOf(account("MiniMax-M4"), account("MiniMax-M3", selected = true)),
            pc = listOf(pc("MiniMax-M3")),
            storedAssistant = """{"provider_id":"minimax","model_id":"MiniMax-M4","display_name":"M4"}""",
        )
        assertEquals("MiniMax-M4", models.assistantId())
    }

    /** Сохранённая модель с variant остаётся той же записью списка, даже если в списке есть запись без variant. */
    @Test
    fun storedChoiceKeepsItsVariantWhenListHasBothVariants() {
        val models = load(
            pcMainDialogId = "mvs_main",
            account = listOf(account("MiniMax-M4")),
            pc = listOf(
                pc("fireworks/ember-1", providerId = "custom_provider:openrouter"),
                pc(
                    "fireworks/ember-1",
                    variant = "thinking",
                    providerId = "custom_provider:openrouter",
                ),
            ),
            storedAssistant = """{"provider_id":"custom_provider:openrouter","model_id":"fireworks/ember-1","display_name":"Ember-1","variant":"thinking","origin":"pc"}""",
        )
        assertEquals("fireworks/ember-1", models.assistantId())
        assertEquals("thinking", models.assistantVariant())
        assertEquals(2, models.entries("fireworks/ember-1").size)
    }

    /**
     * Реальное хранилище: те же приватные SharedPreferences приложения, что и у рабочего контроллера.
     * Запись и чтение делает сам контроллер, тест только поднимает новый контроллер на том же файле.
     */
    private class PrefsStore(private val prefs: SharedPreferences) : ModelSettingsStore {
        override fun getString(key: String): String? = prefs.getString(key, null)

        override fun putString(key: String, value: String) {
            prefs.edit().putString(key, value).apply()
        }

        override fun clear() {
            prefs.edit().clear().apply()
        }
    }

    private fun realPrefs(): SharedPreferences = RuntimeEnvironment.getApplication()
        .getSharedPreferences("bunny_models", Context.MODE_PRIVATE)
        .also { it.edit().clear().commit() }

    private fun onRealPrefs(
        prefs: SharedPreferences,
        account: List<CloudModel>,
        pcMainDialogId: String? = null,
        pc: List<CloudModel> = emptyList(),
    ): ModelSettingsController = ModelSettingsController(
        host = Host(pcMainDialogId),
        store = PrefsStore(prefs),
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
        cloudSource = { account },
        rcModels = Gateway(pc),
        deviceId = { "phone-1" },
    )

    /**
     * Выбор записи с variant переживает перезапуск: variant записан в хранилище при выборе
     * и прочитан новым контроллером. В списке есть запись той же модели без variant,
     * поэтому потеря variant при записи уводит выбор на неё.
     */
    @Test
    fun selectedVariantSurvivesReloadThroughRealStorage() {
        val prefs = realPrefs()
        val catalog = listOf(account("MiniMax-M3"), account("MiniMax-M3", variant = "thinking"))
        val first = onRealPrefs(prefs, catalog)
        first.load()
        assertEquals(listOf(null, "thinking"), first.entries("MiniMax-M3").map { it.variant })
        first.select(ModelTarget.ASSISTANT, first.entries("MiniMax-M3").first { it.variant == "thinking" })
        assertEquals("thinking", first.assistantVariant())

        val reloaded = onRealPrefs(prefs, catalog)
        assertEquals("MiniMax-M3", reloaded.assistantId())
        assertEquals("thinking", reloaded.assistantVariant())
        reloaded.load()
        assertEquals("MiniMax-M3", reloaded.assistantId())
        assertEquals("thinking", reloaded.assistantVariant())
        assertEquals(2, reloaded.entries("MiniMax-M3").size)
    }

    /**
     * Сохранённая модель задач остаётся выбранной после перезагрузки,
     * хотя каталог отмечает выбранной другую модель.
     */
    @Test
    fun storedTaskModelStaysSelectedAfterReloadWhenCatalogMarksAnother() {
        val prefs = realPrefs()
        val catalog = listOf(account("MiniMax-M4"), account("MiniMax-M3", selected = true))
        val first = onRealPrefs(prefs, catalog)
        first.load()
        first.select(ModelTarget.TASK, first.entries("MiniMax-M4").single())
        assertEquals("MiniMax-M4", first.state.task?.modelId)

        val reloaded = onRealPrefs(prefs, catalog)
        reloaded.load()
        assertEquals("MiniMax-M3", reloaded.state.models.first { it.selected }.modelId)
        assertEquals("MiniMax-M4", reloaded.state.task?.modelId)
    }
}
