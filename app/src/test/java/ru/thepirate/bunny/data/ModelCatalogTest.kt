package ru.thepirate.bunny.data

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class ModelCatalogTest {
    private fun pc(
        providerId: String = "minimax",
        modelId: String = "MiniMax-M4",
        displayName: String = modelId,
        selected: Boolean = false,
        variant: String? = null,
    ) = CloudModel(
        providerId = providerId,
        modelId = modelId,
        displayName = displayName,
        selected = selected,
        variant = variant,
        origin = ModelOrigin.PC,
    )

    @Test
    fun parsePcModelListReadsRealPcFieldsInResponseOrder() {
        val body = JSONObject(
            """{"models":[
              {"provider_id":"custom_provider:openrouter","model_id":"fireworks/ember-1","display_name":"Ember-1","selected":true,"variant":"thinking","enabled":true,"provider_name":"OpenRouter","supported_variants":["thinking","none-thinking"],"thinking_config":{"mode":"switchable","default_value":"true"},"effort_options":["low","high"],"default_effort":"high","thinking":{"effort":"low"}},
              {"provider_id":"custom_provider:deepseek","model_id":"deepseek-flash","display_name":"DeepSeek-V4.1-Flash","enabled":false},
              {"provider_id":"minimax","model_id":"MiniMax-M4","display_name":"M4","variant":"none-thinking"}
            ]}"""
        )
        val parsed = parsePcModelList(body)
        assertEquals(
            listOf("custom_provider:openrouter/fireworks/ember-1", "minimax/MiniMax-M4"),
            parsed.map { it.providerId + "/" + it.modelId },
        )
        val ember = parsed.first()
        assertEquals("Ember-1", ember.displayName)
        assertEquals("OpenRouter", ember.providerName)
        assertEquals("thinking", ember.variant)
        assertTrue(ember.selected)
        assertEquals(ModelOrigin.PC, ember.origin)
        assertEquals(listOf("thinking", "none-thinking"), ember.supportedVariants)
        assertEquals("switchable", ember.thinkingMode)
        assertEquals("true", ember.thinkingDefault)
        assertEquals(listOf("low", "high"), ember.effortOptions)
        assertEquals("high", ember.defaultEffort)
        assertEquals("low", ember.thinkingEffort)
        val m4 = parsed.last()
        assertEquals("none-thinking", m4.variant)
        assertNull(m4.providerName)
        assertTrue(m4.effortOptions.isEmpty())
        assertTrue(m4.supportedVariants.isEmpty())
    }

    @Test
    fun parsePcModelListReadsCamelCase() {
        val body = JSONObject(
            """{"models":[
              {"providerId":"custom_provider:openai-codex","modelId":"gpt-6.2-sol","displayName":"GPT-6.2-Sol","enabled":true,"selected":true,"providerName":"OpenAI","supportedVariants":["thinking",""],"thinkingConfig":{"mode":"forced_on","defaultValue":"true"},"effortOptions":["medium"],"defaultEffort":"medium"}
            ]}"""
        )
        val parsed = parsePcModelList(body)
        assertEquals(1, parsed.size)
        val model = parsed.single()
        assertEquals("custom_provider:openai-codex", model.providerId)
        assertEquals("gpt-6.2-sol", model.modelId)
        assertEquals("GPT-6.2-Sol", model.displayName)
        assertEquals("OpenAI", model.providerName)
        assertTrue(model.selected)
        assertEquals(listOf("thinking", ""), model.supportedVariants)
        assertEquals("forced_on", model.thinkingMode)
        assertEquals("true", model.thinkingDefault)
        assertEquals(listOf("medium"), model.effortOptions)
        assertEquals("medium", model.defaultEffort)
    }

    @Test
    fun parsePcModelListHandlesEmptyAndMissingModels() {
        assertTrue(parsePcModelList(JSONObject("{}")).isEmpty())
        assertTrue(parsePcModelList(JSONObject("""{"models":null}""")).isEmpty())
        assertTrue(parsePcModelList(JSONObject("""{"models":[]}""")).isEmpty())
        for (raw in listOf("""{"models":{}}""", """{"models":"text"}""", """{"models":42}""")) {
            try {
                parsePcModelList(JSONObject(raw))
                fail("non-array models must throw for " + raw)
            } catch (e: InvalidResponseException) {
                // expected
            }
        }
    }

    @Test
    fun parsePcModelListSkipsNonObjectsBlankIdsAndCoercesNumbers() {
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
        val parsed = parsePcModelList(body)
        assertEquals(
            listOf("p/m1", "p4/m4", "42/7"),
            parsed.map { it.providerId + "/" + it.modelId },
        )
        assertEquals("m4", parsed[1].displayName)
        assertEquals("99", parsed[2].displayName)
    }

    @Test
    fun assistantSelectionPrefersPcSelectedThenStoredMatchThenFirst() {
        val stored = pc(modelId = "MiniMax-M3", variant = "thinking")
        val selected = pc(modelId = "MiniMax-M4", selected = true)
        val list = listOf(stored, selected)
        assertEquals(selected, resolveAssistantSelection(stored, list, pcAvailable = true))
        assertEquals(stored, resolveAssistantSelection(stored, listOf(stored, pc(modelId = "MiniMax-M4")), pcAvailable = true))
        assertEquals(
            "MiniMax-M4",
            resolveAssistantSelection(null, listOf(pc(modelId = "MiniMax-M4"), selected.copy(selected = false)), pcAvailable = true)?.modelId,
        )
        assertEquals(selected, resolveAssistantSelection(null, list, pcAvailable = true))
    }

    @Test
    fun assistantSelectionWhenPcUnavailableKeepsOnlyStoredPcModel() {
        val storedPc = pc(modelId = "MiniMax-M3", variant = "thinking")
        assertEquals(storedPc, resolveAssistantSelection(storedPc, emptyList(), pcAvailable = false))
        val storedAccount = storedPc.copy(origin = ModelOrigin.ACCOUNT)
        assertNull(resolveAssistantSelection(storedAccount, emptyList(), pcAvailable = false))
        assertNull(resolveAssistantSelection(null, emptyList(), pcAvailable = false))
    }

    @Test
    fun taskSelectionHasNoFallbackToAssistantModel() {
        val storedTask = pc(modelId = "MiniMax-M3")
        val assistant = pc(modelId = "MiniMax-M4", selected = true)
        assertEquals(
            storedTask,
            resolveTaskSelection(storedTask, listOf(storedTask, assistant), pcAvailable = true),
        )
        assertNull(resolveTaskSelection(null, listOf(assistant), pcAvailable = true))
        assertEquals(assistant, resolveTaskSelection(assistant, listOf(assistant), pcAvailable = true))
        assertEquals(
            storedTask,
            resolveTaskSelection(storedTask, emptyList(), pcAvailable = false),
        )
    }

    @Test
    fun pcSelectionTakesFirstModelMarkedSelected() {
        val first = pc(modelId = "A", selected = true)
        val second = pc(modelId = "B", selected = true)
        assertEquals(first, pcSelection(listOf(pc(modelId = "C"), first, second)))
        assertNull(pcSelection(listOf(pc(modelId = "C"))))
    }

    @Test
    fun cloudChatBlocksPcModelOnly() {
        val pcModel = pc()
        assertEquals(pcModel, cloudChatBlockedModel(pcModel))
        assertNull(cloudChatBlockedModel(pcModel.copy(origin = ModelOrigin.ACCOUNT)))
        assertNull(cloudChatBlockedModel(null))
    }
}
