package cz.kuclab.hertzchat.data.agent.features

import cz.kuclab.hertzchat.network.agent.AgentSession
import cz.kuclab.hertzchat.network.agent.GerinAgentContract
import cz.kuclab.hertzchat.network.agent.features.GerinMemorySoulApi
import cz.kuclab.hertzchat.network.agent.features.GerinMemorySoulContract
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * JVM tests for the memory/soul repository with a fake session runner and a queued
 * fake transport. No network, no Android, no real tokens.
 */
class GerinMemorySoulRepositoryTest {
    private data class CapturedRequest(
        val method: String,
        val path: String,
        val authorization: String?,
        val body: String,
    )

    private class FakeTransport {
        private data class Canned(val status: Int, val body: String)

        val requests = mutableListOf<CapturedRequest>()
        private val responses = ArrayDeque<Canned>()

        fun enqueue(status: Int, body: String) {
            responses.addLast(Canned(status, body))
        }

        fun api(channelBase: String): GerinMemorySoulApi {
            val interceptor = Interceptor { chain ->
                val request = chain.request()
                val buffer = Buffer()
                request.body?.writeTo(buffer)
                requests.add(
                    CapturedRequest(
                        method = request.method,
                        path = request.url.encodedPath,
                        authorization = request.header("Authorization"),
                        body = buffer.readUtf8(),
                    ),
                )
                val canned = responses.removeFirstOrNull()
                    ?: Canned(503, """{"error":{"code":"E_UNAVAILABLE","retryable":true}}""")
                Response.Builder()
                    .request(request)
                    .protocol(Protocol.HTTP_1_1)
                    .code(canned.status)
                    .message("unit-test")
                    .body(canned.body.toResponseBody("application/json".toMediaType()))
                    .build()
            }
            return GerinMemorySoulApi(
                channelBase,
                OkHttpClient.Builder().addInterceptor(interceptor).build(),
            )
        }
    }

    private class FakeSessionRunner(private val session: AgentSession) : FreshAgentSessionRunner {
        override suspend fun <T> run(block: suspend (AgentSession) -> T): T = block(session)
    }

    private val channelBase = "https://unit.test" + GerinAgentContract.CHANNEL_BASE_PATH
    private val versionA = "a".repeat(64)
    private val versionB = "b".repeat(64)

    private fun session(
        scopes: Set<String> = setOf(
            GerinMemorySoulContract.READ_SCOPE,
            GerinMemorySoulContract.WRITE_SCOPE,
        ),
    ) = AgentSession(
        accessToken = "test-access-token",
        refreshToken = "test-refresh-token",
        expiresAtEpochMs = Long.MAX_VALUE,
        linkId = "link-1",
        conversationId = "conversation-1",
        baselineSeq = 0L,
        scopes = scopes,
    )

    private fun repository(session: AgentSession, transport: FakeTransport) =
        GerinMemorySoulRepository(FakeSessionRunner(session), transport.api(channelBase))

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
    fun `loadMemory updates the state and uses the session bearer token`() = runBlocking {
        val transport = FakeTransport()
        transport.enqueue(200, memoryBody(listOf("one", "two"), versionA, true))
        val repo = repository(session(), transport)
        repo.loadMemory()
        val state = repo.memoryState.value
        assertEquals(listOf("one", "two"), state.entries)
        assertEquals(versionA, state.version)
        assertTrue(state.ready)
        assertFalse(state.busy)
        assertNull(state.errorCode)
        assertEquals(1, transport.requests.size)
        val request = transport.requests[0]
        assertEquals("GET", request.method)
        assertEquals("/app/api/agent/channel/v1/memory", request.path)
        assertEquals("Bearer test-access-token", request.authorization)
    }

    @Test
    fun `loadMemory with ready false means the agent is preparing`() = runBlocking {
        val transport = FakeTransport()
        transport.enqueue(200, memoryBody(emptyList(), versionA, false))
        val repo = repository(session(), transport)
        repo.loadMemory()
        assertFalse(repo.memoryState.value.ready)
        assertNull(repo.memoryState.value.errorCode)
    }

    @Test
    fun `loadMemory surfaces server errors without overwriting prior entries`() = runBlocking {
        val transport = FakeTransport()
        transport.enqueue(200, memoryBody(listOf("one"), versionA, true))
        transport.enqueue(503, """{"error":{"code":"E_UNAVAILABLE","retryable":true}}""")
        val repo = repository(session(), transport)
        repo.loadMemory()
        repo.loadMemory()
        val state = repo.memoryState.value
        assertEquals(GerinMemorySoulContract.E_UNAVAILABLE, state.errorCode)
        assertFalse(state.busy)
        assertEquals(listOf("one"), state.entries)
        assertEquals(versionA, state.version)
    }

