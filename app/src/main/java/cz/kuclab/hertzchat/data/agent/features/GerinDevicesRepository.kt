package cz.kuclab.hertzchat.data.agent.features

import cz.kuclab.hertzchat.data.agent.GerinAgentRepository
import cz.kuclab.hertzchat.network.agent.AgentApiException
import cz.kuclab.hertzchat.network.agent.features.AgentDeviceLink
import cz.kuclab.hertzchat.network.agent.features.AgentScopeException
import cz.kuclab.hertzchat.network.agent.features.GerinDevicesApi
import cz.kuclab.hertzchat.network.agent.features.GerinDevicesContract
import cz.kuclab.hertzchat.network.agent.features.GerinDevicesLocalException
import cz.kuclab.hertzchat.network.agent.features.isValidDeviceLinkId
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Immutable connected-device snapshot for the native profile UI. */
data class GerinDevicesState(
    val links: List<AgentDeviceLink> = emptyList(),
    val busy: Boolean = false,
    val errorCode: String? = null,
)

internal fun interface CurrentLinkRevocationRunner {
    suspend fun run(expectedLinkId: String?)
}

/** Connected apps management, isolated from chat error/state handling. */
@Singleton
class GerinDevicesRepository internal constructor(
    private val sessionAccess: GerinFeatureSessionAccess,
    private val api: GerinDevicesApi,
    private val currentLinkRevocation: CurrentLinkRevocationRunner,
) {
    @Inject
    constructor(
        agentRepository: GerinAgentRepository,
        api: GerinDevicesApi,
    ) : this(
        sessionAccess = agentRepository.asFeatureSessionAccess(),
        api = api,
        currentLinkRevocation = CurrentLinkRevocationRunner { expectedLinkId ->
            agentRepository.completeCurrentLinkRevocation(expectedLinkId)
        },
    )

    private val mutex = Mutex()

    private val generation = AtomicLong(0L)
    private val _state = MutableStateFlow(GerinDevicesState())
    val state: StateFlow<GerinDevicesState> = _state.asStateFlow()

    /** GET /links. Failures retain the last known list and never log out on a network error. */
    suspend fun load() = mutex.withLock {
        val requestGeneration = generation.get()
        _state.update { it.copy(busy = it.links.isEmpty() && it.errorCode == null, errorCode = null) }
        var requestLinkId: String? = null
        try {
            val links = sessionAccess.withFreshSession { session ->
                requestLinkId = session.linkId
                if (GerinDevicesContract.SCOPE_READ !in session.scopes) {
                    throw AgentScopeException(GerinDevicesContract.SCOPE_READ)
                }
                api.list(session.accessToken)
            }
            if (requestGeneration != generation.get()) return@withLock
            _state.value = GerinDevicesState(links = links)
        } catch (error: CancellationException) {
            if (requestGeneration == generation.get()) _state.update { it.copy(busy = false) }
            throw error
        } catch (error: Throwable) {
            handleFailure(error, requestLinkId, requestGeneration)
        }
    }

    /**
     * DELETE /links/<id>. Only a confirmed 200 revokes local state. If this is
     * the current link, teardown happens after the server confirmation; an
     * uncertain transport failure leaves the session and history untouched.
     */
    suspend fun revoke(linkId: String): Boolean = mutex.withLock {
        if (!isValidDeviceLinkId(linkId)) {
            _state.update {
                it.copy(busy = false, errorCode = GerinDevicesContract.ERROR_INVALID_REQUEST)
            }
            return@withLock false
        }
        val requestGeneration = generation.get()
        _state.update { it.copy(busy = true, errorCode = null) }
        var current = false
        var requestLinkId: String? = null
        try {
            sessionAccess.withFreshSession { session ->
                requestLinkId = session.linkId
                if (GerinDevicesContract.SCOPE_WRITE !in session.scopes) {
                    throw AgentScopeException(GerinDevicesContract.SCOPE_WRITE)
                }
                current = session.linkId == linkId
                api.revoke(session.accessToken, linkId)
            }
            if (requestGeneration == generation.get()) {
                _state.update {
                    it.copy(
                        links = it.links.filterNot { link -> link.linkId == linkId },
                        busy = false,
                        errorCode = null,
                    )
                }
            }
            if (current && requestGeneration == generation.get()) currentLinkRevocation.run(linkId)
            true
        } catch (error: CancellationException) {
            if (requestGeneration == generation.get()) _state.update { it.copy(busy = false) }
            throw error
        } catch (error: Throwable) {
            handleFailure(error, requestLinkId, requestGeneration)
            false
        }
    }

    /** Clears cached account metadata on logout or a new pairing. */
    fun reset() {
        generation.incrementAndGet()
        _state.value = GerinDevicesState()
    }

    private suspend fun handleFailure(
        error: Throwable,
        requestLinkId: String?,
        requestGeneration: Long,
    ) {
        if (error is AgentApiException && error.code == "E_LINK_REVOKED" && requestLinkId != null) {
            // The server definitively revoked the credential used for this call.
            // The expected id prevents a stale request from logging out a newer pairing.
            currentLinkRevocation.run(requestLinkId)
        }
        if (requestGeneration != generation.get()) return
        val code = when (error) {
            is GerinDevicesLocalException -> error.code
            else -> error.featureErrorCode()
        }
        _state.update { it.copy(busy = false, errorCode = code) }
    }
}
