package ru.thepirate.bunny.data

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Выбор модели ПК идёт тем же конвейером запросов, что и рабочие вызовы Remote Control:
 * те же query-параметры, заголовки авторизации и привязки, тот же контракт ошибок.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class RcApiPipelineTest {
    private data class Call(
        val method: String,
        val url: String,
        val headers: Map<String, String>,
        val body: String?,
    )

    private class FakeHttp(private val response: RcHttpResponse) : RcJsonHttp {
        val recorded = mutableListOf<Call>()

        override suspend fun execute(
            method: String,
            url: String,
            headers: Map<String, String>,
            body: String?,
        ): RcHttpResponse {
            recorded.add(Call(method, url, headers, body))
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

    private val gatewayPrefix = "https://agent.minimax.io/minimax-cloud/api/v1/remote-control/"

    private fun query(url: String): String = url.substringAfter('?', "")

    private fun failureOf(response: RcHttpResponse, block: suspend (RcApi) -> Unit): CloudApiException {
        try {
            runBlocking { block(RcApi(FakeHttp(response))) }
        } catch (e: CloudApiException) {
            return e
        }
        throw AssertionError("запрос без ошибки")
    }

    @Test
    fun selectModelUsesSameRequestPipelineAsWorkingRemoteControlCalls() = runBlocking {
        val http = FakeHttp(
            RcHttpResponse(200, """{"success":true,"mode":"direct","turn_id":"t1","messages":[]}"""),
        )
        val api = RcApi(http)
        api.listMessages("token", "phone-1", 22L, "mvs_main", null, 20)
        api.sendRemoteMessage("token", "phone-1", 22L, "mvs_main", "Привет", "mvs_phone", "Телефон")
        api.selectModel("token", "phone-1", 22L, "mvs_main", ember)
        assertEquals(3, http.recorded.size)
        val read = http.recorded[0]
        val delivery = http.recorded[1]
        val selection = http.recorded[2]
        assertEquals("GET", read.method)
        assertEquals("POST", delivery.method)
        assertEquals("PUT", selection.method)
        for (call in listOf(read, delivery, selection)) {
            assertTrue(call.url.startsWith(gatewayPrefix))
            assertTrue(
                "client=desktop есть в query",
                query(call.url).split('&').contains("client=desktop"),
            )
            assertTrue(call.headers.getValue("x-signature").matches(Regex("[0-9a-f]{32}")))
            assertTrue(call.headers.getValue("x-timestamp").toLong() > 0L)
        }
        assertEquals("client=desktop", query(delivery.url))
        assertEquals("client=desktop", query(selection.url))
        assertEquals(delivery.headers.keys, selection.headers.keys)
        assertEquals("application/json", selection.headers["Content-Type"])
        val shared = listOf(
            "Accept",
            "Authorization",
            "token",
            "X-Binding-Id",
            "X-Consumer-Device-Id",
            "X-Mobile-Device-Id",
            "X-RC-Error-Contract",
        )
        for (name in shared) {
            assertEquals(name, delivery.headers[name], selection.headers[name])
            assertEquals(name, read.headers[name], selection.headers[name])
        }
        assertEquals("Bearer token", selection.headers["Authorization"])
        assertNotEquals(
            "подпись зависит от тела запроса",
            delivery.headers["x-signature"],
            selection.headers["x-signature"],
        )
    }

    @Test
    fun selectModelReportsGatewayErrorsLikeRemoteMessageDelivery() {
        val rejected = RcHttpResponse(
            403,
            """{"code":"DEVICE_OFFLINE","error":{"code":"DEVICE_OFFLINE","message":"offline"}}""",
        )
        val delivery = failureOf(rejected) {
            it.sendRemoteMessage("token", "phone-1", 22L, "mvs_main", "Привет", "mvs_phone", "Телефон")
        }
        val selection = failureOf(rejected) { it.selectModel("token", "phone-1", 22L, "mvs_main", ember) }
        assertEquals(403, selection.status)
        assertEquals("DEVICE_OFFLINE", selection.upstreamCode)
        assertEquals("offline", selection.serverMessage)
        assertEquals(delivery.status, selection.status)
        assertEquals(delivery.upstreamCode, selection.upstreamCode)
        assertEquals(delivery.baseCode, selection.baseCode)
        assertEquals(delivery.serverMessage, selection.serverMessage)

        val baseResp = RcHttpResponse(200, """{"base_resp":{"status_code":1004,"status_msg":"bad request"}}""")
        val deliveryBase = failureOf(baseResp) {
            it.sendRemoteMessage("token", "phone-1", 22L, "mvs_main", "Привет", "mvs_phone", "Телефон")
        }
        val selectionBase = failureOf(baseResp) {
            it.selectModel("token", "phone-1", 22L, "mvs_main", ember)
        }
        assertEquals(502, selectionBase.status)
        assertEquals(1004, selectionBase.baseCode)
        assertEquals("bad request", selectionBase.serverMessage)
        assertEquals(deliveryBase.status, selectionBase.status)
        assertEquals(deliveryBase.upstreamCode, selectionBase.upstreamCode)
        assertEquals(deliveryBase.baseCode, selectionBase.baseCode)
        assertEquals(deliveryBase.serverMessage, selectionBase.serverMessage)
    }
}
