package ru.thepirate.bunny.data

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File

class ModelCatalogTest {
    private val accountModels = listOf(
        CloudModel("minimax", "MiniMax-M4", "M4", selected = false, variant = null),
        CloudModel("minimax", "DeepSeek-Flash", "DeepSeek-Flash-1214", selected = false, variant = null),
        CloudModel("minimax", "MiniMax-M3", "M3", selected = false, variant = null),
    )

    private val pcModels = listOf(
        CloudModel("minimax", "MiniMax-M4", "M4", selected = true, variant = "thinking"),
        CloudModel(
            providerId = "custom_provider:openrouter",
            modelId = "fireworks/ember-1",
            displayName = "Ember-1",
            selected = false,
            variant = null,
            origin = ModelOrigin.PC,
        ),
        CloudModel(
            providerId = "custom_provider:deepseek",
            modelId = "deepseek-flash",
            displayName = "DeepSeek-V4.1-Flash",
            selected = false,
            variant = "thinking",
            origin = ModelOrigin.PC,
        ),
    )

    @Test
    fun loaderMergesAccountAndPcCustomModelsWithoutDuplicates() = runBlocking {
        val loader = ModelCatalogLoader(
            cloudSource = { accountModels },
            pcSource = { pcModels },
        )
        val result = loader.load("token")
        assertTrue(result.pcLoaded)
        assertNull(result.pcError)
        assertEquals(
            listOf(
                "minimax/MiniMax-M4",
                "minimax/DeepSeek-Flash",
                "minimax/MiniMax-M3",
                "custom_provider:openrouter/fireworks/ember-1",
                "custom_provider:deepseek/deepseek-flash",
            ),
            result.models.map { it.providerId + "/" + it.modelId },
        )
        // Дубль M4 остаётся моделью аккаунта, а кастомные модели с ПК попадают в каталог.
        assertEquals(ModelOrigin.ACCOUNT, result.models.first().origin)
        assertNull(result.models.first().variant)
        val custom = result.models.first { it.modelId == "fireworks/ember-1" }
        assertEquals("Ember-1", custom.displayName)
        assertEquals(ModelOrigin.PC, custom.origin)
    }

    @Test
    fun pcCustomModelCanBeSelectedAndPreservedWhilePcUnavailable() {
        val merged = mergeModelLists(accountModels, pcModels)
        val ember = merged.first { it.modelId == "fireworks/ember-1" }
        assertEquals(ember, resolveModelSelection(ember, merged, pcAvailable = true))
        // Если ПК временно недоступен, выбранная модель ПК не подменяется моделью аккаунта.
        assertEquals(ember, resolveModelSelection(ember, accountModels, pcAvailable = false))
    }

    @Test
    fun selectionFallsBackToSelectedServerModelOrFirstModel() {
        val selectedPc = pcModels.first { it.selected }
        assertEquals(
            "minimax/MiniMax-M4",
            resolveModelSelection(null, accountModels + selectedPc, pcAvailable = true)
                ?.let { it.providerId + "/" + it.modelId },
        )
        assertEquals(
            "minimax/MiniMax-M4",
            resolveModelSelection(null, accountModels, pcAvailable = true)
                ?.let { it.providerId + "/" + it.modelId },
        )
        assertNull(resolveModelSelection(null, emptyList(), pcAvailable = false))
    }

    @Test
    fun pcSourceResolvesOnlineBindingAndLoadsPcModels() = runBlocking {
        var requestedDevice: String? = null
        var requestedBinding: Long? = null
        val source = PcModelSource(
            deviceId = { "phone-1" },
            bindings = { token, device ->
                assertEquals("token", token)
                assertEquals("phone-1", device)
                listOf(
                    RcDeviceBinding(11L, "PC", "windows", false),
                    RcDeviceBinding(22L, "PC", "windows", true),
                )
            },
            models = { token, device, bindingId ->
                assertEquals("token", token)
                requestedDevice = device
                requestedBinding = bindingId
                pcModels.filter { it.origin == ModelOrigin.PC }
            },
        )
        val loaded = source.load("token")
        assertEquals(listOf("fireworks/ember-1", "deepseek-flash"), loaded.map { it.modelId })
        assertEquals("phone-1", requestedDevice)
        assertEquals(22L, requestedBinding)
    }

