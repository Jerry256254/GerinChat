package cz.kuclab.hertzchat.data.agent

import cz.kuclab.hertzchat.network.agent.GerinAgentContract
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GerinOAuthTest {
    @Test
    fun `PKCE matches RFC 7636 S256 example`() {
        val verifier = "dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"
        assertEquals("E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM", GerinOAuth.codeChallenge(verifier))
    }

    @Test
    fun `fresh verifier and state are high entropy and distinct`() {
        val first = GerinOAuth.newCodeVerifier()
        val second = GerinOAuth.newCodeVerifier()
        assertEquals(43, first.length)
        assertTrue(first.matches(Regex("[A-Za-z0-9_-]+")))
        assertNotEquals(first, second)
        assertNotEquals(GerinOAuth.newState(), GerinOAuth.newState())
    }

    @Test
    fun `authorize URL has public client PKCE and no device or verifier leakage`() {
        val verifier = GerinOAuth.newCodeVerifier()
        val url = GerinOAuth.authorizationUrl("pairing-id", verifier, "state-id")
        val query = url.substringAfter('?').split('&').associate { part ->
            val key = part.substringBefore('=')
            val value = URLDecoder.decode(part.substringAfter('='), StandardCharsets.UTF_8.name())
            key to value
        }
        assertEquals("code", query["response_type"])
        assertEquals(GerinAgentContract.CLIENT_ID, query["client_id"])
        assertEquals(GerinAgentContract.REDIRECT_URI, query["redirect_uri"])
        assertEquals("S256", query["code_challenge_method"])
        assertEquals(GerinOAuth.codeChallenge(verifier), query["code_challenge"])
        assertEquals("state-id", query["state"])
        assertEquals("pairing-id", query["pairing_intent"])
        assertEquals(GerinAgentContract.SCOPES, query["scope"].orEmpty().split(' ').toSet())
        assertFalse(url.contains(verifier))
        assertFalse(url.contains("device_name"))
    }

    @Test
    fun `vault scope requires explicit request and matching consent`() {
        val requested = GerinAgentContract.SCOPES + GerinAgentContract.VAULT_SCOPE
        val url = GerinOAuth.authorizationUrl("pairing-id", GerinOAuth.newCodeVerifier(), "state-id", requested)
        val scope = url.substringAfter('?').split('&').first { it.startsWith("scope=") }
            .substringAfter('=')
            .let { URLDecoder.decode(it, StandardCharsets.UTF_8.name()) }
        assertEquals(requested, scope.split(' ').toSet())
        assertTrue(GerinOAuth.vaultScopeConsistent(true, requested))
        assertFalse(GerinOAuth.vaultScopeConsistent(false, requested))
        assertFalse(GerinOAuth.vaultScopeConsistent(true, GerinAgentContract.SCOPES))
        assertTrue(GerinOAuth.vaultScopeConsistent(false, GerinAgentContract.SCOPES))
    }

    @Test
    fun `exact HTTPS App Link callback succeeds`() {
        val result = GerinOAuth.parseCallback(
            "https",
            "heygerin.com",
            GerinAgentContract.CALLBACK_PATH,
            mapOf("code" to "one-time-code", "state" to "state"),
            null,
        )
        assertEquals(OAuthCallback.Success("one-time-code", "state"), result)
    }

    @Test
    fun `callback rejects wrong origins fragments and token fields`() {
        val valid = mapOf("code" to "code", "state" to "state")
        val cases = listOf(
            arrayOf("http", "heygerin.com", GerinAgentContract.CALLBACK_PATH, null),
            arrayOf("https", "heygerin.com.evil.example", GerinAgentContract.CALLBACK_PATH, null),
            arrayOf("https", "heygerin.com", "/app/link/other", null),
            arrayOf("https", "heygerin.com", GerinAgentContract.CALLBACK_PATH, "fragment"),
        )
        cases.forEach { (scheme, host, path, fragment) ->
            try {
                GerinOAuth.parseCallback(scheme, host, path, valid, fragment)
                throw AssertionError("accepted invalid callback $scheme $host $path $fragment")
            } catch (expected: OAuthCallbackException) {
                // expected
            }
        }
        try {
            GerinOAuth.parseCallback(
                "https", "heygerin.com", GerinAgentContract.CALLBACK_PATH,
                valid + ("access_token" to "secret"), null,
            )
            throw AssertionError("accepted token in callback")
        } catch (expected: OAuthCallbackException) {
            // expected
        }
    }

    @Test
    fun `error callbacks carry and require the pairing state`() {
        val result = GerinOAuth.parseCallback(
            "https",
            "heygerin.com",
            GerinAgentContract.CALLBACK_PATH,
            mapOf("error" to "access_denied", "state" to "state"),
            null,
        )
        assertEquals(OAuthCallback.Error("access_denied", "state"), result)
        try {
            GerinOAuth.parseCallback(
                "https",
                "heygerin.com",
                GerinAgentContract.CALLBACK_PATH,
                mapOf("error" to "access_denied"),
                null,
            )
            throw AssertionError("accepted error callback without state")
        } catch (expected: OAuthCallbackException) {
            // expected
        }
    }

    @Test
    fun `token expiry uses a refresh skew and device names are bounded`() {
        assertTrue(GerinOAuth.accessTokenExpiring(1_000L, 1_000L))
        assertFalse(GerinOAuth.accessTokenExpiring(100_000L, 1_000L))
        assertEquals(80, GerinOAuth.sanitizeDeviceName("x".repeat(200)).length)
        assertEquals("Android", GerinOAuth.sanitizeDeviceName(" \n\t "))
    }
}
