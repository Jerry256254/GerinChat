package cz.kuclab.hertzchat.network.agent.features

import cz.kuclab.hertzchat.network.agent.GerinAgentContract

/**
 * Vault channel-v1 contract values. Live base URL:
 * https://heygerin.com/app/api/agent/channel/v1 (GerinAgentContract.BASE_URL + CHANNEL_BASE_PATH).
 */
object GerinVaultContract {
    const val VAULT_PATH = "/vault"
    const val UNLOCK_PATH = "/vault/unlock"
    const val REVOKE_SUFFIX = "/revoke"
    const val TOKEN_HEADER = "X-Gerin-Vault-Token"

    /** Contract lifetime (expiresIn:600). The client never keeps a token longer, even if asked. */
    const val MAX_TOKEN_LIFETIME_SECONDS = 600L

    /** Required OAuth scope; the single source of truth is GerinAgentContract. */
    const val REQUIRED_SCOPE = GerinAgentContract.VAULT_SCOPE

    // Server error codes (HTTP status in parentheses). Passed through to the UI unchanged.
    const val E_REAUTH_FAILED = "E_REAUTH_FAILED" // 401
    const val E_TOTP_REQUIRED = "E_TOTP_REQUIRED" // 401
    const val E_TOTP_INVALID = "E_TOTP_INVALID" // 401
    const val E_RATE_LIMITED = "E_RATE_LIMITED" // 429
    const val E_VAULT_LOCKED = "E_VAULT_LOCKED" // 401

    // Local UI error codes produced without any vault network call.
    const val VAULT_REPAIR_REQUIRED = "VAULT_REPAIR_REQUIRED"
    const val VAULT_NOT_PAIRED = "VAULT_NOT_PAIRED"
    const val VAULT_INVALID_ORIGIN = "VAULT_INVALID_ORIGIN"
    const val VAULT_INVALID_ID = "VAULT_INVALID_ID"
    const val VAULT_PASSWORD_REQUIRED = "VAULT_PASSWORD_REQUIRED"
    const val VAULT_NETWORK_ERROR = "VAULT_NETWORK_ERROR"
    const val VAULT_CONTRACT_ERROR = "VAULT_CONTRACT_ERROR"
    const val VAULT_SESSION_ERROR = "VAULT_SESSION_ERROR"
    const val VAULT_REQUEST_FAILED = "VAULT_REQUEST_FAILED"
}

/**
 * Metadata only. The stored credential password never exists in this model and
 * the response parser rejects any password-shaped field before mapping.
 */
data class VaultCredentialMetadata(
    val id: String,
    val origin: String,
    val label: String?,
    val username: String?,
    val always: Boolean,
    val automaticPaused: Boolean,
)

data class VaultUnlockResult(
    val vaultToken: String,
    val expiresInSeconds: Long,
    val expiresAtEpochMs: Long?,
)
