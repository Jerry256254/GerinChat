package cz.kuclab.hertzchat.data.agent.features

import cz.kuclab.hertzchat.data.agent.NotPairedException
import cz.kuclab.hertzchat.network.agent.AgentApiException
import cz.kuclab.hertzchat.network.agent.AgentContractException
import cz.kuclab.hertzchat.network.agent.AgentSession
import cz.kuclab.hertzchat.network.agent.GerinAgentContract
import cz.kuclab.hertzchat.network.agent.features.AgentScopeException
import cz.kuclab.hertzchat.network.agent.features.GerinVaultApi
import cz.kuclab.hertzchat.network.agent.features.GerinVaultContract
import cz.kuclab.hertzchat.network.agent.features.VaultCredentialMetadata
import cz.kuclab.hertzchat.network.agent.features.isValidVaultCredentialId
import cz.kuclab.hertzchat.network.agent.features.isValidVaultOrigin
import java.io.IOException
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private val VAULT_LINK_REVOKED_CODES = setOf(
    "E_LINK_REVOKED",
    "E_REFRESH_REUSED",
    "E_REFRESH_TOKEN_REUSED",
    "E_TOKEN_FAMILY_REVOKED",
    "invalid_grant",
)

/**
 * Vault feature logic with an injectable session provider and clock so every
 * flow is JVM-testable. The vault token lives only in this object's memory: it
 * is never persisted, never logged, and is bound to one linkId plus an expiry.
 * Account passwords, TOTP values and new credential passwords exist only as
 * transient call arguments and request bodies.
 */
