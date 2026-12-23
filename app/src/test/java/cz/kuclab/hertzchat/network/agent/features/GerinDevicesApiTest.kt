package cz.kuclab.hertzchat.network.agent.features

import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Test

class GerinDevicesApiTest {
    private data class Captured(val method: String, val path: String, val authorization: String?)

    private fun api(status: Int, body: String, onRequest: (Captured) -> Unit = {}): GerinDevicesApi {
        val interceptor = Interceptor { chain ->
            val request = chain.request()
            onRequest(
                Captured(
                    method = request.method,
                    path = request.url.encodedPath,
                    authorization = request.header("Authorization"),
                ),
            )
            Response.Builder()
                .request(request)
                .protocol(Protocol.HTTP_1_1)
                .code(status)
                .message("unit-test")
                .body(body.toResponseBody("application/json".toMediaType()))
                .build()
        }
        return GerinDevicesApi(
            "https://unit.test",
            OkHttpClient.Builder().addInterceptor(interceptor).build(),
        )
    }

    private val listBody = """{"links":[{"linkId":"lnk_one","deviceName":"Pixel","appVersion":"0.46.18","scopes":["gerin.agent.read"],"createdAt":"2026-12-22T21:57:47.988Z","lastSeenAt":"2026-12-22T21:58:47.988Z","revokedAt":null,"current":true}]}"""

    @Test
    fun `list uses the live GET path and bearer header`() = runBlocking {
        lateinit var captured: Captured
        val result = api(200, listBody) { captured = it }.list("access-token")
        assertEquals("GET", captured.method)
        assertEquals("/app/api/agent/channel/v1/links", captured.path)
        assertEquals("Bearer access-token", captured.authorization)
        assertEquals("lnk_one", result.single().linkId)
    }

    @Test
    fun `revoke uses DELETE and validates the confirmation`() = runBlocking {
        lateinit var captured: Captured
        val result = api(
            200,
            """{"revoked":true,"linkId":"lnk_one","alreadyRevoked":false}""",
        ) { captured = it }.revoke("access-token", "lnk_one")
        assertEquals("DELETE", captured.method)
        assertEquals("/app/api/agent/channel/v1/links/lnk_one", captured.path)
        assertEquals("Bearer access-token", captured.authorization)
        assertEquals(false, result.alreadyRevoked)
    }

    @Test
    fun `unsafe ids never reach transport`() = runBlocking {
        var calls = 0
        val api = api(200, listBody) { calls += 1 }
        try {
            api.revoke("access-token", "../private")
            throw AssertionError("accepted unsafe link id")
        } catch (expected: IllegalArgumentException) {
            // expected
        }
        assertEquals(0, calls)
    }
}