    @Test
    fun `loadMemory without the read scope fails locally without a network call`() = runBlocking {
        val transport = FakeTransport()
        val repo = repository(
            session(scopes = setOf(GerinMemorySoulContract.WRITE_SCOPE)),
            transport,
        )
        repo.loadMemory()
        assertEquals(GerinMemorySoulContract.E_SCOPE_MISSING, repo.memoryState.value.errorCode)
        assertTrue(transport.requests.isEmpty())
    }

    @Test
    fun `saveMemory sends the loaded version and stores the canonical document`() = runBlocking {
        val transport = FakeTransport()
        transport.enqueue(200, memoryBody(listOf("one"), versionA, true))
        transport.enqueue(200, memoryBody(listOf("one", "two"), versionB, true))
        val repo = repository(session(), transport)
        repo.loadMemory()
        repo.saveMemory(listOf("one", "two"))
        val state = repo.memoryState.value
        assertEquals(listOf("one", "two"), state.entries)
        assertEquals(versionB, state.version)
        assertTrue(state.ready)
        assertNull(state.errorCode)
        assertFalse(state.busy)
        val put = transport.requests[1]
        assertEquals("PUT", put.method)
        assertEquals("/app/api/agent/channel/v1/memory", put.path)
        val sent = Json.parseToJsonElement(put.body).jsonObject
        // Optimistic concurrency: the edit is based on the previously loaded version.
        assertEquals(versionA, sent["version"]!!.jsonPrimitive.content)
        assertEquals(
            listOf("one", "two"),
            sent["entries"]!!.jsonArray.map { it.jsonPrimitive.content },
        )
    }

    @Test
    fun `saveMemory version conflict surfaces without overwriting local state`() = runBlocking {
        val transport = FakeTransport()
        transport.enqueue(200, memoryBody(listOf("one"), versionA, true))
        transport.enqueue(409, """{"error":{"code":"E_VERSION_CONFLICT"}}""")
        val repo = repository(session(), transport)
        repo.loadMemory()
        repo.saveMemory(listOf("one", "local edit"))
        val state = repo.memoryState.value
        assertEquals(GerinMemorySoulContract.E_VERSION_CONFLICT, state.errorCode)
        assertFalse(state.busy)
        // The failed save must not overwrite the last loaded document; the UI must reload.
        assertEquals(listOf("one"), state.entries)
        assertEquals(versionA, state.version)
    }

    @Test
    fun `saveMemory trims entries and drops blanks before sending`() = runBlocking {
        val transport = FakeTransport()
        transport.enqueue(200, memoryBody(listOf("seed"), versionA, true))
        transport.enqueue(200, memoryBody(listOf("one", "two"), versionB, true))
        val repo = repository(session(), transport)
        repo.loadMemory()
        repo.saveMemory(listOf("  one  ", "", "   ", "two"))
        val sent = Json.parseToJsonElement(transport.requests[1].body).jsonObject
        assertEquals(
            listOf("one", "two"),
            sent["entries"]!!.jsonArray.map { it.jsonPrimitive.content },
        )
        assertEquals(versionA, sent["version"]!!.jsonPrimitive.content)
        assertEquals(listOf("one", "two"), repo.memoryState.value.entries)
    }

    @Test
    fun `saveMemory before any load fails locally with invalid request`() = runBlocking {
        val transport = FakeTransport()
        val repo = repository(session(), transport)
        repo.saveMemory(listOf("one"))
        val state = repo.memoryState.value
        assertEquals(GerinMemorySoulContract.E_INVALID_REQUEST, state.errorCode)
        assertFalse(state.busy)
        assertTrue(transport.requests.isEmpty())
    }

    @Test
    fun `saveMemory enforces the limits locally without a network call`() = runBlocking {
        val transport = FakeTransport()
        val repo = repository(session(), transport)
        repo.saveMemory(List(GerinMemorySoulContract.MAX_ENTRIES + 1) { "entry$it" })
        assertEquals(GerinMemorySoulContract.E_MEMORY_FULL, repo.memoryState.value.errorCode)
        repo.saveMemory(listOf("x".repeat(GerinMemorySoulContract.MAX_ENTRY_CHARS + 1)))
        assertEquals(GerinMemorySoulContract.E_INVALID_REQUEST, repo.memoryState.value.errorCode)
        repo.saveMemory(List(33) { "x".repeat(GerinMemorySoulContract.MAX_ENTRY_CHARS) })
        assertEquals(GerinMemorySoulContract.E_MEMORY_FULL, repo.memoryState.value.errorCode)
        assertTrue(transport.requests.isEmpty())
    }