    @Test
    fun pcSourceWithoutBindingReturnsEmptyList() = runBlocking {
        val source = PcModelSource(
            deviceId = { "phone-1" },
            bindings = { _, _ -> emptyList() },
            models = { _, _, _ -> error("models must not be requested without binding") },
        )
        assertTrue(source.load("token").isEmpty())
    }

    @Test
    fun pcFailureKeepsAccountModelsAndReportsPcOffline() = runBlocking {
        val offline = CloudApiException(
            status = 409,
            upstreamCode = "DEVICE_OFFLINE",
            baseCode = null,
            serverMessage = "device offline",
        )
        val loader = ModelCatalogLoader(
            cloudSource = { accountModels },
            pcSource = { throw offline },
        )
        val result = loader.load("token")
        assertEquals(accountModels, result.models)
        assertEquals(false, result.pcLoaded)
        assertNotNull(result.pcError)
        assertEquals(UiError.PcOffline, toUiError(result.pcError!!))
    }

    @Test
    fun notBoundPcReturnsOnlyAccountModelsWithoutError() = runBlocking {
        val loader = ModelCatalogLoader(
            cloudSource = { accountModels },
            pcSource = { emptyList() },
        )
        val result = loader.load("token")
        assertEquals(accountModels, result.models)
        assertTrue(result.pcLoaded)
        assertNull(result.pcError)
    }

    @Test
    fun accountFailurePropagatesSoScreenShowsError() = runBlocking {
        val error = CloudApiException(500, null, null, "server")
        val loader = ModelCatalogLoader(
            cloudSource = { throw error },
            pcSource = { pcModels },
        )
        try {
            loader.load("token")
            fail("cloud failure must propagate")
        } catch (e: CloudApiException) {
            assertEquals(500, e.status)
        }
    }

    private val moduleDir = listOf(File("."), File("app"))
        .firstOrNull { File(it, "src/main/java/ru/thepirate/bunny/data/RcApi.kt").isFile }
        ?: error("module directory not found")

    @Test
    fun productionWiringLoadsAccountAndPcModelCatalogs() {
        val cloudApi = File(moduleDir, "src/main/java/ru/thepirate/bunny/data/CloudApi.kt").readText()
        val rcApi = File(moduleDir, "src/main/java/ru/thepirate/bunny/data/RcApi.kt").readText()
        val controller = File(
            moduleDir,
            "src/main/java/ru/thepirate/bunny/data/ModelSettingsController.kt",
        ).readText()
        assertTrue(
            "CloudApi must parse account models from config",
            cloudApi.contains("parseModelList(body, ModelOrigin.ACCOUNT)"),
        )
        assertTrue(
            "RcApi must request remote-control models",
            rcApi.contains("BASE_PATH/models?client=desktop"),
        )
        assertTrue(
            "RcApi must send binding headers",
            rcApi.contains("bindingHeaders(deviceId, bindingId)"),
        )
        assertTrue(
            "RcApi must parse PC models",
            rcApi.contains("parseModelList(body, ModelOrigin.PC)"),
        )
        assertTrue(
            "ModelSettingsController must load both catalogs",
            controller.contains("ModelCatalogLoader("),
        )
        assertTrue(
            "ModelSettingsController must feed account models into the loader",
            controller.contains("cloudSource = { token -> api.listModels(token) }"),
        )
        assertTrue(
            "ModelSettingsController must feed PC models into the loader",
            controller.contains("pcSource = { token -> pcSource.load(token) }"),
        )
        assertTrue(
            "ModelSettingsController must resolve PC binding",
            controller.contains("rcApi.listConsumerBindings(token, deviceId, RcController.CONSUMER_TYPE)"),
        )
        assertTrue(
            "ModelSettingsController must request PC models",
            controller.contains("rcApi.listModels(token, deviceId, bindingId)"),
        )
    }
}
