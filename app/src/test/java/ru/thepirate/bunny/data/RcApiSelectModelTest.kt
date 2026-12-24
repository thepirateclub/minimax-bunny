package ru.thepirate.bunny.data

import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.fail
import org.junit.Test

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
        fromPcCatalog = true,
    )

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
    fun selectModelOmitsBlankVariant() = runBlocking {
        val http = FakeHttp(RcHttpResponse(200, """{"success":true}"""))
        RcApi(http).selectModel("token", "phone-1", 22L, "mvs_main", ember.copy(variant = null))
        val body = JSONObject(http.body ?: error("body missing"))
        assertEquals(setOf("provider_id", "model_id", "session_id"), body.keys().asSequence().toSet())
        assertNull(body.opt("variant"))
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
