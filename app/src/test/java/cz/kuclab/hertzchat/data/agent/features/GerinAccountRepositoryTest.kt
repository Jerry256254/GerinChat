package cz.kuclab.hertzchat.data.agent.features

import cz.kuclab.hertzchat.data.agent.NotPairedException
import cz.kuclab.hertzchat.network.agent.AgentApiException
import cz.kuclab.hertzchat.network.agent.AgentSession
import cz.kuclab.hertzchat.network.agent.account.GerinAccountApi
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GerinAccountRepositoryTest {
    private data class Captured(
        val method: String,
        val path: String,
        val query: String?,
        val vaultToken: String?,
        val body: String,
    )

    private class FakeTransport(
        private val handler: (Captured) -> Pair<Int, String>,
    ) {
        val requests = mutableListOf<Captured>()
        val client: OkHttpClient = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                val request = chain.request()
                val buffer = okio.Buffer()
                request.body?.writeTo(buffer)
                val captured = Captured(
                    method = request.method,
                    path = request.url.encodedPath,
                    query = request.url.encodedQuery,
                    vaultToken = request.header("X-Gerin-Vault-Token"),
                    body = buffer.readUtf8(),
                )
                requests += captured
                val (status, body) = handler(captured)
                Response.Builder()
                    .request(request)
                    .protocol(Protocol.HTTP_1_1)
                    .code(status)
                    .message("unit-test")
                    .body(body.toResponseBody("application/json".toMediaType()))
                    .build()
            })
            .build()
    }

    private class FakeSessions(
        private val session: AgentSession?,
    ) : GerinFeatureSessionAccess {
        override suspend fun <T> withFreshSession(block: suspend (AgentSession) -> T): T =
            block(session ?: throw NotPairedException())
    }

    /** Mimics the vault core contract: locked -> null + E_VAULT_LOCKED; server
     *  rejections inside the block -> null + the server code. */
    private class FakeVaultAccess(
        private val session: AgentSession?,
        private val token: String?,
    ) : GerinAccountVaultAccess {
        val tokens = mutableListOf<String>()
        override val errorCode = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)
        var locked: Boolean = false

        override suspend fun <T> withVaultToken(block: suspend (AgentSession, String) -> T): T? {
            if (locked || session == null || token == null) {
                errorCode.value = "E_VAULT_LOCKED"
                return null
            }
            return try {
                tokens += token
                block(session, token)
            } catch (error: AgentApiException) {
                errorCode.value = error.code
                null
            }
        }
    }

    private fun session(scopes: Set<String> = setOf("gerin.agent.read", "gerin.agent.write", "gerin.agent.vault")) =
        AgentSession(
            accessToken = "access-token",
            refreshToken = "refresh-token",
            expiresAtEpochMs = Long.MAX_VALUE,
            linkId = "link-1",
            conversationId = "conversation-1",
            baselineSeq = 0L,
            scopes = scopes,
        )

    private fun repository(
        sessions: GerinFeatureSessionAccess,
        vault: GerinAccountVaultAccess,
        handler: (Captured) -> Pair<Int, String>,
    ): Pair<GerinAccountRepository, FakeTransport> {
        val transport = FakeTransport(handler)
        val repository = GerinAccountRepository(
            sessions,
            GerinAccountApi("https://unit.test/app/api/agent/channel/v1", transport.client),
            vault,
        )
        return repository to transport
    }

    private val usageBody =
        """{"subscription":{"active":true,"lifetime":false},"allowance":{"active":true,"lifetime":false,"connected":true},"usage":{"messages":1,"inputTokens":2,"outputTokens":3,"days":[]}}"""

    private val connectionsBody =
        """{"calendar":{"connected":false},"gmail":{"connected":false,"accounts":[]},"email":{"connected":false,"accounts":[]}}"""

    @Test
    fun `load publishes section data`() = runBlocking {
        val vault = FakeVaultAccess(session(), "vault-token")
        val (repo, transport) = repository(FakeSessions(session()), vault) { 200 to usageBody }
        repo.loadUsage()
        assertEquals(1L, repo.usage.value.data?.usage?.messages)
        assertFalse(repo.usage.value.busy)
        assertNull(repo.usage.value.errorCode)
        assertEquals(1, transport.requests.size)
    }

    @Test
    fun `missing read scope fails before transport`() = runBlocking {
        val vault = FakeVaultAccess(session(), "vault-token")
        val (repo, transport) = repository(FakeSessions(session(emptySet())), vault) { 200 to usageBody }
        repo.loadUsage()
        assertEquals("E_FORBIDDEN_SCOPE", repo.usage.value.errorCode)
        assertEquals(0, transport.requests.size)
    }

    @Test
    fun `not paired surfaces NOT_PAIRED without transport`() = runBlocking {
        val vault = FakeVaultAccess(null, null)
        val (repo, transport) = repository(FakeSessions(null), vault) { 200 to usageBody }
        repo.loadUsage()
        assertEquals("NOT_PAIRED", repo.usage.value.errorCode)
        assertEquals(0, transport.requests.size)
    }

    @Test
    fun `vault mutation refused while locked never reaches transport`() = runBlocking {
        val vault = FakeVaultAccess(session(), "vault-token").apply { locked = true }
        val (repo, transport) = repository(FakeSessions(session()), vault) { 200 to "{}" }
        assertFalse(repo.connectConnector("github", mapOf("token" to "secret")))
        assertEquals("E_VAULT_LOCKED", repo.connectors.value.errorCode)
        assertEquals(0, transport.requests.size)
        assertTrue(vault.tokens.isEmpty())
    }

    @Test
    fun `connector connect sends the vault token and reloads the list`() = runBlocking {
        val vault = FakeVaultAccess(session(), "vault-token")
        val (repo, transport) = repository(FakeSessions(session()), vault) { request ->
            if (request.method == "GET") {
                200 to """{"providers":[{"id":"github","name":"GitHub","fields":[],"connected":true,"account":"octocat"}]}"""
            } else {
                200 to "{}"
            }
        }
        assertTrue(repo.connectConnector("github", mapOf("token" to "secret")))
        assertEquals(listOf("vault-token"), vault.tokens)
        val post = transport.requests.first { it.method == "POST" }
        assertEquals("vault-token", post.vaultToken)
        assertEquals("/app/api/agent/channel/v1/account/connectors", post.path)
        // success reloads the connector list
        assertEquals("octocat", repo.connectors.value.data?.single()?.account)
        assertNull(repo.connectors.value.errorCode)
    }

    @Test
    fun `calendar sync requires the vault token like connect and disconnect`() = runBlocking {
        val vault = FakeVaultAccess(session(), "vault-token")
        val (repo, transport) = repository(FakeSessions(session()), vault) { request ->
            if (request.method == "GET") 200 to connectionsBody else 200 to "{}"
        }
        assertTrue(repo.syncCalendar())
        val sync = transport.requests.first { it.path.endsWith("/calendar/sync") }
        assertEquals("POST", sync.method)
        assertEquals("vault-token", sync.vaultToken)
        assertEquals(listOf("vault-token"), vault.tokens)
    }

    @Test
    fun `calendar sync refused while vault locked`() = runBlocking {
        val vault = FakeVaultAccess(session(), "vault-token").apply { locked = true }
        val (repo, transport) = repository(FakeSessions(session()), vault) { 200 to "{}" }
        assertFalse(repo.syncCalendar())
        assertEquals("E_VAULT_LOCKED", repo.connections.value.errorCode)
        assertEquals(0, transport.requests.size)
    }

    @Test
    fun `server rejection inside a vault mutation surfaces the server code`() = runBlocking {
        val vault = FakeVaultAccess(session(), "vault-token")
        val (repo, transport) = repository(FakeSessions(session()), vault) {
            400 to """{"error":{"code":"E_GMAIL_REJECTED","retryable":false}}"""
        }
        assertFalse(repo.connectGmail("user@gmail.com", "abcdefghijklmnop", null))
        assertEquals("E_GMAIL_REJECTED", repo.connections.value.errorCode)
        assertEquals(1, transport.requests.size)
    }

    @Test
    fun `gmail connect enforces max ten accounts from the accounts array`() = runBlocking {
        val vault = FakeVaultAccess(session(), "vault-token")
        val tenAccounts = (1..10).joinToString(",") { """{"address":"user$it@gmail.com"}""" }
        val (repo, transport) = repository(FakeSessions(session()), vault) { request ->
            if (request.method == "GET") {
                200 to """{"calendar":{"connected":false},"gmail":{"connected":true,"accounts":[$tenAccounts]},"email":{"connected":false,"accounts":[]}}"""
            } else {
                200 to "{}"
            }
        }
        repo.loadConnections()
        assertEquals(10, repo.connections.value.data?.gmail?.accounts?.size)
        // 11th account is rejected locally, before any transport call
        val before = transport.requests.size
        assertFalse(repo.connectGmail("new@gmail.com", "abcdefghijklmnop", null))
        assertEquals("E_INVALID_REQUEST", repo.connections.value.errorCode)
        assertEquals(before, transport.requests.size)
    }

    @Test
    fun `schedule action validates the uuid id before transport`() = runBlocking {
        val vault = FakeVaultAccess(session(), "vault-token")
        val (repo, transport) = repository(FakeSessions(session()), vault) { 200 to "{}" }
        assertFalse(repo.scheduleAction("pause", "UPPERCASE-ID"))
        assertFalse(repo.scheduleAction("pause", "short"))
        assertEquals("E_INVALID_REQUEST", repo.schedules.value.errorCode)
        assertEquals(0, transport.requests.size)
    }

    @Test
    fun `schedule resume 402 surfaces E_SUBSCRIPTION`() = runBlocking {
        val vault = FakeVaultAccess(session(), "vault-token")
        val taskId = "123e4567-e89b-42d3-a456-556642440000"
        val (repo, transport) = repository(FakeSessions(session()), vault) { request ->
            if (request.method == "GET") {
                200 to """{"tasks":[]}"""
            } else {
                402 to """{"error":{"code":"E_SUBSCRIPTION","retryable":false}}"""
            }
        }
        assertFalse(repo.scheduleAction("resume", taskId))
        assertEquals("E_SUBSCRIPTION", repo.schedules.value.errorCode)
        assertEquals(1, transport.requests.count { it.method == "POST" })
    }

    @Test
    fun `watch creation rejects private urls before transport`() = runBlocking {
        val vault = FakeVaultAccess(session(), "vault-token")
        val (repo, transport) = repository(FakeSessions(session()), vault) { 200 to "{}" }
        assertFalse(repo.createWatch("http://192.168.1.1/admin", null, "zmena", null, 60))
        assertEquals("E_INVALID_REQUEST", repo.watches.value.errorCode)
        assertEquals(0, transport.requests.size)
    }

    @Test
    fun `watch toggle and delete use the watch id path`() = runBlocking {
        val vault = FakeVaultAccess(session(), "vault-token")
        val (repo, transport) = repository(FakeSessions(session()), vault) { request ->
            if (request.method == "GET") 200 to """{"watches":[]}""" else 200 to "{}"
        }
        assertTrue(repo.setWatchActive("w1", false))
        assertTrue(repo.deleteWatch("w1"))
        val patch = transport.requests.first { it.method == "PATCH" }
        assertEquals("/app/api/agent/channel/v1/account/watches/w1", patch.path)
        val delete = transport.requests.first { it.method == "DELETE" }
        assertEquals("/app/api/agent/channel/v1/account/watches/w1", delete.path)
    }

    @Test
    fun `brain node load accepts durry path ids`() = runBlocking {
        val vault = FakeVaultAccess(session(), "vault-token")
        val (repo, transport) = repository(FakeSessions(session()), vault) {
            200 to """{"id":"hermes/SOUL.md","content":"# SOUL"}"""
        }
        repo.loadBrainNode("hermes/SOUL.md")
        assertEquals("# SOUL", repo.brainNode.value.data?.content)
        assertEquals("node=hermes%2FSOUL.md", transport.requests.single().query)
        // traversal is rejected locally
        repo.loadBrainNode("../secret.md")
        assertEquals("E_INVALID_REQUEST", repo.brainNode.value.errorCode)
        assertEquals(1, transport.requests.size)
    }

    @Test
    fun `missing write scope fails mutations before transport`() = runBlocking {
        val readOnly = session(setOf("gerin.agent.read", "gerin.agent.vault"))
        val vault = FakeVaultAccess(readOnly, "vault-token")
        val (repo, transport) = repository(FakeSessions(readOnly), vault) { 200 to "{}" }
        assertFalse(repo.deleteWatch("w1"))
        assertEquals("E_FORBIDDEN_SCOPE", repo.watches.value.errorCode)
        assertEquals(0, transport.requests.size)
    }

    @Test
    fun `reset discards stale in-flight results`() = runBlocking {
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val vault = FakeVaultAccess(session(), "vault-token")
        val (repo, _) = repository(FakeSessions(session()), vault) {
            entered.complete(Unit)
            runBlocking { release.await() }
            200 to usageBody
        }
        val loading = async { repo.loadUsage() }
        entered.await()
        repo.reset()
        release.complete(Unit)
        loading.await()
        assertNull(repo.usage.value.data)
        assertFalse(repo.usage.value.busy)
    }

    @Test
    fun `network failure isolates to the section error code`() = runBlocking {
        val vault = FakeVaultAccess(session(), "vault-token")
        val (repo, _) = repository(FakeSessions(session()), vault) {
            503 to """{"error":{"code":"E_UNAVAILABLE","retryable":true}}"""
        }
        repo.loadUsage()
        assertEquals("E_UNAVAILABLE", repo.usage.value.errorCode)
        assertNull(repo.usage.value.data)
        // other sections are untouched
        assertNull(repo.connectors.value.errorCode)
    }
}
