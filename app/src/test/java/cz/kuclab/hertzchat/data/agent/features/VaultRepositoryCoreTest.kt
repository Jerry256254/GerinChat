package cz.kuclab.hertzchat.data.agent.features

import cz.kuclab.hertzchat.network.agent.AgentSession
import cz.kuclab.hertzchat.network.agent.GerinAgentContract
import cz.kuclab.hertzchat.network.agent.features.GerinVaultApi
import cz.kuclab.hertzchat.network.agent.features.GerinVaultContract
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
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

class VaultRepositoryCoreTest {
    private data class CapturedRequest(
        val method: String,
        val path: String,
        val authorization: String?,
        val vaultToken: String?,
        val body: String,
    )

    private class FakeTransport(responses: List<Pair<Int, String>>) {
        val requests = mutableListOf<CapturedRequest>()
        private val queue = java.util.ArrayDeque(responses)

        val interceptor = Interceptor { chain ->
            val request = chain.request()
            val buffer = Buffer()
            request.body?.writeTo(buffer)
            requests += CapturedRequest(
                method = request.method,
                path = request.url.encodedPath,
                authorization = request.header("Authorization"),
                vaultToken = request.header(GerinVaultContract.TOKEN_HEADER),
                body = buffer.readUtf8(),
            )
            val (status, body) = if (queue.isEmpty()) {
                500 to """{"error":{"code":"E_UNEXPECTED_TEST_CALL"}}"""
            } else {
                queue.removeFirst()
            }
            Response.Builder()
                .request(request)
                .protocol(Protocol.HTTP_1_1)
                .code(status)
                .message("unit-test")
                .body(body.toResponseBody("application/json".toMediaType()))
                .build()
        }

        fun api(): GerinVaultApi = GerinVaultApi(
            "https://unit.test/app/api/agent/channel/v1",
            OkHttpClient.Builder().addInterceptor(interceptor).build(),
        )
    }

    private class Harness(responses: List<Pair<Int, String>>, scopes: Set<String>) {
        val transport = FakeTransport(responses)
        var session: AgentSession? = AgentSession(
            accessToken = "dummy-access-token",
            refreshToken = "dummy-refresh-token",
            expiresAtEpochMs = Long.MAX_VALUE,
            linkId = "link-1",
            conversationId = "conversation-1",
            baselineSeq = 0L,
            scopes = scopes,
        )
        val core = VaultRepositoryCore(
            api = transport.api(),
            sessionProvider = { session },
            clock = { 1_000_000L },
        )
    }

    private val vaultScopes = GerinAgentContract.SCOPES + GerinAgentContract.VAULT_SCOPE
    private val unlockBody =
        """{"vaultToken":"dummy-vault-token","expiresIn":600,"expiresAt":"2026-12-23T01:00:00Z"}"""
    private val listBody =
        """{"credentials":[{"id":"cred-1","origin":"https://example.com","label":"Mail","username":"user@example.com","always":true,"automaticPaused":false}]}"""

    @Test
    fun `missing vault scope fails every operation before transport`() = runBlocking {
        val harness = Harness(emptyList(), GerinAgentContract.SCOPES)
        assertFalse(harness.core.checkScope())
        assertFalse(harness.core.unlock("dummy-account-password"))
        assertFalse(harness.core.list())
        assertNull(harness.core.save("https://example.com", "Mail", "u", "new-dummy-password"))
        assertFalse(harness.core.delete("cred-1"))
        assertFalse(harness.core.revoke("cred-1"))
        assertEquals(GerinVaultContract.VAULT_REPAIR_REQUIRED, harness.core.errorCode.value)
        assertTrue(harness.core.scopeRequired.value)
        assertTrue(harness.core.locked.value)
        assertTrue(harness.transport.requests.isEmpty())
    }

    @Test
    fun `scoped device lists with bearer only and no unlock`() = runBlocking {
        val harness = Harness(listOf(200 to listBody), vaultScopes)
        assertTrue(harness.core.checkScope())
        assertTrue(harness.transport.requests.isEmpty())
        assertTrue(harness.core.list())
        assertFalse(harness.core.locked.value)
        assertFalse(harness.core.scopeRequired.value)
        assertEquals(1, harness.core.credentials.value.size)
        val request = harness.transport.requests.single()
        assertEquals("GET", request.method)
        assertEquals("/app/api/agent/channel/v1/vault", request.path)
        assertEquals("Bearer dummy-access-token", request.authorization)
        assertNull(request.vaultToken)
    }

