package cz.kuclab.hertzchat.network.agent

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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Structured composer tools: validation, JSON, idempotent send bodies, errors. */
class GerinAgentToolsTest {

    // ---------- validation (fail-closed) ----------

    @Test
    fun `space and miniapp accept 1 to 80 char nonblank control-free names with optional id`() {
        assertTrue(isValidAgentTool(AgentTool("space", "A")))
        assertTrue(isValidAgentTool(AgentTool("space", "My Space 2", id = "space-1")))
        assertTrue(isValidAgentTool(AgentTool("miniapp", "x".repeat(80))))
        assertTrue(isValidAgentTool(AgentTool("miniapp", "Calendar", id = "a.b:c-d_e")))
        assertFalse(isValidAgentTool(AgentTool("space", "")))
        assertFalse(isValidAgentTool(AgentTool("space", "   ")))
        assertFalse(isValidAgentTool(AgentTool("space", "x".repeat(81))))
        assertFalse(isValidAgentTool(AgentTool("space", "bad\u0001name")))
        assertFalse(isValidAgentTool(AgentTool("space", "bad\nname")))
    }

    @Test
    fun `legacy miniapps remain decodable but are rejected for every new outgoing selection`() {
        val legacy = AgentTool("miniapp", "Calendar", id = "calendar-1")
        assertTrue(isValidAgentTool(legacy))
        assertTrue(isValidAgentToolSelection(listOf(legacy)))
        assertFalse(isValidOutgoingAgentTool(legacy))
        assertFalse(isValidOutgoingAgentToolSelection(listOf(legacy)))
        assertTrue(isValidOutgoingAgentTool(AgentTool("space", "Docs", id = "space-1")))
    }

    @Test
    fun `tool id pattern is enforced and only space and miniapp may carry one`() {
        assertTrue(isValidAgentToolId("aB9._:-"))
        assertFalse(isValidAgentToolId("")) 
        assertFalse(isValidAgentToolId("x".repeat(101)))
        assertFalse(isValidAgentToolId("bad id"))
        assertFalse(isValidAgentToolId("../escape"))
        assertFalse(isValidAgentTool(AgentTool("space", "Ok", id = "bad id")))
        // office/video must have id == null
        assertFalse(isValidAgentTool(AgentTool("office", "Word", id = "w1")))
        assertFalse(isValidAgentTool(AgentTool("video", "Video", id = "v1")))
        assertTrue(isValidAgentTool(AgentTool("office", "Word")))
        assertTrue(isValidAgentTool(AgentTool("video", "Video")))
    }

    @Test
    fun `office and video names are exact matches`() {
        listOf("Word", "Excel", "PowerPoint").forEach { name ->
            assertTrue(isValidAgentTool(AgentTool("office", name)))
        }
        assertFalse(isValidAgentTool(AgentTool("office", "word")))
        assertFalse(isValidAgentTool(AgentTool("office", "Word ")))
        assertFalse(isValidAgentTool(AgentTool("office", "Pages")))
        assertTrue(isValidAgentTool(AgentTool("video", "Video")))
        assertFalse(isValidAgentTool(AgentTool("video", "video")))
        assertFalse(isValidAgentTool(AgentTool("video", "Video ")))
    }

    @Test
    fun `unknown types and selections over eight tools are rejected`() {
        assertFalse(isValidAgentTool(AgentTool("browser", "Browser")))
        assertFalse(isValidAgentTool(AgentTool("", "x")))
        val eight = (1..8).map { AgentTool("space", "s$it") }
        assertTrue(isValidAgentToolSelection(eight))
        assertFalse(isValidAgentToolSelection(eight + AgentTool("space", "s9")))
        assertTrue(isValidAgentToolSelection(emptyList()))
    }

    // ---------- JSON parsing ----------

    @Test
    fun `send receipt parses structured tools and legacy receipts stay valid`() {
        val withTools = GerinAgentJson.parseSendReceipt(
            """{"messageId":"m1","seq":57,"createdAt":"2026-12-22T21:57:47.988Z","attachments":[],"clientMessageId":"c1","jobId":"job-1","state":"ceka","tools":[{"type":"space","name":"Docs","id":"sp-1"},{"type":"office","name":"Word"},{"type":"video","name":"Video"},{"type":"miniapp","name":"Calendar"}]}""",
        )
        assertEquals(
            listOf(
                AgentTool("space", "Docs", "sp-1"),
                AgentTool("office", "Word"),
                AgentTool("video", "Video"),
                AgentTool("miniapp", "Calendar"),
            ),
            withTools.tools,
        )
        val legacy = GerinAgentJson.parseSendReceipt(
            """{"messageId":"m1","seq":57,"createdAt":"2026-12-22T21:57:47.988Z","attachments":[],"clientMessageId":"c1","jobId":"job-1","state":"ceka"}""",
        )
        assertTrue(legacy.tools.isEmpty())
    }

