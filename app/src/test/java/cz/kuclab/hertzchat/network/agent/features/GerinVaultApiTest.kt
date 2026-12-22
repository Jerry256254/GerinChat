package cz.kuclab.hertzchat.network.agent.features

import cz.kuclab.hertzchat.network.agent.AgentApiException
import cz.kuclab.hertzchat.network.agent.AgentContractException
import java.time.Instant
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class GerinVaultApiTest {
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

    private fun transport(vararg responses: Pair<Int, String>) = FakeTransport(responses.toList())

    @Test
    fun `unlock posts password and totp with bearer only`() = runBlocking {
        val transport = transport(
            200 to """{"vaultToken":"dummy-vault-token","expiresIn":600,"expiresAt":"2026-12-23T01:00:00Z"}""",
        )
        val result = transport.api().unlock("access-token", "dummy-account-password", "123456")
        val request = transport.requests.single()
        assertEquals("POST", request.method)
        assertEquals("/app/api/agent/channel/v1/vault/unlock", request.path)
        assertEquals("Bearer access-token", request.authorization)
        assertNull(request.vaultToken)
        assertTrue(request.body.contains("\"password\":\"dummy-account-password\""))
        assertTrue(request.body.contains("\"totp\":\"123456\""))
        assertEquals("dummy-vault-token", result.vaultToken)
        assertEquals(600L, result.expiresInSeconds)
        assertEquals(
            Instant.parse("2026-12-23T01:00:00Z").toEpochMilli(),
            result.expiresAtEpochMs,
        )
    }

    @Test
    fun `unlock omits totp when it is null`() = runBlocking {
        val transport = transport(200 to """{"vaultToken":"dummy-vault-token","expiresIn":600}""")
        transport.api().unlock("access-token", "dummy-account-password", null)
        val body = transport.requests.single().body
        assertTrue(body.contains("\"password\":\"dummy-account-password\""))
        assertTrue(!body.contains("totp"))
    }

    @Test
    fun `unlock surfaces the contract error codes`() = runBlocking {
        listOf(
            401 to GerinVaultContract.E_REAUTH_FAILED,
            401 to GerinVaultContract.E_TOTP_REQUIRED,
            401 to GerinVaultContract.E_TOTP_INVALID,
            429 to GerinVaultContract.E_RATE_LIMITED,
        ).forEach { (status, code) ->
            val transport = transport(status to """{"error":{"code":"$code"}}""")
            try {
                transport.api().unlock("access-token", "dummy-account-password", null)
                fail("accepted $code")
            } catch (expected: AgentApiException) {
                assertEquals(status, expected.httpStatus)
                assertEquals(code, expected.code)
            }
        }
    }

    @Test
    fun `unlock rejects missing or invalid expiry`() = runBlocking {
        listOf(
            """{"vaultToken":"dummy-vault-token"}""",
            """{"vaultToken":"dummy-vault-token","expiresIn":0}""",
            """{"expiresIn":600}""",
        ).forEach { body ->
            val transport = transport(200 to body)
            try {
                transport.api().unlock("access-token", "dummy-account-password", null)
                fail("accepted invalid unlock body: $body")
            } catch (expected: AgentContractException) {
                // expected
            }
        }
    }

    @Test
    fun `list sends bearer and vault token headers and parses metadata only`() = runBlocking {
        val transport = transport(
            200 to """{"credentials":[{"id":"cred-1","origin":"https://example.com","label":"Mail","username":"user@example.com","always":true,"automaticPaused":false}]}""",
        )
        val credentials = transport.api().list("access-token", "dummy-vault-token")
        val request = transport.requests.single()
        assertEquals("GET", request.method)
        assertEquals("/app/api/agent/channel/v1/vault", request.path)
        assertEquals("Bearer access-token", request.authorization)
        assertEquals("dummy-vault-token", request.vaultToken)
        assertEquals(1, credentials.size)
        val credential = credentials[0]
        assertEquals("cred-1", credential.id)
        assertEquals("https://example.com", credential.origin)
        assertEquals("Mail", credential.label)
        assertEquals("user@example.com", credential.username)
        assertTrue(credential.always)
        assertTrue(!credential.automaticPaused)
    }

    @Test
    fun `json null optional vault metadata stays absent`() = runBlocking {
        val transport = transport(
            200 to """{"credentials":[{"id":"cred-1","origin":"https://example.com","label":null,"username":null,"always":false,"automaticPaused":false}]}""",
        )
        val credential = transport.api().list("access-token", "dummy-vault-token").single()
        assertNull(credential.label)
        assertNull(credential.username)
    }

    @Test
    fun `json null expiresAt uses the expiresIn fallback`() = runBlocking {
        val transport = transport(
            200 to """{"vaultToken":"dummy-vault-token","expiresIn":600,"expiresAt":null}""",
        )
        val result = transport.api().unlock("access-token", "dummy-account-password", null)
        assertNull(result.expiresAtEpochMs)
        assertEquals(600L, result.expiresInSeconds)
    }

    @Test
    fun `unlock rejects any password field in the response`() = runBlocking {
        listOf(
            """{"vaultToken":"dummy-vault-token","expiresIn":600,"password":"leak"}""",
            """{"vaultToken":"dummy-vault-token","expiresIn":600,"nested":{"passwordHash":"leak"}}""",
        ).forEach { body ->
            val transport = transport(200 to body)
            try {
                transport.api().unlock("access-token", "dummy-account-password", null)
                fail("accepted password field in unlock response: $body")
            } catch (expected: AgentContractException) {
                // expected
            }
        }
    }

    @Test
    fun `list rejects any password field in metadata`() = runBlocking {
        listOf(
            """{"credentials":[{"id":"cred-1","origin":"https://example.com","label":"Mail","username":"u","always":true,"automaticPaused":false,"password":"leak"}]}""",
            """{"credentials":[{"id":"cred-1","origin":"https://example.com","label":"Mail","username":"u","always":true,"automaticPaused":false,"passwordHash":"leak"}]}""",
            """{"credentials":[{"id":"cred-1","origin":"https://example.com","label":"Mail","username":"u","always":true,"automaticPaused":false,"nested":{"oldPassword":"leak"}}]}""",
        ).forEach { body ->
            val transport = transport(200 to body)
            try {
                transport.api().list("access-token", "dummy-vault-token")
                fail("accepted password field: $body")
            } catch (expected: AgentContractException) {
                // expected
            }
        }
    }

    @Test
    fun `list surfaces E_VAULT_LOCKED`() = runBlocking {
        val transport = transport(401 to """{"error":{"code":"E_VAULT_LOCKED"}}""")
        try {
            transport.api().list("access-token", "stale-token")
            fail("accepted locked vault")
        } catch (expected: AgentApiException) {
            assertEquals(401, expected.httpStatus)
            assertEquals(GerinVaultContract.E_VAULT_LOCKED, expected.code)
        }
    }

    @Test
    fun `save posts the new credential and requires HTTP 201`() = runBlocking {
        val transport = transport(201 to """{"id":"cred-9"}""")
        val id = transport.api().save(
            "access-token",
            "dummy-vault-token",
            "https://example.com",
            "Mail",
            "user@example.com",
            "new-dummy-password",
        )
        assertEquals("cred-9", id)
        val request = transport.requests.single()
        assertEquals("POST", request.method)
        assertEquals("/app/api/agent/channel/v1/vault", request.path)
        assertEquals("Bearer access-token", request.authorization)
        assertEquals("dummy-vault-token", request.vaultToken)
        assertTrue(request.body.contains("\"origin\":\"https://example.com\""))
        assertTrue(request.body.contains("\"label\":\"Mail\""))
        assertTrue(request.body.contains("\"username\":\"user@example.com\""))
        assertTrue(request.body.contains("\"password\":\"new-dummy-password\""))
    }

    @Test
    fun `save rejects a non 201 status even with a valid body`() = runBlocking {
        val transport = transport(200 to """{"id":"cred-9"}""")
        try {
            transport.api().save(
                "access-token",
                "dummy-vault-token",
                "https://example.com",
                "Mail",
                "u",
                "new-dummy-password",
            )
            fail("accepted wrong save status")
        } catch (expected: AgentContractException) {
            assertEquals("Vault save expected HTTP 201", expected.message)
        }
    }

    @Test
    fun `save rejects invalid origins before the transport`() = runBlocking {
        listOf(
            "http://example.com",
            "https://example.com/",
            "https://example.com/path",
            "https://example.com?x=1",
            "https://example.com#frag",
            "https://user@example.com",
        ).forEach { origin ->
            val transport = transport(201 to """{"id":"cred-9"}""")
            try {
                transport.api().save(
                    "access-token",
                    "dummy-vault-token",
                    origin,
                    "Mail",
                    "u",
                    "new-dummy-password",
                )
                fail("accepted origin $origin")
            } catch (expected: IllegalArgumentException) {
                // expected
            }
            assertEquals(0, transport.requests.size)
        }
    }

    @Test
    fun `delete is idempotent and confirms the deletion`() = runBlocking {
        val transport = transport(
            200 to """{"deleted":true}""",
            200 to """{"deleted":true}""",
        )
        val api = transport.api()
        api.delete("access-token", "dummy-vault-token", "cred-1")
        api.delete("access-token", "dummy-vault-token", "cred-1")
        assertEquals(2, transport.requests.size)
        transport.requests.forEach { request ->
            assertEquals("DELETE", request.method)
            assertEquals("/app/api/agent/channel/v1/vault/cred-1", request.path)
            assertEquals("dummy-vault-token", request.vaultToken)
        }
    }

    @Test
    fun `delete rejects an unconfirmed body`() = runBlocking {
        val transport = transport(200 to """{"deleted":false}""")
        try {
            transport.api().delete("access-token", "dummy-vault-token", "cred-1")
            fail("accepted unconfirmed delete")
        } catch (expected: AgentContractException) {
            // expected
        }
    }

    @Test
    fun `revoke posts to the credential revoke path with an empty body`() = runBlocking {
        val transport = transport(200 to """{"revoked":true}""")
        transport.api().revoke("access-token", "dummy-vault-token", "cred-1")
        val request = transport.requests.single()
        assertEquals("POST", request.method)
        assertEquals("/app/api/agent/channel/v1/vault/cred-1/revoke", request.path)
        assertEquals("dummy-vault-token", request.vaultToken)
        assertEquals("", request.body)
    }

    @Test
    fun `revoke rejects an unconfirmed body`() = runBlocking {
        val transport = transport(200 to """{"revoked":false}""")
        try {
            transport.api().revoke("access-token", "dummy-vault-token", "cred-1")
            fail("accepted unconfirmed revoke")
        } catch (expected: AgentContractException) {
            // expected
        }
    }

    @Test
    fun `unsafe credential ids never reach the transport`() = runBlocking {
        listOf("../private", "a/b", ".", "..", "a b").forEach { id ->
            val transport = transport(200 to """{"deleted":true}""", 200 to """{"revoked":true}""")
            try {
                transport.api().delete("access-token", "dummy-vault-token", id)
                fail("accepted unsafe delete id $id")
            } catch (expected: IllegalArgumentException) {
                // expected
            }
            try {
                transport.api().revoke("access-token", "dummy-vault-token", id)
                fail("accepted unsafe revoke id $id")
            } catch (expected: IllegalArgumentException) {
                // expected
            }
            assertEquals(0, transport.requests.size)
        }
    }

    @Test
    fun `create delete and revoke reject password fields in their responses`() = runBlocking {
        val saveTransport = transport(201 to """{"id":"cred-9","password":"leak"}""")
        try {
            saveTransport.api().save(
                "access-token",
                "dummy-vault-token",
                "https://example.com",
                "Mail",
                "u",
                "new-dummy-password",
            )
            fail("accepted password field in create response")
        } catch (expected: AgentContractException) {
            // expected
        }
        val deleteTransport = transport(200 to """{"deleted":true,"oldPassword":"leak"}""")
        try {
            deleteTransport.api().delete("access-token", "dummy-vault-token", "cred-1")
            fail("accepted password field in delete response")
        } catch (expected: AgentContractException) {
            // expected
        }
        val revokeTransport = transport(200 to """{"revoked":true,"nested":{"password":"leak"}}""")
        try {
            revokeTransport.api().revoke("access-token", "dummy-vault-token", "cred-1")
            fail("accepted password field in revoke response")
        } catch (expected: AgentContractException) {
            // expected
        }
    }

    @Test
    fun `plain http base urls are refused`() {
        try {
            GerinVaultApi("http://unit.test", OkHttpClient())
            fail("accepted plain http")
        } catch (expected: IllegalArgumentException) {
            // expected
        }
    }
}