    @Test
    fun `save delete and revoke use bearer only`() = runBlocking {
        val harness = Harness(
            listOf(
                201 to """{"id":"cred-9"}""",
                200 to listBody,
                200 to """{"deleted":true}""",
                200 to listBody,
                200 to """{"revoked":true}""",
                200 to listBody,
            ),
            vaultScopes,
        )
        assertEquals("cred-9", harness.core.save("https://new.example.com", "New", "nu", "new-dummy-password"))
        assertTrue(harness.core.delete("cred-1"))
        assertTrue(harness.core.revoke("cred-1"))
        assertEquals(6, harness.transport.requests.size)
        harness.transport.requests.forEach { assertNull(it.vaultToken) }
        assertEquals("POST", harness.transport.requests[0].method)
        assertTrue(harness.transport.requests[0].body.contains("new-dummy-password"))
        assertEquals("DELETE", harness.transport.requests[2].method)
        assertEquals("POST", harness.transport.requests[4].method)
    }

    @Test
    fun `lock clears metadata but a scoped session can list again without unlock`() = runBlocking {
        val harness = Harness(listOf(200 to listBody, 200 to listBody), vaultScopes)
        assertTrue(harness.core.list())
        harness.core.lock()
        assertTrue(harness.core.locked.value)
        assertTrue(harness.core.credentials.value.isEmpty())
        assertTrue(harness.core.list())
        assertFalse(harness.core.locked.value)
        assertEquals(1, harness.core.credentials.value.size)
        assertEquals(2, harness.transport.requests.size)
        harness.transport.requests.forEach { assertNull(it.vaultToken) }
    }

    @Test
    fun `optional legacy unlock stays live but normal list still sends no token`() = runBlocking {
        val harness = Harness(listOf(200 to unlockBody, 200 to listBody, 200 to listBody), vaultScopes)
        assertTrue(harness.core.unlock("dummy-account-password", "123456"))
        assertTrue(harness.core.list())
        val unlock = harness.transport.requests[0]
        assertEquals("/app/api/agent/channel/v1/vault/unlock", unlock.path)
        assertTrue(unlock.body.contains("dummy-account-password"))
        assertTrue(unlock.body.contains("123456"))
        assertNull(unlock.vaultToken)
        harness.transport.requests.drop(1).forEach { assertNull(it.vaultToken) }
    }

    @Test
    fun `validation and server errors remain fail closed`() = runBlocking {
        val harness = Harness(listOf(401 to """{"error":{"code":"E_VAULT_LOCKED"}}"""), vaultScopes)
        assertNull(harness.core.save("http://insecure.example.com", "Mail", "u", "password"))
        assertEquals(GerinVaultContract.VAULT_INVALID_ORIGIN, harness.core.errorCode.value)
        assertFalse(harness.core.delete("../private"))
        assertEquals(GerinVaultContract.VAULT_INVALID_ID, harness.core.errorCode.value)
        assertTrue(harness.transport.requests.isEmpty())
        assertFalse(harness.core.list())
        assertEquals(GerinVaultContract.E_VAULT_LOCKED, harness.core.errorCode.value)
        assertTrue(harness.core.locked.value)
        assertTrue(harness.core.credentials.value.isEmpty())
    }

    @Test
    fun `lock during a suspended scope check cannot be undone`() = runBlocking {
        val harness = Harness(emptyList(), vaultScopes)
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val core = VaultRepositoryCore(
            api = harness.transport.api(),
            sessionProvider = {
                entered.complete(Unit)
                release.await()
                harness.session
            },
        )
        val checking = async { core.checkScope() }
        entered.await()
        core.lock()
        release.complete(Unit)
        assertFalse(checking.await())
        assertTrue(core.locked.value)
        assertTrue(core.credentials.value.isEmpty())
        assertTrue(harness.transport.requests.isEmpty())
    }

    @Test
    fun `missing agent session maps to not paired`() = runBlocking {
        val harness = Harness(emptyList(), vaultScopes)
        harness.session = null
        assertFalse(harness.core.list())
        assertEquals(GerinVaultContract.VAULT_NOT_PAIRED, harness.core.errorCode.value)
        assertTrue(harness.core.locked.value)
        assertTrue(harness.transport.requests.isEmpty())
    }
}
