package cz.kuclab.hertzchat.network.agent.features

import cz.kuclab.hertzchat.network.agent.AgentApiException
import cz.kuclab.hertzchat.network.agent.AgentContractException
import cz.kuclab.hertzchat.network.agent.GerinAgentContract
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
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

/** Fake-interceptor JVM tests for the memory/soul client. No network, no real tokens. */
class GerinMemorySoulApiTest {
    private data class CapturedRequest(
        val method: String,
        val path: String,
        val authorization: String?,
        val body: String,
    )

    private val channelBase = "https://unit.test" + GerinAgentContract.CHANNEL_BASE_PATH
    private val versionA = "a".repeat(64)
    private val versionB = "b".repeat(64)

    private fun api(
        status: Int,
        responseBody: String,
        onRequest: (CapturedRequest) -> Unit = {},
    ): GerinMemorySoulApi {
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
        return GerinMemorySoulApi(
            channelBase,
            OkHttpClient.Builder().addInterceptor(interceptor).build(),
        )
    }

    private fun memoryBody(entries: List<String>, version: String, ready: Boolean): String =
        JsonObject(
            mapOf(
                "entries" to JsonArray(entries.map { JsonPrimitive(it) }),
                "version" to JsonPrimitive(version),
                "ready" to JsonPrimitive(ready),
            ),
        ).toString()

    private fun soulBody(text: String, version: String, ready: Boolean): String =
        JsonObject(
            mapOf(
                "text" to JsonPrimitive(text),
                "version" to JsonPrimitive(version),
                "ready" to JsonPrimitive(ready),
            ),
        ).toString()

    @Test
    fun `get memory uses GET with the bearer token on the channel path`() = runBlocking {
        lateinit var captured: CapturedRequest
        val api = api(200, memoryBody(listOf("one", "two"), versionA, true)) { captured = it }
        val document = api.getMemory("test-access-token")
        assertEquals("GET", captured.method)
        assertEquals("/app/api/agent/channel/v1/memory", captured.path)
        assertEquals("Bearer test-access-token", captured.authorization)
        assertEquals("", captured.body)
        assertEquals(listOf("one", "two"), document.entries)
        assertEquals(versionA, document.version)
        assertTrue(document.ready)
    }

    @Test
    fun `put memory sends the entire list with the base version`() = runBlocking {
        lateinit var captured: CapturedRequest
        val api = api(200, memoryBody(listOf("one", "two"), versionB, true)) { captured = it }
        val document = api.putMemory("test-access-token", listOf("one", "two"), versionA)
        assertEquals("PUT", captured.method)
        assertEquals("/app/api/agent/channel/v1/memory", captured.path)
        assertEquals("Bearer test-access-token", captured.authorization)
        val sent = Json.parseToJsonElement(captured.body).jsonObject
        assertEquals(
            JsonArray(listOf(JsonPrimitive("one"), JsonPrimitive("two"))),
            sent["entries"],
        )
        assertEquals(JsonPrimitive(versionA), sent["version"])
        assertEquals(listOf("one", "two"), document.entries)
        assertEquals(versionB, document.version)
        assertTrue(document.ready)
    }

    @Test
    fun `put memory always serializes the required version as a string`() = runBlocking {
        lateinit var captured: CapturedRequest
        val api = api(200, memoryBody(emptyList(), versionA, true)) { captured = it }
        api.putMemory("test-access-token", emptyList(), versionA)
        val sent = Json.parseToJsonElement(captured.body).jsonObject
        assertEquals(JsonPrimitive(versionA), sent["version"])
        assertEquals(JsonArray(emptyList()), sent["entries"])
    }

    @Test
    fun `version conflict surfaces the server code and status`() = runBlocking {
        val api = api(409, """{"error":{"code":"E_VERSION_CONFLICT"}}""")
        try {
            api.putMemory("test-access-token", listOf("one"), versionA)
            throw AssertionError("accepted version conflict")
        } catch (expected: AgentApiException) {
            assertEquals(409, expected.httpStatus)
            assertEquals("E_VERSION_CONFLICT", expected.code)
        }
    }

    @Test
    fun `server error codes map to AgentApiException`() = runBlocking {
        val cases = listOf(
            Triple(400, "E_INVALID_REQUEST", false),
            Triple(400, "E_MEMORY_FULL", false),
            Triple(409, "E_AGENT_PREPARING", false),
            Triple(503, "E_UNAVAILABLE", true),
        )
        cases.forEach { (status, code, retryable) ->
            val api = api(status, """{"error":{"code":"$code","retryable":$retryable}}""")
            try {
                api.getMemory("test-access-token")
                throw AssertionError("accepted $code")
            } catch (expected: AgentApiException) {
                assertEquals(status, expected.httpStatus)
                assertEquals(code, expected.code)
                assertEquals(retryable, expected.retryable)
            }
        }
    }

    @Test
    fun `ready false parses as still preparing`() = runBlocking {
        val api = api(200, memoryBody(listOf("one"), versionA, false))
        val document = api.getMemory("test-access-token")
        assertFalse(document.ready)
        assertEquals(listOf("one"), document.entries)
        assertEquals(versionA, document.version)
    }

