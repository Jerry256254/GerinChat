package cz.kuclab.hertzchat.network.agent.features

import java.net.URI
import java.net.URISyntaxException

private val VAULT_CREDENTIAL_ID_REGEX = Regex("[A-Za-z0-9._-]{1,128}")

/**
 * Credential ids travel inside URL paths, so anything outside this conservative
 * set is rejected before it can reach the transport.
 */
fun isValidVaultCredentialId(value: String): Boolean =
    value.matches(VAULT_CREDENTIAL_ID_REGEX) && value != "." && value != ".."

/**
 * Exact HTTPS origin: scheme `https`, a host, an optional valid port, and no
 * userinfo, no path (not even "/"), no query and no fragment. IDN hosts must be
 * punycode-encoded; a plain HTTP origin, a path or a trailing slash is refused.
 */
fun isValidVaultOrigin(value: String): Boolean {
    if (value.isEmpty() || value != value.trim()) return false
    val uri = try {
        URI(value)
    } catch (error: URISyntaxException) {
        return false
    }
    if (uri.scheme != "https") return false
    if (uri.rawUserInfo != null) return false
    val host = uri.host ?: return false
    if (host.isBlank()) return false
    if (uri.port < -1 || uri.port == 0 || uri.port > 65535) return false
    if (!uri.rawPath.isNullOrEmpty()) return false
    if (uri.rawQuery != null) return false
    if (uri.rawFragment != null) return false
    return true
}