    @Test
    fun `user message events parse tools and old payloads parse exactly as before`() {
        val body = """{"seq":57,"type":"user.message","conversationId":"conversation-1","messageId":"m1","origin":"app","appLinkId":"link-1","clientMessageId":"c1","text":"PING","final":true,"attachments":[],"tools":[{"type":"space","name":"Docs"}]}"""
        val event = GerinAgentJson.parseEventJson(body, "link-1") as AgentMessageEvent
        assertEquals(listOf(AgentTool("space", "Docs")), event.message.tools)
        assertEquals("PING", event.message.text)

        val legacyBody = body.replace(",\"tools\":[{\"type\":\"space\",\"name\":\"Docs\"}]", "")
        val legacy = GerinAgentJson.parseEventJson(legacyBody, "link-1") as AgentMessageEvent
        assertTrue(legacy.message.tools.isEmpty())
        assertEquals(event.message.text, legacy.message.text)
        assertEquals(event.message.attachments, legacy.message.attachments)
    }

    @Test
    fun `malformed tool payloads fail closed`() {
        fun receiptWithTools(toolsJson: String) =
            """{"messageId":"m1","seq":57,"createdAt":"2026-12-22T21:57:47.988Z","attachments":[],"clientMessageId":"c1","jobId":"job-1","state":"ceka","tools":$toolsJson}"""
        val nineTools = (1..9).joinToString(",") { """{"type":"space","name":"s$it"}""" }
        listOf(
            receiptWithTools("""[{"type":"browser","name":"Docs"}]"""), // unknown type
            receiptWithTools("""[{"type":"space","name":""}]"""), // blank name
            receiptWithTools("""[{"type":"space","name":"bad\u0001name"}]"""), // control char
            receiptWithTools("""[{"type":"office","name":"Word","id":"w1"}]"""), // id on office
            receiptWithTools("""[{"type":"video","name":"Video","id":"v1"}]"""), // id on video
            receiptWithTools("""[{"type":"office","name":"Pages"}]"""), // wrong office name
            receiptWithTools("[$nineTools]"), // nine tools
            receiptWithTools("\"nope\""), // not an array
            receiptWithTools("""[{"name":"Docs"}]"""), // missing type
        ).forEach { body ->
            try {
                GerinAgentJson.parseSendReceipt(body)
                throw AssertionError("accepted malformed tools: $body")
            } catch (expected: AgentContractException) {
                // expected
            }
        }
    }

    @Test
    fun `progress label is capped at 60 chars and old progress events stay valid`() {
        val withLabel = GerinAgentJson.parseEventJson(
            """{"seq":58,"type":"agent.progress","phase":"using_tools","tool":"browser","label":"Otevírám prohlížeč"}""",
            "link-1",
        ) as AgentProgressEvent
        assertEquals("using_tools", withLabel.progress.phase)
        assertEquals("browser", withLabel.progress.tool)
        assertEquals("Otevírám prohlížeč", withLabel.progress.label)

        val longLabel = GerinAgentJson.parseEventJson(
            """{"seq":58,"type":"agent.progress","phase":"using_tools","label":"${"x".repeat(61)}"}""",
            "link-1",
        ) as AgentProgressEvent
        assertNull(longLabel.progress.label)

        val exact60 = GerinAgentJson.parseEventJson(
            """{"seq":58,"type":"agent.progress","phase":"using_tools","label":"${"x".repeat(60)}"}""",
            "link-1",
        ) as AgentProgressEvent
        assertEquals("x".repeat(60), exact60.progress.label)

        val legacy = GerinAgentJson.parseEventJson(
            """{"seq":58,"type":"agent.progress","phase":"thinking"}""",
            "link-1",
        ) as AgentProgressEvent
        assertEquals(AgentProgress("thinking"), legacy.progress)
        assertNull(legacy.progress.label)
        assertNull(legacy.progress.tool)
    }

    @Test
    fun `progress tool accepts the fourteen activity codes and legacy labels`() {
        GerinAgentContract.ACTIVITY_TOOL_CODES.forEach { code ->
            val event = GerinAgentJson.parseEventJson(
                """{"seq":58,"type":"agent.progress","phase":"using_tools","tool":"$code"}""",
                "link-1",
            ) as AgentProgressEvent
            assertEquals(code, event.progress.tool)
        }
        listOf("gallery", "search", "code").forEach { legacy ->
            val event = GerinAgentJson.parseEventJson(
                """{"seq":58,"type":"agent.progress","phase":"using_tools","tool":"$legacy"}""",
                "link-1",
            ) as AgentProgressEvent
            assertEquals(legacy, event.progress.tool)
        }
        val unknown = GerinAgentJson.parseEventJson(
            """{"seq":58,"type":"agent.progress","phase":"using_tools","tool":"free form text"}""",
            "link-1",
        ) as AgentProgressEvent
        assertNull(unknown.progress.tool)
    }

