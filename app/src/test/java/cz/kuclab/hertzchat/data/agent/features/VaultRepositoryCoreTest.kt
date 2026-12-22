package cz.kuclab.hertzchat.data.agent.features

import cz.kuclab.hertzchat.network.agent.AgentSession
import cz.kuclab.hertzchat.network.agent.GerinAgentContract
import cz.kuclab.hertzchat.network.agent.features.GerinVaultApi
import cz.kuclab.hertzchat.network.agent.features.GerinVaultContract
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
        var now = 1_000_000L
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
            clock = { now },
        )
    }

    private val vaultScopes = GerinAgentContract.SCOPES + GerinAgentContract.VAULT_SCOPE
    private val unlockBody =
        """{"vaultToken":"dummy-vault-token","expiresIn":600,"expiresAt":"2026-12-23T01:00:00Z"}"""
    private val listBody =
        """{"credentials":[{"id":"cred-1","origin":"https://example.com","label":"Mail","username":"user@example.com","always":true,"automaticPaused":false}]}"""

    @Test
    fun `missing vault scope fails before any network call`() = runBlocking {
        val harness = Harness(emptyList(), GerinAgentContract.SCOPES)
        assertFalse(harness.core.unlock("dummy-account-password"))
        assertEquals(GerinVaultContract.VAULT_REPAIR_REQUIRED, harness.core.errorCode.value)
        assertTrue(harness.core.scopeRequired.value)
        assertTrue(harness.core.locked.value)
        assertTrue(harness.transport.requests.isEmpty())

        assertFalse(harness.core.list())
        assertNull(harness.core.save("https://example.com", "Mail", "u", "new-dummy-password"))
        assertFalse(harness.core.delete("cred-1"))
        assertFalse(harness.core.revoke("cred-1"))
        assertEquals(GerinVaultContract.VAULT_REPAIR_REQUIRED, harness.core.errorCode.value)
        assertTrue(harness.transport.requests.isEmpty())
    }

    @Test
    fun `unlock stores the token in memory and list sends it as a header`() = runBlocking {
        val harness = Harness(listOf(200 to unlockBody, 200 to listBody), vaultScopes)
        assertTrue(harness.core.unlock("dummy-account-password", "123456"))
        assertFalse(harness.core.locked.value)
        assertFalse(harness.core.scopeRequired.value)
        assertNull(harness.core.errorCode.value)
        assertEquals(2, harness.transport.requests.size)

        val unlockRequest = harness.transport.requests[0]
        assertEquals("POST", unlockRequest.method)
        assertEquals("/app/api/agent/channel/v1/vault/unlock", unlockRequest.path)
        assertEquals("Bearer dummy-access-token", unlockRequest.authorization)
        assertNull(unlockRequest.vaultToken)
        assertTrue(unlockRequest.body.contains("dummy-account-password"))
        assertTrue(unlockRequest.body.contains("123456"))

        val listRequest = harness.transport.requests[1]
        assertEquals("GET", listRequest.method)
        assertEquals("/app/api/agent/channel/v1/vault", listRequest.path)
        assertEquals("dummy-vault-token", listRequest.vaultToken)
        assertEquals(1, harness.core.credentials.value.size)
        assertEquals("cred-1", harness.core.credentials.value[0].id)
    }

    @Test
    fun `unlock surfaces totp errors and stays locked`() = runBlocking {
        val harness = Harness(
            listOf(401 to """{"error":{"code":"E_TOTP_REQUIRED"}}"""),
            vaultScopes,
        )
        assertFalse(harness.core.unlock("dummy-account-password", null))
        assertEquals(GerinVaultContract.E_TOTP_REQUIRED, harness.core.errorCode.value)
        assertTrue(harness.core.locked.value)
        // No token was stored: a follow-up list is refused locally, without network.
        assertFalse(harness.core.list())
        assertEquals(GerinVaultContract.E_VAULT_LOCKED, harness.core.errorCode.value)
        assertEquals(1, harness.transport.requests.size)
    }

    @Test
    fun `an expired token is cleared before the next request`() = runBlocking {
        val harness = Harness(listOf(200 to unlockBody, 200 to listBody), vaultScopes)
        assertTrue(harness.core.unlock("dummy-account-password"))
        assertEquals(2, harness.transport.requests.size)
        harness.now += 601_000L
        assertFalse(harness.core.list())
        assertTrue(harness.core.locked.value)
        assertEquals(GerinVaultContract.E_VAULT_LOCKED, harness.core.errorCode.value)
        assertTrue(harness.core.credentials.value.isEmpty())
        assertEquals(2, harness.transport.requests.size)
    }

    @Test
    fun `a link change clears the token before the next request`() = runBlocking {
        val harness = Harness(listOf(200 to unlockBody, 200 to listBody), vaultScopes)
        assertTrue(harness.core.unlock("dummy-account-password"))
        harness.session = harness.session!!.copy(linkId = "link-2")
        assertFalse(harness.core.list())
        assertTrue(harness.core.locked.value)
        assertEquals(GerinVaultContract.E_VAULT_LOCKED, harness.core.errorCode.value)
        assertEquals(2, harness.transport.requests.size)
    }

    @Test
    fun `a server E_VAULT_LOCKED clears the token and the metadata`() = runBlocking {
        val harness = Harness(
            listOf(
                200 to unlockBody,
                200 to listBody,
                401 to """{"error":{"code":"E_VAULT_LOCKED"}}""",
            ),
            vaultScopes,
        )
        assertTrue(harness.core.unlock("dummy-account-password"))
        assertEquals(1, harness.core.credentials.value.size)
        assertFalse(harness.core.list())
        assertTrue(harness.core.locked.value)
        assertEquals(GerinVaultContract.E_VAULT_LOCKED, harness.core.errorCode.value)
        assertTrue(harness.core.credentials.value.isEmpty())
        // The token is gone: the next list is refused locally.
        assertFalse(harness.core.list())
        assertEquals(3, harness.transport.requests.size)
    }

    @Test
    fun `a revoked agent link clears the vault token and metadata`() = runBlocking {
        val harness = Harness(
            listOf(
                200 to unlockBody,
                200 to listBody,
                401 to """{"error":{"code":"E_LINK_REVOKED"}}""",
            ),
            vaultScopes,
        )
        assertTrue(harness.core.unlock("dummy-account-password"))
        assertEquals(1, harness.core.credentials.value.size)
        assertFalse(harness.core.list())
        assertTrue(harness.core.locked.value)
        assertEquals("E_LINK_REVOKED", harness.core.errorCode.value)
        assertTrue(harness.core.credentials.value.isEmpty())
        assertFalse(harness.core.list())
        assertEquals(3, harness.transport.requests.size)
    }

    @Test
    fun `lock clears the token and blocks further requests`() = runBlocking {
        val harness = Harness(listOf(200 to unlockBody, 200 to listBody), vaultScopes)
        assertTrue(harness.core.unlock("dummy-account-password"))
        harness.core.lock()
        assertTrue(harness.core.locked.value)
        assertTrue(harness.core.credentials.value.isEmpty())
        assertNull(harness.core.errorCode.value)
        assertFalse(harness.core.list())
        assertEquals(GerinVaultContract.E_VAULT_LOCKED, harness.core.errorCode.value)
        assertEquals(2, harness.transport.requests.size)
    }

    @Test
    fun `save validates the origin before any network call`() = runBlocking {
        val harness = Harness(listOf(200 to unlockBody, 200 to listBody), vaultScopes)
        assertTrue(harness.core.unlock("dummy-account-password"))
        val before = harness.transport.requests.size
        assertNull(harness.core.save("http://insecure.example.com", "Mail", "u", "new-dummy-password"))
        assertEquals(GerinVaultContract.VAULT_INVALID_ORIGIN, harness.core.errorCode.value)
        assertNull(harness.core.save("https://example.com/path", "Mail", "u", "new-dummy-password"))
        assertEquals(GerinVaultContract.VAULT_INVALID_ORIGIN, harness.core.errorCode.value)
        assertEquals(before, harness.transport.requests.size)
    }

    @Test
    fun `save posts the credential and refreshes the metadata`() = runBlocking {
        val harness = Harness(
            listOf(
                200 to unlockBody,
                200 to listBody,
                201 to """{"id":"cred-9"}""",
                200 to """{"credentials":[{"id":"cred-1","origin":"https://example.com","label":"Mail","username":"user@example.com","always":true,"automaticPaused":false},{"id":"cred-9","origin":"https://new.example.com","label":"New","username":"nu","always":false,"automaticPaused":true}]}""",
            ),
            vaultScopes,
        )
        assertTrue(harness.core.unlock("dummy-account-password"))
        val id = harness.core.save("https://new.example.com", "New", "nu", "new-dummy-password")
        assertEquals("cred-9", id)
        val saveRequest = harness.transport.requests[2]
        assertEquals("POST", saveRequest.method)
        assertEquals("/app/api/agent/channel/v1/vault", saveRequest.path)
        assertEquals("dummy-vault-token", saveRequest.vaultToken)
        assertTrue(saveRequest.body.contains("\"origin\":\"https://new.example.com\""))
        assertTrue(saveRequest.body.contains("\"password\":\"new-dummy-password\""))
        assertEquals(2, harness.core.credentials.value.size)
        assertNull(harness.core.errorCode.value)
    }

    @Test
    fun `delete and revoke validate ids before any network call`() = runBlocking {
        val harness = Harness(listOf(200 to unlockBody, 200 to listBody), vaultScopes)
        assertTrue(harness.core.unlock("dummy-account-password"))
        val before = harness.transport.requests.size
        assertFalse(harness.core.delete("../private"))
        assertEquals(GerinVaultContract.VAULT_INVALID_ID, harness.core.errorCode.value)
        assertFalse(harness.core.revoke("a b"))
        assertEquals(GerinVaultContract.VAULT_INVALID_ID, harness.core.errorCode.value)
        assertEquals(before, harness.transport.requests.size)
    }

    @Test
    fun `delete is idempotent and revoke keeps the vault unlocked`() = runBlocking {
        val harness = Harness(
            listOf(
                200 to unlockBody,
                200 to listBody,
                200 to """{"deleted":true}""",
                200 to listBody,
                200 to """{"deleted":true}""",
                200 to listBody,
                200 to """{"revoked":true}""",
                200 to listBody,
            ),
            vaultScopes,
        )
        assertTrue(harness.core.unlock("dummy-account-password"))
        assertTrue(harness.core.delete("cred-1"))
        assertTrue(harness.core.delete("cred-1"))
        assertTrue(harness.core.revoke("cred-1"))
        assertFalse(harness.core.locked.value)
        assertNull(harness.core.errorCode.value)
        val calls = harness.transport.requests.map { it.method to it.path }
        assertEquals("DELETE" to "/app/api/agent/channel/v1/vault/cred-1", calls[2])
        assertEquals("DELETE" to "/app/api/agent/channel/v1/vault/cred-1", calls[4])
        assertEquals("POST" to "/app/api/agent/channel/v1/vault/cred-1/revoke", calls[6])
    }

    @Test
    fun `the token lifetime is capped at 600 seconds even when the response asks for longer`() = runBlocking {
        val harness = Harness(
            listOf(
                200 to """{"vaultToken":"dummy-vault-token","expiresIn":99999,"expiresAt":"2099-01-01T00:00:00Z"}""",
                200 to listBody,
            ),
            vaultScopes,
        )
        assertTrue(harness.core.unlock("dummy-account-password"))
        assertEquals(2, harness.transport.requests.size)
        // 601s later the token must be dead despite expiresIn:99999 and a far-future expiresAt.
        harness.now += 601_000L
        assertFalse(harness.core.list())
        assertTrue(harness.core.locked.value)
        assertEquals(GerinVaultContract.E_VAULT_LOCKED, harness.core.errorCode.value)
        assertEquals(2, harness.transport.requests.size)
    }

    @Test
    fun `re-unlock after lock works with the advanced generation`() = runBlocking {
        val harness = Harness(
            listOf(
                200 to unlockBody,
                200 to listBody,
                200 to unlockBody,
                200 to listBody,
            ),
            vaultScopes,
        )
        assertTrue(harness.core.unlock("dummy-account-password"))
        harness.core.lock()
        assertTrue(harness.core.locked.value)
        assertTrue(harness.core.unlock("dummy-account-password"))
        assertFalse(harness.core.locked.value)
        assertEquals(1, harness.core.credentials.value.size)
        assertEquals(4, harness.transport.requests.size)
    }

    @Test
    fun `a missing agent session maps to not paired and clears the token`() = runBlocking {
        val harness = Harness(listOf(200 to unlockBody, 200 to listBody), vaultScopes)
        assertTrue(harness.core.unlock("dummy-account-password"))
        harness.session = null // e.g. the agent link was revoked
        assertFalse(harness.core.list())
        assertEquals(GerinVaultContract.VAULT_NOT_PAIRED, harness.core.errorCode.value)
        assertTrue(harness.core.locked.value)
        assertTrue(harness.core.credentials.value.isEmpty())
        assertEquals(2, harness.transport.requests.size)
    }
}