    @Test
    fun `get soul uses GET on the soul path and parses the document`() = runBlocking {
        lateinit var captured: CapturedRequest
        val api = api(200, soulBody("Be kind.", versionA, true)) { captured = it }
        val document = api.getSoul("test-access-token")
        assertEquals("GET", captured.method)
        assertEquals("/app/api/agent/channel/v1/soul", captured.path)
        assertEquals("Bearer test-access-token", captured.authorization)
        assertEquals("", captured.body)
        assertEquals("Be kind.", document.text)
        assertEquals(versionA, document.version)
        assertTrue(document.ready)
    }

    @Test
    fun `soul is read-only on the api client`() {
        val writeVerbs = listOf(
            "put", "post", "save", "write", "update", "delete",
            "set", "edit", "append", "remove", "create",
        )
        val methods = GerinMemorySoulApi::class.java.declaredMethods.filter { !it.isSynthetic }
        val soulMethods = methods
            .filter { it.name.contains("soul", ignoreCase = true) }
            .map { it.name }
            .sorted()
        assertEquals(listOf("getSoul"), soulMethods)
        val soulWrites = methods.filter { method ->
            method.name.contains("soul", ignoreCase = true) &&
                writeVerbs.any { verb -> method.name.contains(verb, ignoreCase = true) }
        }
        assertTrue("Soul must not have a write method: $soulWrites", soulWrites.isEmpty())
    }

    @Test
    fun `local limit violations never reach the transport`() = runBlocking {
        var calls = 0
        val api = api(200, memoryBody(emptyList(), versionA, true)) { calls += 1 }
        val tooMany = List(GerinMemorySoulContract.MAX_ENTRIES + 1) { "entry$it" }
        val tooLong = listOf("x".repeat(GerinMemorySoulContract.MAX_ENTRY_CHARS + 1))
        // Each entry is within the per-entry limit; only the document total is exceeded.
        val tooBig = List(33) { "x".repeat(GerinMemorySoulContract.MAX_ENTRY_CHARS) }
        val calls2 = listOf<suspend () -> Unit>(
            { api.putMemory("test-access-token", tooMany, versionA) },
            { api.putMemory("test-access-token", tooLong, versionA) },
            { api.putMemory("test-access-token", tooBig, versionA) },
            { api.putMemory("test-access-token", listOf("one"), "not-a-sha") },
        )
        calls2.forEach { call ->
            try {
                call()
                throw AssertionError("accepted invalid memory input")
            } catch (expected: IllegalArgumentException) {
                // expected
            }
        }
        assertEquals(0, calls)
    }

    @Test
    fun `boundary sized document reaches the transport`() = runBlocking {
        var calls = 0
        val api = api(200, memoryBody(emptyList(), versionA, true)) { calls += 1 }
        // 32 entries x 2000 chars = exactly the 64000 document limit.
        val atLimits = List(32) { "x".repeat(GerinMemorySoulContract.MAX_ENTRY_CHARS) }
        api.putMemory("test-access-token", atLimits, versionA)
        assertEquals(1, calls)
    }

    @Test
    fun `plain http base url is rejected`() {
        try {
            GerinMemorySoulApi("http://unit.test", OkHttpClient())
            throw AssertionError("accepted plain http")
        } catch (expected: IllegalArgumentException) {
            // expected
        }
    }

    @Test
    fun `a non 200 success status fails even with a valid body`() = runBlocking {
        val api = api(201, memoryBody(listOf("one"), versionA, true))
        try {
            api.getMemory("test-access-token")
            throw AssertionError("accepted wrong status")
        } catch (expected: AgentContractException) {
            assertEquals("Get memory expected HTTP 200", expected.message)
        }
    }

    @Test
    fun `malformed memory bodies fail closed`() = runBlocking {
        val malformed = listOf(
            "not json",
            "[]",
            "{}",
            """{"version":"$versionA","ready":true}""",
            """{"entries":"one","version":"$versionA","ready":true}""",
            """{"entries":[5],"version":"$versionA","ready":true}""",
            """{"entries":[null],"version":"$versionA","ready":true}""",
            """{"entries":[],"ready":true}""",
            """{"entries":[],"version":"short","ready":true}""",
            """{"entries":[],"version":"$versionA"}""",
            """{"entries":[],"version":"$versionA","ready":"yes"}""",
        )
        malformed.forEach { body ->
            val api = api(200, body)
            try {
                api.getMemory("test-access-token")
                throw AssertionError("accepted malformed memory body: $body")
            } catch (expected: AgentContractException) {
                // expected
            }
        }
    }

    @Test
    fun `malformed soul bodies fail closed`() = runBlocking {
        val malformed = listOf(
            """{"version":"$versionA","ready":true}""",
            """{"text":null,"version":"$versionA","ready":true}""",
            """{"text":5,"version":"$versionA","ready":true}""",
            """{"text":"x","ready":true}""",
            """{"text":"x","version":"$versionA"}""",
        )
        malformed.forEach { body ->
            val api = api(200, body)
            try {
                api.getSoul("test-access-token")
                throw AssertionError("accepted malformed soul body: $body")
            } catch (expected: AgentContractException) {
                // expected
            }
        }
    }

    @Test
    fun `empty soul text is a valid document`() = runBlocking {
        val document = api(200, soulBody("", versionA, true)).getSoul("test-access-token")
        assertEquals("", document.text)
        assertTrue(document.ready)
    }
}