    @Test
    fun `receipt tool echo must match the outgoing selection`() {
        val outgoing = listOf(AgentTool("space", "Docs", "sp-1"), AgentTool("office", "Word"))
        assertTrue(agentReceiptToolsMatch(outgoing, outgoing))
        assertTrue(agentReceiptToolsMatch(outgoing, emptyList())) // legacy receipt
        assertFalse(agentReceiptToolsMatch(outgoing, listOf(AgentTool("office", "Word"))))
        assertFalse(agentReceiptToolsMatch(outgoing, listOf(AgentTool("space", "Docs", "sp-1"), AgentTool("office", "Excel"))))
        assertFalse(agentReceiptToolsMatch(emptyList(), listOf(AgentTool("video", "Video"))))
    }

    // ---------- send body / idempotency ----------

    private data class CapturedRequest(val method: String, val path: String, val authorization: String?, val body: String)

    private fun api(status: Int, responseBody: String, onRequest: (CapturedRequest) -> Unit): GerinAgentApi {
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
        return GerinAgentApi("https://unit.test", OkHttpClient.Builder().addInterceptor(interceptor).build())
    }

    private val receiptBody =
        """{"messageId":"m1","seq":57,"createdAt":"2026-12-22T21:57:47.988Z","attachments":[],"clientMessageId":"c1","jobId":"job-1","state":"ceka"}"""

    @Test
    fun `send body includes tools and retries send the identical payload`() = runBlocking {
        val bodies = mutableListOf<String>()
        val tools = listOf(AgentTool("space", "Docs", "sp-1"), AgentTool("video", "Video"))
        val api = api(202, receiptBody) { bodies += it.body }
        api.sendMessage("token", "c1", "", emptyList(), tools)
        api.sendMessage("token", "c1", "", emptyList(), tools) // idempotent retry
        assertEquals(2, bodies.size)
        assertEquals(bodies[0], bodies[1])
        assertTrue(bodies[0].contains("\"tools\":[{\"type\":\"space\",\"name\":\"Docs\",\"id\":\"sp-1\"},{\"type\":\"video\",\"name\":\"Video\"}]"))
        assertTrue(bodies[0].contains("\"text\":\"\""))
    }

    @Test
    fun `tool-less sends keep the exact legacy request shape`() = runBlocking {
        var captured: CapturedRequest? = null
        val api = api(202, receiptBody) { captured = it }
        api.sendMessage("token", "c1", "PING", listOf("file-1"))
        val body = captured!!.body
        assertFalse(body.contains("\"tools\""))
        assertEquals(
            """{"clientMessageId":"c1","text":"PING","attachmentIds":["file-1"]}""",
            body,
        )
    }

    @Test
    fun `invalid tool selections never reach the transport`() = runBlocking {
        var calls = 0
        val api = api(202, receiptBody) { calls += 1 }
        try {
            api.sendMessage("token", "c1", "x", emptyList(), listOf(AgentTool("office", "Word", "w1")))
            throw AssertionError("accepted office tool with id")
        } catch (expected: IllegalArgumentException) {
            // expected
        }
        try {
            api.sendMessage("token", "c1", "x", emptyList(), (1..9).map { AgentTool("space", "s$it") })
            throw AssertionError("accepted nine tools")
        } catch (expected: IllegalArgumentException) {
            // expected
        }
        try {
            api.sendMessage("token", "c1", "x", emptyList(), listOf(AgentTool("miniapp", "Calendar")))
            throw AssertionError("accepted web-only miniapp")
        } catch (expected: IllegalArgumentException) {
            // expected
        }
        assertEquals(0, calls)
    }

    @Test
    fun `send errors map 400 409 and 429 contract codes`() = runBlocking {
        listOf(
            Triple(400, "E_INVALID_REQUEST", false),
            Triple(409, "E_IDEMPOTENCY_CONFLICT", false),
            Triple(429, "E_RATE_LIMITED", true),
        ).forEach { (status, code, retryable) ->
            val api = api(status, """{"error":{"code":"$code","retryable":$retryable}}""") { }
            try {
                api.sendMessage("token", "c1", "PING", emptyList())
                throw AssertionError("accepted HTTP $status")
            } catch (expected: AgentApiException) {
                assertEquals(status, expected.httpStatus)
                assertEquals(code, expected.code)
                assertEquals(retryable, expected.retryable)
            }
        }
    }
}