    @Test
    fun `saveMemory without the write scope fails locally without a network call`() = runBlocking {
        val transport = FakeTransport()
        transport.enqueue(200, memoryBody(listOf("one"), versionA, true))
        val repo = repository(
            session(scopes = setOf(GerinMemorySoulContract.READ_SCOPE)),
            transport,
        )
        repo.loadMemory()
        repo.saveMemory(listOf("one", "two"))
        assertEquals(GerinMemorySoulContract.E_SCOPE_MISSING, repo.memoryState.value.errorCode)
        // Only the load reached the transport; the save was stopped locally.
        assertEquals(1, transport.requests.size)
    }

    @Test
    fun `loadSoul updates the state and surfaces errors`() = runBlocking {
        val transport = FakeTransport()
        transport.enqueue(200, soulBody("Be kind.", versionA, true))
        transport.enqueue(200, soulBody("", versionA, false))
        transport.enqueue(503, """{"error":{"code":"E_UNAVAILABLE","retryable":true}}""")
        val repo = repository(session(), transport)
        repo.loadSoul()
        assertEquals("Be kind.", repo.soulState.value.text)
        assertEquals(versionA, repo.soulState.value.version)
        assertTrue(repo.soulState.value.ready)
        assertNull(repo.soulState.value.errorCode)
        repo.loadSoul()
        assertFalse(repo.soulState.value.ready)
        assertEquals("", repo.soulState.value.text)
        repo.loadSoul()
        val state = repo.soulState.value
        assertEquals(GerinMemorySoulContract.E_UNAVAILABLE, state.errorCode)
        assertFalse(state.busy)
        assertEquals("", state.text)
        transport.requests.forEach { request ->
            assertEquals("GET", request.method)
            assertEquals("/app/api/agent/channel/v1/soul", request.path)
            assertEquals("Bearer test-access-token", request.authorization)
        }
    }

    @Test
    fun `malformed server payloads surface as invalid response`() = runBlocking {
        val transport = FakeTransport()
        transport.enqueue(200, "not json")
        val repo = repository(session(), transport)
        repo.loadMemory()
        assertEquals(
            GerinMemorySoulContract.E_INVALID_RESPONSE,
            repo.memoryState.value.errorCode,
        )
    }

    @Test
    fun `session failures surface a local error code without a network call`() = runBlocking {
        val transport = FakeTransport()
        val failingRunner = object : FreshAgentSessionRunner {
            override suspend fun <T> run(block: suspend (AgentSession) -> T): T =
                throw IllegalStateException("not paired")
        }
        val repo = GerinMemorySoulRepository(failingRunner, transport.api(channelBase))
        repo.loadMemory()
        assertEquals(GerinMemorySoulContract.E_UNKNOWN, repo.memoryState.value.errorCode)
        assertTrue(transport.requests.isEmpty())
    }

    @Test
    fun `reset clears cached account documents`() = runBlocking {
        val transport = FakeTransport()
        transport.enqueue(200, memoryBody(listOf("private"), versionA, true))
        transport.enqueue(200, soulBody("private soul", versionA, true))
        val repo = repository(session(), transport)
        repo.loadMemory()
        repo.loadSoul()
        repo.reset()
        assertEquals(GerinMemoryState(), repo.memoryState.value)
        assertEquals(GerinSoulState(), repo.soulState.value)
        assertEquals(2, transport.requests.size)
    }

    @Test
    fun `state flows are read-only`() = runBlocking {
        val repo = repository(session(), FakeTransport())
        assertFalse(repo.memoryState is MutableStateFlow<*>)
        assertFalse(repo.soulState is MutableStateFlow<*>)
    }

    @Test
    fun `repository exposes no soul write method`() {
        val writeVerbs = listOf(
            "put", "post", "save", "write", "update", "delete",
            "set", "edit", "append", "remove", "create",
        )
        val publicMethods = GerinMemorySoulRepository::class.java.methods.filter { !it.isSynthetic }
        val soulMethods = publicMethods
            .filter { it.name.contains("soul", ignoreCase = true) }
            .map { it.name }
            .distinct()
            .sorted()
        assertEquals(listOf("getSoulState", "loadSoul"), soulMethods)
        val soulWrites = publicMethods.filter { method ->
            method.name.contains("soul", ignoreCase = true) &&
                writeVerbs.any { verb -> method.name.contains(verb, ignoreCase = true) }
        }
        assertTrue("Soul must not have a write method: $soulWrites", soulWrites.isEmpty())
    }
}
