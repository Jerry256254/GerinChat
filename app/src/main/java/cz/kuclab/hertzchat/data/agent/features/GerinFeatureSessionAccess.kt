package cz.kuclab.hertzchat.data.agent.features

import cz.kuclab.hertzchat.data.agent.GerinAgentRepository
import cz.kuclab.hertzchat.data.agent.NotPairedException
import cz.kuclab.hertzchat.network.agent.AgentApiException
import cz.kuclab.hertzchat.network.agent.AgentContractException
import cz.kuclab.hertzchat.network.agent.AgentSession
import cz.kuclab.hertzchat.network.agent.features.AgentScopeException
import cz.kuclab.hertzchat.network.agent.features.GerinSpacesGalleryContract

/**
 * Seam between a native feature repository and the chat-owned agent session.
 * Production wiring delegates to [GerinAgentRepository.withFreshAgentSession],
 * so token refresh locking stays shared with chat while feature errors never
 * mark the whole chat offline. JVM tests substitute a fake through the
 * internal repository constructors.
 */
internal interface GerinFeatureSessionAccess {
    suspend fun <T> withFreshSession(block: suspend (AgentSession) -> T): T
}

internal fun GerinAgentRepository.asFeatureSessionAccess(): GerinFeatureSessionAccess =
    object : GerinFeatureSessionAccess {
        override suspend fun <T> withFreshSession(block: suspend (AgentSession) -> T): T =
            withFreshAgentSession(block)
    }

/**
 * Maps feature failures to stable UI error codes. The chat repository's
 * not-paired signal is internal so release shrinking cannot rename it unnoticed.
 */
internal fun Throwable.featureErrorCode(): String = when (this) {
    is AgentApiException -> code
    is AgentScopeException -> GerinSpacesGalleryContract.ERROR_FORBIDDEN_SCOPE
    is AgentContractException -> "CONTRACT_OR_NETWORK_ERROR"
    is NotPairedException -> "NOT_PAIRED"
    else -> "CONTRACT_OR_NETWORK_ERROR"
}
