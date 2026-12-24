package cz.kuclab.hertzchat.data.agent.features

import cz.kuclab.hertzchat.data.agent.GerinAgentRepository
import cz.kuclab.hertzchat.network.agent.features.GerinVaultApi
import cz.kuclab.hertzchat.network.agent.features.VaultCredentialMetadata
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.StateFlow

/**
 * Public Vault backend for the native UI.
 *
 * Normal list/save/delete/revoke calls use only the fresh paired Bearer
 * credential with gerin.agent.vault scope. They never require a password,
 * TOTP or X-Gerin-Vault-Token. Existing passwords are never returned.
 *
 * [scopeRequired] means the link must be paired again with vault consent.
 * [unlock] remains only as an optional compatibility/step-up API for older
 * flows; the native account screens do not call it.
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
                agentRepository.withFreshAgentSession { session -> session }
            }
        },
    )

    val credentials: StateFlow<List<VaultCredentialMetadata>> = core.credentials
    val locked: StateFlow<Boolean> = core.locked
    val scopeRequired: StateFlow<Boolean> = core.scopeRequired
    val busy: StateFlow<Boolean> = core.busy
    val errorCode: StateFlow<String?> = core.errorCode

    /** Optional legacy/step-up unlock; not used by routine native operations. */
    suspend fun unlock(password: String, totp: String? = null): Boolean =
        core.unlock(password, totp)

    /** Checks vault scope locally without a vault network call. */
    suspend fun checkScope(): Boolean = core.checkScope()

    /** Refreshes [credentials] with the paired Bearer credential. */
    suspend fun list(): Boolean = core.list()

    /** Saves a credential for an exact HTTPS origin. Returns the new id or null. */
    suspend fun save(origin: String, label: String, username: String, password: String): String? =
        core.save(origin, label, username, password)

    /** Deletes one credential (idempotent). */
    suspend fun delete(credentialId: String): Boolean = core.delete(credentialId)

    /** Disables automatic login for one credential without deleting it. */
    suspend fun revoke(credentialId: String): Boolean = core.revoke(credentialId)

    /** Clears private in-memory state on logout or a new pairing. */
    fun lock() = core.lock()
}
