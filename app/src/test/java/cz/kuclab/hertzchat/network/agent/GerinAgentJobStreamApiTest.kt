package cz.kuclab.hertzchat.network.agent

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

/** Transport-level contract of GET /jobs/<jobId>/stream. */
class GerinAgentJobStreamApiTest {
    private data class CapturedRequest(
        val method: String,
        val path: String,
        val authorization: String?,
        val accept: String?,
        val readTimeoutMs: Int,
    )

    private fun api(status: Int, responseBody: String, onRequest: (CapturedRequest) -> Unit = {}): GerinAgentApi {
        val interceptor = Interceptor { chain ->
            val request = chain.request()
            onRequest(
                CapturedRequest(
                    method = request.method,
                    path = request.url.encodedPath,
                    authorization = request.header("Authorization"),
                    accept = request.header("Accept"),
                    readTimeoutMs = chain.readTimeoutMillis(),
                ),
            )
            Response.Builder()
                .request(request)
                .protocol(Protocol.HTTP_1_1)
                .code(status)
                .message("unit-test")
                .body(responseBody.toResponseBody("text/event-stream".toMediaType()))
                .build()
        }
        return GerinAgentApi("https://unit.test", OkHttpClient.Builder().addInterceptor(interceptor).build())
    }

    @Test
    fun `job stream uses the live path bearer token and SSE accept header`() = runBlocking {
        lateinit var captured: CapturedRequest
        val sseBody = ": heartbeat\nretry: 2000\n\nevent: state\ndata: {\"jobId\":\"job-1\",\"state\":\"bezi\"}\n\nevent: typing\ndata: {\"typing\":true}\n\n"
        val api = api(200, sseBody) { captured = it }
        val events = api.jobStream("access-token", "job-1").let { flow ->
            val collected = mutableListOf<AgentJobStreamEvent>()
            flow.collect { collected += it }
            collected
        }
        assertEquals("GET", captured.method)
        assertEquals("/app/api/agent/channel/v1/jobs/job-1/stream", captured.path)
        assertEquals("Bearer access-token", captured.authorization)
        assertEquals("text/event-stream", captured.accept)
        assertEquals(90_000, captured.readTimeoutMs)
        assertEquals(2, events.size)
        assertEquals(AgentJobStateEvent("job-1", "bezi"), events[0])
        assertEquals(AgentJobTypingEvent(true), events[1])
    }

    @Test
    fun `job stream surfaces a 404 for a job outside the conversation`() = runBlocking {
        val api = api(404, """{"error":{"code":"E_JOB_NOT_FOUND","retryable":false}}""")
        try {
            api.jobStream("access-token", "job-9").collect { }
            throw AssertionError("accepted 404 job stream")
        } catch (expected: AgentApiException) {
            assertEquals(404, expected.httpStatus)
            assertEquals("E_JOB_NOT_FOUND", expected.code)
        }
    }

    @Test
    fun `unsafe job ids never reach the transport`() = runBlocking {
        var calls = 0
        val api = api(200, "") { calls += 1 }
        try {
            api.jobStream("access-token", "../private").collect { }
            throw AssertionError("accepted unsafe job id")
        } catch (expected: IllegalArgumentException) {
            // expected
        }
        assertEquals(0, calls)
    }

    @Test
    fun `oversized SSE lines are rejected before parsing`() = runBlocking {
        val api = api(200, "data: ${"x".repeat(1_000_001)}\n\n")
        try {
            api.jobStream("access-token", "job-1").collect { }
            throw AssertionError("accepted an unbounded SSE line")
        } catch (expected: AgentContractException) {
            assertTrue(expected.message!!.contains("SSE line"))
        }
    }

    @Test
    fun `terminal state event closes the parsed stream content`() = runBlocking {
        val sseBody = "event: state\ndata: {\"jobId\":\"job-1\",\"state\":\"hotovo\"}\n\n"
        val events = mutableListOf<AgentJobStreamEvent>()
        api(200, sseBody).jobStream("access-token", "job-1").collect { events += it }
        assertEquals(1, events.size)
        assertTrue((events[0] as AgentJobStateEvent).terminal)
    }
}
