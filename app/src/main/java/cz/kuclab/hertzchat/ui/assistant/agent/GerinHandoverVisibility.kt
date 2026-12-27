package cz.kuclab.hertzchat.ui.assistant.agent

import cz.kuclab.hertzchat.network.agent.AgentHandover

/**
 * A chat takeover card stays visible only while GET /account/browser/handover
 * still reports that same live request. History keeps the original handover
 * fields after the takeover ends, so those stored fields alone are not enough.
 */
internal fun handoverCardVisible(
    messageHandover: AgentHandover,
    messageId: String,
    latestHandoverMessageId: String?,
    liveKnown: Boolean,
    liveHandover: AgentHandover?,
    finishedIds: Set<String>,
): Boolean {
    if (messageHandover.id.isNotBlank() && messageHandover.id in finishedIds) return false
    if (!liveKnown) return false
    val live = liveHandover ?: return false
    if (live.id.isNotBlank() && live.id in finishedIds) return false
    if (messageHandover.id.isNotBlank() && live.id.isNotBlank()) {
        return messageHandover.id == live.id
    }
    return messageId == latestHandoverMessageId
}
