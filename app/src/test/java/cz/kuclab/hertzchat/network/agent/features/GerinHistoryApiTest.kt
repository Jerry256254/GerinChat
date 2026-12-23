package cz.kuclab.hertzchat.network.agent.features

import cz.kuclab.hertzchat.network.agent.AgentApiException
import cz.kuclab.hertzchat.network.agent.AgentContractException
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GerinHistoryApiTest {
    private data class Captured(
        val method: String,
        val path: String,
        val query: String?,
        val authorization: String?,
    )

    private fun api(status: Int, body: String, onRequest: (Captured) -> Unit = {}): GerinHistoryApi {
        val interceptor = Interceptor { chain ->
            val request = chain.request()
            onRequest(
                Captured(
                    method = request.method,
                    path = request.url.encodedPath,
                    query = request.url.encodedQuery,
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
        return GerinHistoryApi(
            "https://unit.test",
            OkHttpClient.Builder().addInterceptor(interceptor).build(),
        )
    }

    private val historyBody =
        """{"messages":[{"messageId":"m1","role":"assistant","origin":"agent","text":"answer","createdAt":"2026-12-22T10:00:00Z","final":true,"attachments":[],"content":null,"spaces":[],"replyToOrigin":null}],"nextBefore":null,"hasMore":false,"limit":100}"""

    @Test
    fun `history uses the live GET path with limit and bearer header`() = runBlocking {
        lateinit var captured: Captured
        val page = api(200, historyBody) { captured = it }.history("access-token")
        assertEquals("GET", captured.method)
        assertEquals("/app/api/agent/channel/v1/history", captured.path)
        assertEquals("limit=100", captured.query)
        assertEquals("Bearer access-token", captured.authorization)
        assertEquals("m1", page.messages.single().messageId)
    }

    @Test
    fun `history passes an explicit limit and before cursor`() = runBlocking {
        lateinit var captured: Captured
        val body = historyBody.replace("\"limit\":100", "\"limit\":50")
        api(200, body) { captured = it }.history("access-token", limit = 50, before = "m9")
        assertEquals("limit=50&before=m9", captured.query)
    }

    @Test
    fun `invalid limit and before cursor never reach transport`() = runBlocking {
        var calls = 0
        val api = api(200, historyBody) { calls += 1 }
        for (block in listOf<suspend () -> Unit>(
            { api.history("access-token", limit = 0) },
            { api.history("access-token", limit = 201) },
            { api.history("access-token", before = "../bad") },
        )) {
            try {
                block()
                throw AssertionError("accepted invalid history request")
            } catch (expected: IllegalArgumentException) {
                // expected
            }
        }
        assertEquals(0, calls)
    }

    @Test
    fun `delete uses DELETE on the message path and validates identity`() = runBlocking {
        lateinit var captured: Captured
        val result = api(200, """{"deleted":true,"messageId":"m1","origin":"app"}""") { captured = it }
            .deleteMessage("access-token", "m1")
        assertEquals("DELETE", captured.method)
        assertEquals("/app/api/agent/channel/v1/messages/m1", captured.path)
        assertEquals("Bearer access-token", captured.authorization)
        assertEquals(true, result.deleted)
        assertEquals("app", result.origin)
    }

    @Test
    fun `delete response for a different message is rejected`() = runBlocking {
        val api = api(200, """{"deleted":true,"messageId":"m2","origin":"app"}""")
        try {
            api.deleteMessage("access-token", "m1")
            throw AssertionError("accepted mismatched delete response")
        } catch (expected: AgentContractException) {
            // expected
        }
    }

    @Test
    fun `unsafe message ids never reach transport`() = runBlocking {
        var calls = 0
        val api = api(200, """{"deleted":true,"messageId":"m1","origin":"app"}""") { calls += 1 }
        try {
            api.deleteMessage("access-token", "../private")
            throw AssertionError("accepted unsafe message id")
        } catch (expected: IllegalArgumentException) {
            // expected
        }
        assertEquals(0, calls)
    }

    @Test
    fun `busy and missing errors keep their server codes`() = runBlocking {
        val busy = api(409, """{"error":{"code":"E_MESSAGE_BUSY","retryable":false}}""")
        try {
            busy.deleteMessage("access-token", "m1")
            throw AssertionError("accepted busy delete")
        } catch (expected: AgentApiException) {
            assertEquals(409, expected.httpStatus)
            assertEquals("E_MESSAGE_BUSY", expected.code)
            assertEquals(AgentDeleteErrorAction.MESSAGE_BUSY, agentDeleteErrorAction(expected))
        }
        val missing = api(404, """{"error":{"code":"E_MESSAGE_NOT_FOUND","retryable":false}}""")
        try {
            missing.deleteMessage("access-token", "m1")
            throw AssertionError("accepted missing delete")
        } catch (expected: AgentApiException) {
            assertEquals(404, expected.httpStatus)
            assertEquals("E_MESSAGE_NOT_FOUND", expected.code)
            assertEquals(AgentDeleteErrorAction.MESSAGE_NOT_FOUND, agentDeleteErrorAction(expected))
        }
    }

    @Test
    fun `invalid before on the server surfaces E_INVALID_REQUEST`() = runBlocking {
        val api = api(400, """{"error":{"code":"E_INVALID_REQUEST","retryable":false}}""")
        try {
            api.history("access-token", before = "m1")
            throw AssertionError("accepted invalid before")
        } catch (expected: AgentApiException) {
            assertEquals(400, expected.httpStatus)
            assertEquals("E_INVALID_REQUEST", expected.code)
            assertEquals(AgentDeleteErrorAction.FAIL, agentDeleteErrorAction(expected))
        }
    }

    @Test
    fun `https is required`() {
        try {
            GerinHistoryApi("http://unit.test", OkHttpClient())
            throw AssertionError("accepted cleartext http")
        } catch (expected: IllegalArgumentException) {
            assertTrue(expected.message!!.contains("HTTPS"))
        }
    }
}
