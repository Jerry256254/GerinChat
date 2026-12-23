package cz.kuclab.hertzchat.data.agent.features

import cz.kuclab.hertzchat.data.agent.GerinAgentRepository
import cz.kuclab.hertzchat.network.agent.AgentSession
import cz.kuclab.hertzchat.network.agent.features.GerinVaultApi
import cz.kuclab.hertzchat.network.agent.features.VaultCredentialMetadata
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.StateFlow

/**
 * Public Vault backend for the UI.
 *
 * State (all immutable StateFlows):
 * - [credentials] — metadata only; existing passwords are never returned.
 * - [locked] — true until [unlock] succeeds; true again after [lock], token
 *   expiry, a link change or a server E_VAULT_LOCKED.
 * - [scopeRequired] — true when the agent session lacks the gerin.agent.vault
 *   scope; [errorCode] is then VAULT_REPAIR_REQUIRED and the UI must offer
 *   re-pairing with Vault consent before any vault call can succeed.
 * - [busy] — true while a call is in flight.
 * - [errorCode] — server codes (E_REAUTH_FAILED, E_TOTP_REQUIRED,
 *   E_TOTP_INVALID, E_RATE_LIMITED, E_VAULT_LOCKED) pass through unchanged;
 *   local codes are VAULT_REPAIR_REQUIRED, VAULT_NOT_PAIRED,
 *   VAULT_INVALID_ORIGIN, VAULT_INVALID_ID, VAULT_PASSWORD_REQUIRED,
 *   VAULT_NETWORK_ERROR, VAULT_CONTRACT_ERROR, VAULT_SESSION_ERROR,
 *   VAULT_REQUEST_FAILED.
 *
 * The vault token is held in memory only (bound to the current linkId, 10
 * minute expiry) and is never persisted or logged. Passwords and TOTP values
 * exist only as transient call arguments.
 */
@Singleton
class GerinVaultRepository @Inject constructor(
    agentRepository: GerinAgentRepository,
    api: GerinVaultApi,
) {
    private val core = VaultRepositoryCore(
        api = api,
        sessionProvider = {
            if (!agentRepository.hasSession()) {
                null
            } else {
                // Shared with chat: refresh locking and token rotation stay in
                // GerinAgentRepository; vault 401s never trigger an OAuth retry
                // because the vault calls happen outside this block.
                agentRepository.withFreshAgentSession { session -> session }
            }
        },
    )

    val credentials: StateFlow<List<VaultCredentialMetadata>> = core.credentials
    val locked: StateFlow<Boolean> = core.locked
    val scopeRequired: StateFlow<Boolean> = core.scopeRequired
    val busy: StateFlow<Boolean> = core.busy
    val errorCode: StateFlow<String?> = core.errorCode

    /** Returns true when the vault is unlocked; errorCode explains failures. */
    suspend fun unlock(password: String, totp: String? = null): Boolean =
        core.unlock(password, totp)

    /** Refreshes [credentials]. Returns false with errorCode set on failure. */
    suspend fun list(): Boolean = core.list()

    /** Saves a credential for an exact HTTPS origin. Returns the new id or null. */
    suspend fun save(origin: String, label: String, username: String, password: String): String? =
        core.save(origin, label, username, password)

    /** Deletes one credential (idempotent). */
    suspend fun delete(credentialId: String): Boolean = core.delete(credentialId)

    /** Disables automatic login for one credential without deleting it. */
    suspend fun revoke(credentialId: String): Boolean = core.revoke(credentialId)

    /** Locks the vault immediately and clears the in-memory token and metadata. */
    fun lock() = core.lock()

    /**
     * Narrow internal seam for the account repository's secret mutations
     * (connectors, calendar, gmail). The vault token never leaves the vault
     * core except as a block argument used immediately for the request header.
     */
    internal fun asAccountVaultAccess(): GerinAccountVaultAccess =
        object : GerinAccountVaultAccess {
            override suspend fun <T> withVaultToken(
                block: suspend (AgentSession, String) -> T,
            ): T? = core.withVaultToken(block)

            override val errorCode: StateFlow<String?>
                get() = this@GerinVaultRepository.errorCode
        }
}
