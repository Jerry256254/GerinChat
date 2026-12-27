package cz.kuclab.hertzchat.data.agent.features

import cz.kuclab.hertzchat.data.agent.GerinAgentRepository
import cz.kuclab.hertzchat.data.agent.NotPairedException
import cz.kuclab.hertzchat.network.agent.AgentApiException
import cz.kuclab.hertzchat.network.agent.AgentContractException
import cz.kuclab.hertzchat.network.agent.AgentSession
import cz.kuclab.hertzchat.network.agent.features.AgentMemoryDocument
import cz.kuclab.hertzchat.network.agent.features.AgentSoulDocument
import cz.kuclab.hertzchat.network.agent.features.GerinMemoryRules
import cz.kuclab.hertzchat.network.agent.features.GerinMemorySoulApi
import cz.kuclab.hertzchat.network.agent.features.GerinMemorySoulContract
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Immutable memory snapshot for the UI. */
data class GerinMemoryState(
    val entries: List<String> = emptyList(),
    val version: String? = null,
    val ready: Boolean = false,
    val busy: Boolean = false,
    val errorCode: String? = null,
)

/** Immutable soul snapshot for the UI. Soul is read-only. */
data class GerinSoulState(
    val text: String = "",
    val version: String? = null,
    val ready: Boolean = false,
    val busy: Boolean = false,
    val errorCode: String? = null,
)

/** Session access shared with chat token refresh; feature errors never mark chat offline. */
internal interface FreshAgentSessionRunner {
    suspend fun <T> run(block: suspend (AgentSession) -> T): T
}

private class MissingScopeException : Exception()

/**
 * Memory + Soul backend for the native Gerin features.
 *
 * Memory is read/write with optimistic concurrency: the loaded server version is sent
 * back on save and E_VERSION_CONFLICT is surfaced in [GerinMemoryState.errorCode]
 * without overwriting local state, so the UI must reload. Soul is read-only.
 */
@Singleton
class GerinMemorySoulRepository internal constructor(
    private val sessionRunner: FreshAgentSessionRunner,
    private val api: GerinMemorySoulApi,
) {
    @Inject
    constructor(
        agentRepository: GerinAgentRepository,
        api: GerinMemorySoulApi,
    ) : this(
        sessionRunner = object : FreshAgentSessionRunner {
            override suspend fun <T> run(block: suspend (AgentSession) -> T): T =
                agentRepository.withFreshAgentSession(block)
        },
        api = api,
    )

    private val memoryMutex = Mutex()
    private val soulMutex = Mutex()

    private val _memoryState = MutableStateFlow(GerinMemoryState())
    val memoryState: StateFlow<GerinMemoryState> = _memoryState.asStateFlow()

    private val _soulState = MutableStateFlow(GerinSoulState())
    val soulState: StateFlow<GerinSoulState> = _soulState.asStateFlow()

    /** GET /memory. ready=false means the agent is still preparing. */
    suspend fun loadMemory() = memoryMutex.withLock {
        _memoryState.update { it.copy(busy = !it.ready, errorCode = null) }
        try {
            val document = sessionRunner.run { session ->
                requireScope(session, GerinMemorySoulContract.READ_SCOPE)
                api.getMemory(session.accessToken)
            }
            _memoryState.value = document.toMemoryState()
        } catch (error: CancellationException) {
            _memoryState.update { it.copy(busy = false) }
            throw error
        } catch (error: Throwable) {
            // Failures never overwrite the last known entries/version.
            _memoryState.update { it.copy(busy = false, errorCode = errorCodeOf(error)) }
        }
    }

    /**
     * PUT /memory with the entire list. The UI performs add/edit/delete by index on
     * [memoryState] entries and saves the resulting list. Blank entries are trimmed and
     * dropped, and the channel-v1 count/length limits are enforced locally before any
     * network call. The live PUT contract requires a base version, so saving before any
     * document was loaded fails locally with E_INVALID_REQUEST (the UI must load first).
     * The loaded version is sent for optimistic concurrency; a conflict surfaces
     * E_VERSION_CONFLICT without overwriting local state.
     */
    suspend fun saveMemory(entries: List<String>) = memoryMutex.withLock {
        val sanitized = GerinMemoryRules.sanitize(entries)
        val validationError = GerinMemoryRules.validationError(sanitized)
        if (validationError != null) {
            _memoryState.update { it.copy(busy = false, errorCode = validationError) }
            return@withLock
        }
        val baseVersion = _memoryState.value.version
        if (baseVersion == null) {
            _memoryState.update {
                it.copy(busy = false, errorCode = GerinMemorySoulContract.E_INVALID_REQUEST)
            }
            return@withLock
        }
        _memoryState.update { it.copy(busy = true, errorCode = null) }
        try {
            val document = sessionRunner.run { session ->
                requireScope(session, GerinMemorySoulContract.WRITE_SCOPE)
                api.putMemory(session.accessToken, sanitized, baseVersion)
            }
            _memoryState.value = document.toMemoryState()
        } catch (error: CancellationException) {
            _memoryState.update { it.copy(busy = false) }
            throw error
        } catch (error: Throwable) {
            _memoryState.update { it.copy(busy = false, errorCode = errorCodeOf(error)) }
        }
    }

    /** GET /soul. Read-only feature: no save method exists. ready=false means preparing. */
    suspend fun loadSoul() = soulMutex.withLock {
        _soulState.update { it.copy(busy = !it.ready, errorCode = null) }
        try {
            val document = sessionRunner.run { session ->
                requireScope(session, GerinMemorySoulContract.READ_SCOPE)
                api.getSoul(session.accessToken)
            }
            _soulState.value = document.toSoulState()
        } catch (error: CancellationException) {
            _soulState.update { it.copy(busy = false) }
            throw error
        } catch (error: Throwable) {
            _soulState.update { it.copy(busy = false, errorCode = errorCodeOf(error)) }
        }
    }

    /** Clears cached account documents on logout, revocation or a new pairing. */
    suspend fun reset() = memoryMutex.withLock {
        soulMutex.withLock {
            _memoryState.value = GerinMemoryState()
            _soulState.value = GerinSoulState()
        }
    }

    private fun requireScope(session: AgentSession, scope: String) {
        if (scope !in session.scopes) throw MissingScopeException()
    }

    private fun errorCodeOf(error: Throwable): String = when (error) {
        is AgentApiException -> error.code
        is AgentContractException -> GerinMemorySoulContract.E_INVALID_RESPONSE
        is MissingScopeException -> GerinMemorySoulContract.E_SCOPE_MISSING
        is NotPairedException -> "NOT_PAIRED"
        else -> GerinMemorySoulContract.E_UNKNOWN
    }

    private fun AgentMemoryDocument.toMemoryState() = GerinMemoryState(
        entries = entries,
        version = version,
        ready = ready,
        busy = false,
        errorCode = null,
    )

    private fun AgentSoulDocument.toSoulState() = GerinSoulState(
        text = text,
        version = version,
        ready = ready,
        busy = false,
        errorCode = null,
    )
}
