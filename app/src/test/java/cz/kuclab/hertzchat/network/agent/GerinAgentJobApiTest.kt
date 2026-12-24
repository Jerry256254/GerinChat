package cz.kuclab.hertzchat.network.agent

import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GerinAgentJobApiTest {
    private data class CapturedRequest(
        val method: String,
        val path: String,
        val authorization: String?,
        val body: String,
    )

    private fun api(status: Int, responseBody: String, onRequest: (CapturedRequest) -> Unit = {}): GerinAgentApi {
        val interceptor = Interceptor { chain ->
            val request = chain.request()
            val buffer = Buffer()
            request.body?.writeTo(buffer)
            onRequest(
                CapturedRequest(
                    method = request.method,
                    path = request.url.encodedPath,
                    authorization = request.header("Authorization"),
                    body = buffer.readUtf8(),
                ),
            )
            Response.Builder()
                .request(request)
                .protocol(Protocol.HTTP_1_1)
                .code(status)
                .message("unit-test")
                .body(responseBody.toResponseBody("application/json".toMediaType()))
                .build()
        }
        return GerinAgentApi(
            "https://unit.test",
            OkHttpClient.Builder().addInterceptor(interceptor).build(),
        )
    }

    private val stoppedBody = """{"jobId":"job-1","conversationId":"conversation-1","messageId":"user-message-1","state":"chyba","code":"E_ZRUSENO","resultMessageId":null,"stopped":true,"terminal":true,"createdAt":"2026-12-22T21:57:47.988Z","updatedAt":"2026-12-22T21:58:00.000Z","alreadyTerminal":false}"""

    @Test
    fun `stop uses the live path bearer token and a truly empty POST body`() = runBlocking {
        lateinit var captured: CapturedRequest
        val api = api(200, stoppedBody) { captured = it }
        val snapshot = api.stopJob("access-token", "job-1")
        assertEquals("POST", captured.method)
        assertEquals("/app/api/agent/channel/v1/jobs/job-1/stop", captured.path)
        assertEquals("Bearer access-token", captured.authorization)
        assertEquals("", captured.body)
        assertTrue(snapshot.stopped)
        assertTrue(snapshot.terminal)
    }

    @Test
    fun `job reconciliation uses GET on the same job resource`() = runBlocking {
        lateinit var captured: CapturedRequest
        val activeBody = """{"jobId":"job-1","conversationId":"conversation-1","messageId":"user-message-1","state":"bezi","code":null,"resultMessageId":null,"stopped":false,"terminal":false,"createdAt":"2026-12-22T21:57:47.988Z","updatedAt":"2026-12-22T21:57:48.988Z"}"""
        val api = api(200, activeBody) { captured = it }
        val snapshot = api.job("access-token", "job-1")
        assertEquals("GET", captured.method)
        assertEquals("/app/api/agent/channel/v1/jobs/job-1", captured.path)
        assertEquals("", captured.body)
        assertTrue(snapshot.active)
    }

    @Test
    fun `stop preserves the retryable 503 contract error`() = runBlocking {
        val api = api(503, """{"error":{"code":"E_AGENT_STOP_FAILED","retryable":true}}""")
        try {
            api.stopJob("access-token", "job-1")
            throw AssertionError("accepted failed stop")
        } catch (expected: AgentApiException) {
            assertEquals(503, expected.httpStatus)
            assertEquals("E_AGENT_STOP_FAILED", expected.code)
            assertTrue(expected.retryable)
        }
    }

    @Test
    fun `unsafe job ids never reach the transport`() = runBlocking {
        var calls = 0
        val api = api(200, stoppedBody) { calls += 1 }
        try {
            api.stopJob("access-token", "../private")
            throw AssertionError("accepted unsafe job id")
        } catch (expected: IllegalArgumentException) {
            // expected
        }
        assertEquals(0, calls)
    }

    @Test
    fun `send rejects a non-idempotent HTTP 200 even with a valid body`() = runBlocking {
        val api = api(
            200,
            """{"messageId":"user-message-1","seq":57,"createdAt":"2026-12-22T21:57:47.988Z","attachments":[],"clientMessageId":"expected-id","jobId":"job-1","state":"ceka"}""",
        )
        try {
            api.sendMessage("access-token", "expected-id", "PING", emptyList())
            throw AssertionError("accepted wrong receipt status")
        } catch (expected: AgentContractException) {
            assertEquals("HTTP 200 send replay was not idempotent", expected.message)
        }
    }

    @Test
    fun `idempotent HTTP 200 replay is accepted as the original receipt`() = runBlocking {
        val body = """{"messageId":"user-message-1","seq":57,"createdAt":"2026-12-22T21:57:47.988Z","attachments":[],"clientMessageId":"expected-id","jobId":"job-1","state":"ceka","idempotent":true}"""
        val receipt = api(200, body).sendMessage("access-token", "expected-id", "PING", emptyList())
        assertEquals("user-message-1", receipt.messageId)
        assertTrue(receipt.idempotent)
    }

    @Test
    fun `send rejects every incomplete receipt before reconciliation`() = runBlocking {
        val complete = """{"messageId":"user-message-1","seq":57,"createdAt":"2026-12-22T21:57:47.988Z","attachments":[],"clientMessageId":"expected-id","jobId":"job-1","state":"ceka"}"""
        val malformed = listOf(
            complete.replace("\"seq\":57", "\"seq\":-1"),
            complete.replace("\"createdAt\":\"2026-12-22T21:57:47.988Z\",", ""),
            complete.replace("\"attachments\":[],", ""),
            complete.replace("\"clientMessageId\":\"expected-id\",", ""),
            complete.replace("\"jobId\":\"job-1\",", ""),
            complete.replace("\"state\":\"ceka\"", "\"state\":\"unknown\""),
        )
        malformed.forEach { body ->
            val api = api(202, body)
            try {
                api.sendMessage("access-token", "expected-id", "PING", emptyList())
                throw AssertionError("accepted malformed receipt: $body")
            } catch (expected: AgentContractException) {
                // expected
            }
        }
    }

    @Test
    fun `stop rejects missing or contradictory terminal flags`() = runBlocking {
        val missing = stoppedBody.replace(",\"alreadyTerminal\":false", "")
        val contradictory = stoppedBody
            .replace("\"stopped\":true", "\"stopped\":false")
            .replace("\"code\":\"E_ZRUSENO\"", "\"code\":null")
        listOf(missing, contradictory).forEach { body ->
            val api = api(200, body)
            try {
                api.stopJob("access-token", "job-1")
                throw AssertionError("accepted invalid stop flags")
            } catch (expected: AgentContractException) {
                // expected
            }
        }
    }

    @Test
    fun `send receipt cannot reconcile a different client message id`() = runBlocking {
        val api = api(
            202,
            """{"messageId":"user-message-1","seq":57,"createdAt":"2026-12-22T21:57:47.988Z","attachments":[],"clientMessageId":"different-id","jobId":"job-1","state":"ceka"}""",
        )
        try {
            api.sendMessage("access-token", "expected-id", "PING", emptyList())
            throw AssertionError("accepted mismatched clientMessageId")
        } catch (expected: AgentContractException) {
            assertEquals("Send receipt clientMessageId mismatch", expected.message)
        }
    }

    @Test
    fun `UnifiedPush registration sends an opaque HTTPS endpoint and verifies its receipt`() = runBlocking {
        lateinit var captured: CapturedRequest
        val api = api(200, """{"notifyEnabled":true,"transport":"unifiedpush"}""") { captured = it }
        val receipt = api.notifyUnifiedPush(
            "access-token",
            "rotate",
            "https://distributor.example/endpoint-id",
        )
        assertEquals("/app/api/agent/channel/v1/notify-topic", captured.path)
        assertEquals("Bearer access-token", captured.authorization)
        assertTrue(captured.body.contains("\"transport\":\"unifiedpush\""))
        assertTrue(captured.body.contains("\"action\":\"rotate\""))
        assertTrue(captured.body.contains("\"endpoint\":\"https://distributor.example/endpoint-id\""))
        assertTrue(receipt.notifyEnabled)
        assertEquals("unifiedpush", receipt.transport)
    }

    @Test
    fun `upload sends the original display name instead of the staged UUID`() = runBlocking {
        val directory = Files.createTempDirectory("gerin-agent-upload").toFile()
        try {
            val staged = File(directory, "6f1307c2-random-staged-name").apply { writeText("hello") }
            lateinit var captured: CapturedRequest
            val api = api(
                201,
                """{"attachmentId":"file-1","clientUploadId":"upload-1","filename":"note.txt","mime":"text/plain","size":5}""",
            ) { captured = it }

            val receipt = api.upload(
                "access-token",
                "upload-1",
                staged,
                "text/plain",
                "note.txt",
            )

            assertTrue(captured.body.contains("filename=\"note.txt\""))
            assertFalse(captured.body.contains("filename=\"6f1307c2-random-staged-name\""))
            assertEquals("note.txt", receipt.fileName)
            assertEquals("file-1", receipt.attachmentId)
        } finally {
            directory.deleteRecursively()
        }
    }
}
