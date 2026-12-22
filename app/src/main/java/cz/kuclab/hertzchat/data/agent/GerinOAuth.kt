package cz.kuclab.hertzchat.data.agent

import cz.kuclab.hertzchat.network.agent.GerinAgentContract
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

/** OAuth 2.1 public-client primitives; no client secret is ever created or stored. */
object GerinOAuth {
    private val random = SecureRandom()
    private val base64 = Base64.getUrlEncoder().withoutPadding()

    fun newCodeVerifier(): String = randomBytes(32).toBase64Url()

    fun newState(): String = randomBytes(24).toBase64Url()

    fun codeChallenge(verifier: String): String {
        require(verifier.length in 43..128) { "Invalid PKCE verifier length" }
        require(verifier.all { it.isLetterOrDigit() || it == '-' || it == '_' || it == '.' || it == '~' }) {
            "Invalid PKCE verifier alphabet"
        }
        val digest = MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(StandardCharsets.US_ASCII))
        return base64.encodeToString(digest)
    }

    fun sanitizeDeviceName(value: String): String {
        val clean = value.replace(Regex("[\\p{Cntrl}\\r\\n\\t]"), " ").trim().replace(Regex("\\s+"), " ")
        return clean.take(80).ifBlank { "Android" }
    }

    /**
     * Durry's published contract names the pairing-intent parameter only
     * semantically. `pairing_intent` is the current client assumption and is
     * covered by a contract test; it must be confirmed before production E2E.
     */
    fun authorizationUrl(
        pairingIntentId: String,
        verifier: String,
        state: String,
        scopes: Set<String> = GerinAgentContract.SCOPES,
    ): String {
        require(pairingIntentId.isNotBlank() && state.isNotBlank())
        require(scopes.isNotEmpty() && scopes.all { it.isNotBlank() })
        val query = linkedMapOf(
            "response_type" to "code",
            "client_id" to GerinAgentContract.CLIENT_ID,
            "redirect_uri" to GerinAgentContract.REDIRECT_URI,
            "scope" to scopes.joinToString(" "),
            "code_challenge" to codeChallenge(verifier),
            "code_challenge_method" to "S256",
            "state" to state,
            "pairing_intent" to pairingIntentId,
        )
        return GerinAgentContract.AUTHORIZE_URL + "?" + query.entries.joinToString("&") {
            "${it.key}=${urlEncode(it.value)}"
        }
    }

    fun accessTokenExpiring(expiresAtEpochMs: Long, nowEpochMs: Long, skewMs: Long = 30_000L): Boolean =
        nowEpochMs + skewMs >= expiresAtEpochMs

    /** Vault scope is present exactly when this pairing received explicit Vault consent. */
    fun vaultScopeConsistent(vaultRequested: Boolean, grantedScopes: Set<String>): Boolean =
        if (vaultRequested) {
            GerinAgentContract.VAULT_SCOPE in grantedScopes
        } else {
            GerinAgentContract.VAULT_SCOPE !in grantedScopes
        }

    fun constantTimeEquals(first: String, second: String): Boolean =
        MessageDigest.isEqual(first.toByteArray(StandardCharsets.UTF_8), second.toByteArray(StandardCharsets.UTF_8))

    /**
     * Fail-closed App Link parsing. Only the exact HTTPS callback is accepted;
     * tokens, verifier material, fragments and unexpected query fields are rejected.
     */
    fun parseCallback(
        scheme: String?,
        host: String?,
        path: String?,
        query: Map<String, String>,
        fragment: String?,
    ): OAuthCallback {
        if (!scheme.equals("https", ignoreCase = true) ||
            !host.equals("heygerin.com", ignoreCase = true) ||
            path != GerinAgentContract.CALLBACK_PATH ||
            !fragment.isNullOrEmpty()
        ) {
            throw OAuthCallbackException("Invalid OAuth callback origin")
        }
        val allowed = setOf("code", "state", "error", "error_description")
        if (query.keys.any { it !in allowed }) throw OAuthCallbackException("Unexpected OAuth callback field")
        if (query.keys.any { it in setOf("access_token", "refresh_token", "token", "code_verifier") }) {
            throw OAuthCallbackException("Token material is not allowed in callback")
        }
        // state is required on both success and error responses. Otherwise a
        // forged error callback could cancel an unrelated in-flight pairing.
        val state = query["state"]?.takeIf { it.isNotBlank() }
            ?: throw OAuthCallbackException("OAuth state is missing")
        val error = query["error"]
        if (error != null) return OAuthCallback.Error(error, state)
        val code = query["code"]?.takeIf { it.isNotBlank() }
            ?: throw OAuthCallbackException("Authorization code is missing")
        return OAuthCallback.Success(code, state)
    }

    private fun randomBytes(size: Int): ByteArray = ByteArray(size).also { random.nextBytes(it) }

    private fun ByteArray.toBase64Url(): String = base64.encodeToString(this)

    private fun urlEncode(value: String): String =
        URLEncoder.encode(value, StandardCharsets.UTF_8.name()).replace("+", "%20")
}

sealed interface OAuthCallback {
    data class Success(val code: String, val state: String) : OAuthCallback
    data class Error(val code: String, val state: String? = null) : OAuthCallback
}

class OAuthCallbackException(message: String) : Exception(message)
