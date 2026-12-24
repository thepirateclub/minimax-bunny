package ru.thepirate.bunny.data

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class ModelCatalogTest {
    private fun model(
        providerId: String,
        modelId: String,
        displayName: String = modelId,
        selected: Boolean = false,
        variant: String? = null,
        origin: ModelOrigin = ModelOrigin.ACCOUNT,
        fromPcCatalog: Boolean = origin == ModelOrigin.PC,
    ) = CloudModel(providerId, modelId, displayName, selected, variant, origin, fromPcCatalog)

    private val accountM4 = model("minimax", "MiniMax-M4", "M4")
    private val accountM3 = model("minimax", "MiniMax-M3", "M3")
    private val pcEmber = model(
        "custom_provider:openrouter",
        "fireworks/ember-1",
        "Ember-1",
        origin = ModelOrigin.PC,
    )

    @Test
    fun parseModelListReadsSnakeCaseAndFiltersDisabled() {
        val body = JSONObject(
            """{"models":[
              {"provider_id":"custom_provider:openrouter","model_id":"fireworks/ember-1","display_name":"Ember-1","selected":true,"variant":"thinking","enabled":true},
              {"provider_id":"custom_provider:deepseek","model_id":"deepseek-flash","display_name":"DeepSeek-V4.1-Flash","enabled":false},
              {"provider_id":"minimax","model_id":"MiniMax-M4","display_name":"M4","variant":"none-thinking"}
            ]}"""
        )
        val parsed = parseModelList(body, ModelOrigin.PC)
        assertEquals(
            listOf("custom_provider:openrouter/fireworks/ember-1", "minimax/MiniMax-M4"),
            parsed.map { it.providerId + "/" + it.modelId },
        )
        val ember = parsed.first()
        assertEquals("Ember-1", ember.displayName)
        assertEquals("thinking", ember.variant)
        assertTrue(ember.selected)
        assertEquals(ModelOrigin.PC, ember.origin)
        assertTrue(ember.fromPcCatalog)
        assertNull(parsed.last().variant)
    }

    @Test
    fun parseModelListReadsProviderNameForGrouping() {
        val body = JSONObject(
            """{"models":[
              {"provider_id":"custom_provider:openrouter","model_id":"fireworks/ember-1","display_name":"Ember-1","provider_name":"OpenRouter"},
              {"providerId":"custom_provider:deepseek","modelId":"deepseek-flash","displayName":"DeepSeek Flash","providerName":"DeepSeek"},
              {"provider_id":"minimax","model_id":"MiniMax-M4","display_name":"M4","provider_name":"   "}
            ]}"""
        )
        val parsed = parseModelList(body, ModelOrigin.PC)
        assertEquals(listOf("OpenRouter", "DeepSeek", null), parsed.map { it.providerName })
    }

    @Test
    fun mergeKeepsProviderNameWhenAccountEntryHasNone() {
        val pcWithName = accountM4.copy(
            origin = ModelOrigin.PC,
            fromPcCatalog = true,
            providerName = "MiniMax",
        )
        val merged = mergeModelLists(listOf(accountM4), listOf(pcWithName))
        assertEquals(1, merged.size)
        assertEquals("MiniMax", merged.single().providerName)
    }

    @Test
    fun parseModelListReadsCamelCaseAndKeepsOrigin() {
        val body = JSONObject(
            """{"models":[
              {"providerId":"custom_provider:openai-codex","modelId":"gpt-6.2-sol","displayName":"GPT-6.2-Sol","enabled":true,"selected":true},
              {"providerId":"custom_provider:openai-codex","modelId":"gpt-6-luna","displayName":"GPT-6-Luna","enabled":false}
            ]}"""
        )
        val parsed = parseModelList(body, ModelOrigin.ACCOUNT)
        assertEquals(1, parsed.size)
        assertEquals("custom_provider:openai-codex", parsed.single().providerId)
        assertEquals("gpt-6.2-sol", parsed.single().modelId)
        assertEquals("GPT-6.2-Sol", parsed.single().displayName)
        assertTrue(parsed.single().selected)
        assertEquals(ModelOrigin.ACCOUNT, parsed.single().origin)
        assertFalse(parsed.single().fromPcCatalog)
    }

    @Test
    fun parseModelListHandlesEmptyAndMissingModels() {
        assertTrue(parseModelList(JSONObject("{}"), ModelOrigin.PC).isEmpty())
        assertTrue(parseModelList(JSONObject("""{"models":null}"""), ModelOrigin.PC).isEmpty())
        assertTrue(parseModelList(JSONObject("""{"models":[]}"""), ModelOrigin.ACCOUNT).isEmpty())
        for (raw in listOf("""{"models":{}}""", """{"models":"text"}""", """{"models":42}""")) {
            try {
                parseModelList(JSONObject(raw), ModelOrigin.PC)
                fail("non-array models must throw for " + raw)
            } catch (e: InvalidResponseException) {
                // expected
            }
        }
    }

    @Test
    fun parseModelListSkipsNonObjectsBlankIdsAndCoercesNumbers() {
        val body = JSONObject(
            """{"models":[
              "text", 42, null, [],
              {"provider_id":"p","model_id":"m1"},
              {"provider_id":"","model_id":"m2"},
              {"provider_id":"p3"},
              {"provider_id":"p4","model_id":"m4","display_name":"   "},
              {"provider_id":42,"model_id":7,"display_name":99}
            ]}"""
        )
        val parsed = parseModelList(body, ModelOrigin.PC)
        assertEquals(
            listOf("p/m1", "p4/m4", "42/7"),
            parsed.map { it.providerId + "/" + it.modelId },
        )
        assertEquals("m4", parsed[1].displayName)
        assertEquals("99", parsed[2].displayName)
    }

    @Test
    fun mergeKeepsBothSelectionsAndSplitsDifferentVariants() {
        val accountSelectedM4 = accountM4.copy(selected = true, variant = "account")
        val pcUnselectedM4 = accountM4.copy(
            selected = false,
            variant = null,
            origin = ModelOrigin.PC,
            fromPcCatalog = true,
        )
        val split = mergeModelLists(listOf(accountSelectedM4, accountM3), listOf(pcUnselectedM4, pcEmber))
        assertEquals(
            listOf(
                "minimax/MiniMax-M4",
                "minimax/MiniMax-M3",
                "minimax/MiniMax-M4",
                "custom_provider:openrouter/fireworks/ember-1",
            ),
            split.map { it.providerId + "/" + it.modelId },
        )
        val accountOnly = split.first()
        assertEquals(ModelOrigin.ACCOUNT, accountOnly.origin)
        assertTrue(accountOnly.selected)
        assertEquals("account", accountOnly.variant)
        assertFalse(accountOnly.fromPcCatalog)
        assertEquals(pcEmber, split.last())

        val shared = mergeModelLists(
            listOf(accountM4.copy(selected = true)),
            listOf(accountM4.copy(selected = false, origin = ModelOrigin.PC, fromPcCatalog = true)),
        ).single()
        assertEquals(ModelOrigin.ACCOUNT, shared.origin)
        assertTrue("запись доступна в обоих источниках", shared.fromPcCatalog)
        assertFalse("выбор ПК не выбран", shared.selected)
        assertTrue("выбор аккаунта сохранён", shared.accountSelected)

        val pcChosen = mergeModelLists(
            listOf(accountM4.copy(selected = false)),
            listOf(accountM4.copy(selected = true, origin = ModelOrigin.PC, fromPcCatalog = true)),
        ).single()
        assertTrue("выбор ПК", pcChosen.selected)
        assertFalse("выбор аккаунта не выбран", pcChosen.accountSelected)
        assertTrue(pcChosen.fromPcCatalog)
    }

    @Test
    fun resolveAssistantSelectionUsesPcSelectedOverEarlierAccountSelected() {
        val earlierAccount = accountM4.copy(selected = true)
        val pcSelected = pcEmber.copy(selected = true)
        val merged = mergeModelLists(listOf(earlierAccount), listOf(pcSelected))
        assertTrue(merged.first().selected)
        assertFalse(merged.first().fromPcCatalog)
        assertEquals(
            pcSelected,
            resolveAssistantSelection(
                stored = earlierAccount,
                models = merged,
                pcMainActive = true,
                pcAvailable = true,
            ),
        )
    }

    @Test
    fun planModelSelectionRoutesAssistantOnPcAndRejectsPcModelInCloudChat() {
        assertEquals(
            ModelSelectionPlan.PcSession("mvs_main"),
            planModelSelection(ModelTarget.ASSISTANT, pcEmber, "mvs_main"),
        )
        assertEquals(
            ModelSelectionPlan.PcChatUnavailable,
            planModelSelection(ModelTarget.ASSISTANT, pcEmber, null),
        )
        assertEquals(
            ModelSelectionPlan.Local,
            planModelSelection(ModelTarget.ASSISTANT, accountM4, null),
        )
        assertEquals(
            ModelSelectionPlan.Local,
            planModelSelection(ModelTarget.TASK, pcEmber, "mvs_main"),
        )
    }

    @Test
    fun resolveAssistantSelectionPrefersPcSelectedAndHandlesOffline() {
        val pcSelected = pcEmber.copy(selected = true)
        assertEquals(
            pcSelected,
            resolveAssistantSelection(
                stored = accountM4,
                models = listOf(accountM4, pcSelected),
                pcMainActive = true,
                pcAvailable = true,
            ),
        )
        val storedPc = pcEmber.copy(origin = ModelOrigin.PC)
        assertEquals(
            storedPc,
            resolveAssistantSelection(
                stored = storedPc,
                models = listOf(accountM4),
                pcMainActive = true,
                pcAvailable = false,
            ),
        )
        assertEquals(
            accountM4,
            resolveAssistantSelection(
                stored = storedPc,
                models = listOf(accountM4),
                pcMainActive = false,
                pcAvailable = true,
            ),
        )
        assertEquals(
            accountM4.copy(selected = true),
            resolveAssistantSelection(
                stored = null,
                models = listOf(accountM3, accountM4.copy(selected = true)),
                pcMainActive = false,
                pcAvailable = true,
            ),
        )
    }

    @Test
    fun resolveTaskSelectionKeepsStoredPcModelWhilePcOffline() {
        assertEquals(
            pcEmber,
            resolveTaskSelection(
                stored = pcEmber,
                models = listOf(accountM4),
                fallback = accountM4,
                pcAvailable = false,
            ),
        )
        assertEquals(
            accountM4,
            resolveTaskSelection(
                stored = pcEmber,
                models = listOf(accountM4),
                fallback = accountM4,
                pcAvailable = true,
            ),
        )
    }

    @Test
    fun cloudChatBlocksOnlyPcOriginModel() {
        assertEquals(pcEmber, cloudChatBlockedModel(pcEmber))
        assertNull(cloudChatBlockedModel(accountM4))
        assertNull(cloudChatBlockedModel(null))
    }
}
