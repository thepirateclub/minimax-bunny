package ru.thepirate.bunny.data

import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class RcApiSelectModelTest {
    private class FakeHttp(private val response: RcHttpResponse) : RcJsonHttp {
        var method: String? = null
        var url: String? = null
        var headers: Map<String, String> = emptyMap()
        var body: String? = null
        var calls = 0

        override suspend fun execute(
            method: String,
            url: String,
            headers: Map<String, String>,
            body: String?,
        ): RcHttpResponse {
            calls++
            this.method = method
            this.url = url
            this.headers = headers
            this.body = body
            return response
        }
    }

    private val ember = CloudModel(
        providerId = "custom_provider:openrouter",
        modelId = "fireworks/ember-1",
        displayName = "Ember-1",
        selected = false,
        variant = "thinking",
        origin = ModelOrigin.PC,
    )

    @Test
    fun listModelsRequestsRemoteControlModelsWithSessionIdAndParsesPcFields() = runBlocking {
        val http = FakeHttp(
            RcHttpResponse(
                200,
                """{"models":[
                  {"provider_id":"custom_provider:openrouter","model_id":"fireworks/ember-1","display_name":"Ember-1","selected":true,"variant":"thinking","provider_name":"OpenRouter","supported_variants":["thinking",""],"thinking_config":{"mode":"switchable","default_value":"true"},"effort_options":["low","high"],"default_effort":"high","thinking":{"effort":"low"}},
                  {"provider_id":"minimax","model_id":"MiniMax-M4","display_name":"M4"}
                ]}""",
            )
        )
        val models = RcApi(http).listModels("token", "phone-1", 22L, "mvs_main")
        assertEquals(1, http.calls)
        assertEquals("GET", http.method)
        assertEquals(
            "https://agent.minimax.io/minimax-cloud/api/v1/remote-control/models?client=desktop&sessionId=mvs_main",
            http.url,
        )
        assertEquals("22", http.headers["X-Binding-Id"])
        assertEquals(2, models.size)
        val first = models.first()
        assertEquals("OpenRouter", first.providerName)
        assertEquals(listOf("thinking", ""), first.supportedVariants)
        assertEquals("switchable", first.thinkingMode)
        assertEquals("true", first.thinkingDefault)
        assertEquals(listOf("low", "high"), first.effortOptions)
        assertEquals("high", first.defaultEffort)
        assertEquals("low", first.thinkingEffort)
    }

    @Test
    fun selectModelSendsPutToRemoteControlSelectWithBindingHeadersAndBody() = runBlocking {
        val http = FakeHttp(RcHttpResponse(200, """{"success":true}"""))
        RcApi(http).selectModel("token", "phone-1", 22L, "mvs_main", ember)
        assertEquals(1, http.calls)
        assertEquals("PUT", http.method)
        assertEquals(
            "https://agent.minimax.io/minimax-cloud/api/v1/remote-control/models/select?client=desktop",
            http.url,
        )
        assertEquals("22", http.headers["X-Binding-Id"])
        assertEquals("phone-1", http.headers["X-Consumer-Device-Id"])
        assertEquals("phone-1", http.headers["X-Mobile-Device-Id"])
        assertEquals("v2", http.headers["X-RC-Error-Contract"])
        assertEquals("application/json", http.headers["Content-Type"])
        assertEquals("application/json", http.headers["Accept"])
        val body = JSONObject(http.body ?: error("body missing"))
        assertEquals("custom_provider:openrouter", body.getString("provider_id"))
        assertEquals("fireworks/ember-1", body.getString("model_id"))
        assertEquals("mvs_main", body.getString("session_id"))
        assertEquals("thinking", body.getString("variant"))
        assertEquals(
            setOf("provider_id", "model_id", "session_id", "variant"),
            body.keys().asSequence().toSet(),
        )
    }

    @Test
    fun selectModelOmitsAbsentVariant() = runBlocking {
        val http = FakeHttp(RcHttpResponse(200, """{"success":true}"""))
        RcApi(http).selectModel("token", "phone-1", 22L, "mvs_main", ember.copy(variant = null))
        val body = JSONObject(http.body ?: error("body missing"))
        assertEquals(setOf("provider_id", "model_id", "session_id"), body.keys().asSequence().toSet())
        assertNull(body.opt("variant"))
        assertNull(body.opt("reasoning"))
        assertNull(body.opt("thinking"))
    }

    @Test
    fun selectModelSendsEffortForEffortChoice() = runBlocking {
        val effortModel = ember.copy(
            variant = "thinking",
            effortOptions = listOf("low", "high"),
            thinkingEffort = "high",
        )
        val http = FakeHttp(RcHttpResponse(200, """{"success":true}"""))
        RcApi(http).selectModel("token", "phone-1", 22L, "mvs_main", effortModel)
        val body = JSONObject(http.body ?: error("body missing"))
        assertEquals("thinking", body.getString("variant"))
        assertEquals("high", body.getJSONObject("thinking").getString("effort"))
        assertNull(body.opt("reasoning"))
    }

    @Test
    fun selectModelSendsReasoningForToggle() = runBlocking {
        val toggleModel = ember.copy(
            variant = "thinking",
            supportedVariants = listOf("thinking", ""),
        )
        val onHttp = FakeHttp(RcHttpResponse(200, """{"success":true}"""))
        RcApi(onHttp).selectModel("token", "phone-1", 22L, "mvs_main", toggleModel)
        val onBody = JSONObject(onHttp.body ?: error("body missing"))
        assertEquals("thinking", onBody.getString("variant"))
        assertEquals(true, onBody.getBoolean("reasoning"))

        val off = withThinking(toggleModel, on = false)
        val offHttp = FakeHttp(RcHttpResponse(200, """{"success":true}"""))
        RcApi(offHttp).selectModel("token", "phone-1", 22L, "mvs_main", off)
        val offBody = JSONObject(offHttp.body ?: error("body missing"))
        assertEquals("", offBody.getString("variant"))
        assertEquals(false, offBody.getBoolean("reasoning"))
    }

    @Test
    fun selectModelRejectsSuccessFalse() = runBlocking {
        val http = FakeHttp(
            RcHttpResponse(
                200,
                """{"success":false,"code":"MODEL_SELECTION_REJECTED","error":"rejected"}""",
            )
        )
        try {
            RcApi(http).selectModel("token", "phone-1", 22L, "mvs_main", ember)
            fail("success false must throw")
        } catch (e: CloudApiException) {
            assertEquals(400, e.status)
            assertEquals("MODEL_SELECTION_REJECTED", e.upstreamCode)
            assertEquals("rejected", e.serverMessage)
        }
    }
}