internal class VaultRepositoryCore(
    private val api: GerinVaultApi,
    private val sessionProvider: suspend () -> AgentSession?,
    private val clock: () -> Long = { System.currentTimeMillis() },
) {
    private val mutex = Mutex()

    private val _credentials = MutableStateFlow<List<VaultCredentialMetadata>>(emptyList())
    val credentials: StateFlow<List<VaultCredentialMetadata>> = _credentials.asStateFlow()
    private val _locked = MutableStateFlow(true)
    val locked: StateFlow<Boolean> = _locked.asStateFlow()
    private val _scopeRequired = MutableStateFlow(false)
    val scopeRequired: StateFlow<Boolean> = _scopeRequired.asStateFlow()
    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()
    private val _errorCode = MutableStateFlow<String?>(null)
    val errorCode: StateFlow<String?> = _errorCode.asStateFlow()

    // In-memory only. Never written to prefs, Room, logs or any other sink.
    private var vaultToken: String? = null
    private var vaultTokenLinkId: String? = null
    private var vaultTokenExpiresAtMs: Long = 0L

    // Atomic because lock() intentionally runs outside the mutex.
    private val lockGeneration = AtomicLong(0L)

    /** Instant local lock; in-flight calls discard their results via the generation check. */
    fun lock() {
        lockGeneration.incrementAndGet()
        clearToken()
        _credentials.value = emptyList()
        _locked.value = true
        _scopeRequired.value = false
        _errorCode.value = null
    }

    /**
     * Unlocks the vault with the account password and an optional TOTP/backup
     * code. A session without the vault scope fails with VAULT_REPAIR_REQUIRED
     * before any vault network call.
     */
    suspend fun unlock(password: String, totp: String? = null): Boolean = mutex.withLock {
        _busy.value = true
        _errorCode.value = null
        try {
            val generation = lockGeneration.get()
            val session = resolveSession() ?: return@withLock false
            if (!applyScopeLocked(session)) return@withLock false
            if (password.isEmpty()) {
                _errorCode.value = GerinVaultContract.VAULT_PASSWORD_REQUIRED
                return@withLock false
            }
            val result = try {
                api.unlock(session.accessToken, password, totp)
            } catch (error: Throwable) {
                if (error is CancellationException) throw error
                handleCallError(error)
                return@withLock false
            }
            if (generation != lockGeneration.get()) return@withLock false
            // Cap the client-side lifetime at the 10-minute contract even if a
            // response asks for longer: min(expiresIn, 600s, expiresAt).
            val cappedExpiresIn = minOf(
                result.expiresInSeconds,
                GerinVaultContract.MAX_TOKEN_LIFETIME_SECONDS,
            )
            val fromExpiresIn = clock() + cappedExpiresIn * 1000L
            vaultToken = result.vaultToken
            vaultTokenLinkId = session.linkId
            vaultTokenExpiresAtMs = result.expiresAtEpochMs?.let { minOf(fromExpiresIn, it) }
                ?: fromExpiresIn
            _locked.value = false
            refreshCredentialsLocked(session, generation)
            vaultToken != null && !_locked.value
        } finally {
            _busy.value = false
        }
    }

    /** Refreshes the credential metadata. Requires an unlocked, in-date token. */
    suspend fun list(): Boolean = mutex.withLock {
        _busy.value = true
        _errorCode.value = null
        try {
            val generation = lockGeneration.get()
            val session = resolveSession() ?: return@withLock false
            if (!applyScopeLocked(session)) return@withLock false
            refreshCredentialsLocked(session, generation)
        } finally {
            _busy.value = false
        }
    }

    /** Saves a new credential. Returns the new id, or null with errorCode set. */
    suspend fun save(
        origin: String,
        label: String,
        username: String,
        password: String,
    ): String? = mutex.withLock {
        _busy.value = true
        _errorCode.value = null
        try {
            val generation = lockGeneration.get()
            val session = resolveSession() ?: return@withLock null
            if (!applyScopeLocked(session)) return@withLock null
            val token = requireTokenLocked(session) ?: return@withLock null
            if (!isValidVaultOrigin(origin)) {
                _errorCode.value = GerinVaultContract.VAULT_INVALID_ORIGIN
                return@withLock null
            }
            if (password.isEmpty()) {
                _errorCode.value = GerinVaultContract.VAULT_PASSWORD_REQUIRED
                return@withLock null
            }
            val id = try {
                api.save(session.accessToken, token, origin, label.trim(), username.trim(), password)
            } catch (error: Throwable) {
                if (error is CancellationException) throw error
                handleCallError(error)
                return@withLock null
            }
            if (generation != lockGeneration.get()) return@withLock null
            refreshCredentialsLocked(session, generation)
            id
        } finally {
            _busy.value = false
        }
    }

    /** Deletes one credential. Idempotent on the server. */
    suspend fun delete(credentialId: String): Boolean = mutex.withLock {
        _busy.value = true
        _errorCode.value = null
        try {
            val generation = lockGeneration.get()
            val session = resolveSession() ?: return@withLock false
            if (!applyScopeLocked(session)) return@withLock false
            val token = requireTokenLocked(session) ?: return@withLock false
            if (!isValidVaultCredentialId(credentialId)) {
                _errorCode.value = GerinVaultContract.VAULT_INVALID_ID
                return@withLock false
            }
            try {
                api.delete(session.accessToken, token, credentialId)
            } catch (error: Throwable) {
                if (error is CancellationException) throw error
                handleCallError(error)
                return@withLock false
            }
            if (generation != lockGeneration.get()) return@withLock false
            refreshCredentialsLocked(session, generation)
            true
        } finally {
            _busy.value = false
        }
    }

    /**
     * Revokes one credential's automatic login without deleting it. The vault
     * token itself stays valid; a revoked agent link clears it via
     * [resolveSession]/[validTokenLocked] on the next request.
     */
    suspend fun revoke(credentialId: String): Boolean = mutex.withLock {
        _busy.value = true
        _errorCode.value = null
        try {
            val generation = lockGeneration.get()
            val session = resolveSession() ?: return@withLock false
            if (!applyScopeLocked(session)) return@withLock false
            val token = requireTokenLocked(session) ?: return@withLock false
            if (!isValidVaultCredentialId(credentialId)) {
                _errorCode.value = GerinVaultContract.VAULT_INVALID_ID
                return@withLock false
            }
            try {
                api.revoke(session.accessToken, token, credentialId)
            } catch (error: Throwable) {
                if (error is CancellationException) throw error
                handleCallError(error)
                return@withLock false
            }
            if (generation != lockGeneration.get()) return@withLock false
            refreshCredentialsLocked(session, generation)
            true
        } finally {
            _busy.value = false
        }
    }

    /**
     * Narrow internal seam for account secret mutations (connectors, calendar,
     * gmail). Resolves the fresh agent session, enforces the vault scope and
     * the in-memory link-bound token, then runs [block] with that session and
     * the vault token. The token exists only as a block argument: it is never
     * persisted, logged or returned to any other component.
     *
     * Returns null when the vault layer refuses the call (session gone, scope
     * missing, token locked/expired) or when the server rejects the call inside
     * [block]; [errorCode] then carries the reason and E_VAULT_LOCKED / link
     * revocations update the vault state. Scope, contract and network failures
     * from [block] propagate to the caller unchanged.
     */
    internal suspend fun <T> withVaultToken(
        block: suspend (session: AgentSession, vaultToken: String) -> T,
    ): T? = mutex.withLock {
        _busy.value = true
        _errorCode.value = null
        try {
            val generation = lockGeneration.get()
            val session = resolveSession() ?: return@withLock null
            if (!applyScopeLocked(session)) return@withLock null
            val token = requireTokenLocked(session) ?: return@withLock null
            val result = try {
                block(session, token)
            } catch (error: Throwable) {
                when (error) {
                    is CancellationException -> throw error
                    is AgentScopeException -> throw error
                    is AgentContractException -> throw error
                    is IOException -> throw error
                    else -> {
                        // Server rejections (AgentApiException) and unexpected
                        // failures update the vault state, then surface as null.
                        handleCallError(error)
                        return@withLock null
                    }
                }
            }
            if (generation != lockGeneration.get()) return@withLock null
            result
        } finally {
            _busy.value = false
        }
    }

    private suspend fun refreshCredentialsLocked(session: AgentSession, generation: Long): Boolean {
        val token = requireTokenLocked(session) ?: return false
        val listed = try {
            api.list(session.accessToken, token)
        } catch (error: Throwable) {
            if (error is CancellationException) throw error
            handleCallError(error)
            return false
        }
        if (generation != lockGeneration.get()) return false
        // Never publish metadata fetched under a token that died while the call was in flight.
        if (validTokenLocked(session) == null) {
            _credentials.value = emptyList()
            _locked.value = true
            return false
        }
        _credentials.value = listed
        _locked.value = false
        return true
    }

    /** Returns the fresh agent session, or null after setting the UI error state. */
    private suspend fun resolveSession(): AgentSession? {
        val session = try {
            sessionProvider()
        } catch (error: Throwable) {
            if (error is CancellationException) throw error
            _errorCode.value = when (error) {
                is AgentApiException -> error.code
                is NotPairedException -> GerinVaultContract.VAULT_NOT_PAIRED
                else -> GerinVaultContract.VAULT_SESSION_ERROR
            }
            if (error is NotPairedException) {
                clearToken()
                _credentials.value = emptyList()
                _locked.value = true
            }
            return null
        }
        if (session == null) {
            // Never paired, or the agent link was revoked: the vault token dies with the link.
            clearToken()
            _credentials.value = emptyList()
            _locked.value = true
            _errorCode.value = GerinVaultContract.VAULT_NOT_PAIRED
            return null
        }
        return session
    }

    /** A session without the vault scope must fail before any vault network call. */
    private fun applyScopeLocked(session: AgentSession): Boolean {
        if (GerinAgentContract.VAULT_SCOPE !in session.scopes) {
            clearToken()
            _credentials.value = emptyList()
            _locked.value = true
            _scopeRequired.value = true
            _errorCode.value = GerinVaultContract.VAULT_REPAIR_REQUIRED
            return false
        }
        _scopeRequired.value = false
        return true
    }

    /** Per-request check: the token must exist, match the link and be unexpired. */
    private fun validTokenLocked(session: AgentSession): String? {
        val token = vaultToken ?: return null
        if (vaultTokenLinkId != session.linkId || clock() >= vaultTokenExpiresAtMs) {
            clearToken()
            return null
        }
        return token
    }

    private fun requireTokenLocked(session: AgentSession): String? {
        val token = validTokenLocked(session)
        if (token == null) {
            clearToken()
            _credentials.value = emptyList()
            _locked.value = true
            _errorCode.value = GerinVaultContract.E_VAULT_LOCKED
        }
        return token
    }

    private fun handleCallError(error: Throwable) {
        when (error) {
            is AgentApiException -> {
                _errorCode.value = error.code
                if ((error.httpStatus == 401 && error.code == GerinVaultContract.E_VAULT_LOCKED) ||
                    error.code in VAULT_LINK_REVOKED_CODES
                ) {
                    clearToken()
                    _credentials.value = emptyList()
                    _locked.value = true
                }
            }
            is AgentContractException -> _errorCode.value = GerinVaultContract.VAULT_CONTRACT_ERROR
            is IOException -> _errorCode.value = GerinVaultContract.VAULT_NETWORK_ERROR
            else -> _errorCode.value = GerinVaultContract.VAULT_REQUEST_FAILED
        }
    }

    private fun clearToken() {
        vaultToken = null
        vaultTokenLinkId = null
        vaultTokenExpiresAtMs = 0L
    }
}
