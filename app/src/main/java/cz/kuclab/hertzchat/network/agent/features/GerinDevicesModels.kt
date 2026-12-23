package cz.kuclab.hertzchat.network.agent.features

import cz.kuclab.hertzchat.network.agent.GerinAgentContract
import cz.kuclab.hertzchat.network.agent.isValidAgentLinkId

/** Live channel-v1 connected-device contract. */
object GerinDevicesContract {
    const val LINKS_PATH = GerinAgentContract.CHANNEL_BASE_PATH + "/links"
    const val SCOPE_READ = "gerin.agent.read"
    const val SCOPE_WRITE = "gerin.agent.write"
    const val ERROR_INVALID_REQUEST = "E_INVALID_REQUEST"
    const val ERROR_INVALID_RESPONSE = "E_INVALID_RESPONSE"
    const val ERROR_UNKNOWN = "E_UNKNOWN"
    const val MAX_LINKS = 200
}

/** Metadata for one active app link. No OAuth token is ever part of this model. */
data class AgentDeviceLink(
    val linkId: String,
    val deviceName: String,
    val appVersion: String,
    val scopes: Set<String>,
    val createdAtEpochMs: Long,
    val lastSeenAtEpochMs: Long,
    val revokedAtEpochMs: Long?,
    val current: Boolean,
)

data class AgentDeviceRevokeResult(
    val linkId: String,
    val alreadyRevoked: Boolean,
)

class GerinDevicesLocalException(val code: String) : Exception(code)

fun isValidDeviceLinkId(value: String): Boolean = isValidAgentLinkId(value)
