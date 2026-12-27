package cz.kuclab.hertzchat.data.agent

import cz.kuclab.hertzchat.network.agent.AgentDeliveryState
import cz.kuclab.hertzchat.network.agent.AgentMessage

private data class OriginClientMessage(val sourceLinkId: String, val clientMessageId: String)

/**
 * Dedupes one conversation after the DAO has isolated it by conversationId.
 * Canonical messages use messageId globally. Only local optimistic rows use the
 * origin+clientMessageId alias, so the same client key from another device stays
 * a distinct message as required by channel-v1.
 */
fun dedupeConversationMessages(
    messages: List<AgentMessage>,
    preferredLinkId: String? = null,
): List<AgentMessage> {
    val aliases = HashMap<OriginClientMessage, String>()
    messages.sortedBy { it.seq }.forEach { message ->
        val clientMessageId = message.clientMessageId
        if (message.fromMe && clientMessageId != null && message.isCanonical()) {
            aliases[OriginClientMessage(message.sourceLinkId ?: message.linkId, clientMessageId)] =
                message.messageId
        }
    }

    val bestByIdentity = HashMap<String, AgentMessage>()
    messages.forEach { message ->
        val identity = messageIdentity(message, aliases)
        val existing = bestByIdentity[identity]
        if (existing == null || compareCandidate(message, existing, preferredLinkId) > 0) {
            bestByIdentity[identity] = message
        }
    }
    return bestByIdentity.values.sortedWith(
        compareBy<AgentMessage>(
            { it.createdAtEpochMs },
            { it.seq },
            { it.messageId },
            { it.linkId },
        ),
    )
}

/**
 * Cloud sync republishes the local timeline. Keep every already visible row and
 * only replace a row when the loaded copy is the same message, then append new ids.
 * An empty load never blanks a transcript that is already on screen.
 */
fun mergePublishedAgentHistory(
    previous: List<AgentMessage>,
    loaded: List<AgentMessage>,
): List<AgentMessage> {
    if (previous.isEmpty()) return loaded
    if (loaded.isEmpty()) return previous
    val loadedById = loaded.associateBy { it.messageId }
    val loadedClients = loaded.mapNotNull { message ->
        message.clientMessageId?.let { client -> "${message.sourceLinkId ?: message.linkId}:$client" to message }
    }.toMap()
    val retained = previous.filter { old ->
        if (old.messageId in loadedById) return@filter false
        val clientKey = old.clientMessageId?.let { client ->
            "${old.sourceLinkId ?: old.linkId}:$client"
        }
        clientKey == null || clientKey !in loadedClients
    }
    if (retained.isEmpty()) return loaded
    return (retained + loaded).sortedWith(
        compareBy<AgentMessage>(
            { it.createdAtEpochMs },
            { it.seq },
            { it.messageId },
        ),
    )
}

private fun AgentMessage.isCanonical(): Boolean = seq > 0L || messageId != clientMessageId

private fun messageIdentity(
    message: AgentMessage,
    aliases: Map<OriginClientMessage, String>,
): String {
    if (message.isCanonical()) return "message:${message.messageId}"
    val clientMessageId = message.clientMessageId ?: return "message:${message.messageId}"
    val origin = OriginClientMessage(message.sourceLinkId ?: message.linkId, clientMessageId)
    val canonicalId = aliases[origin]
    return if (canonicalId != null) "message:$canonicalId" else "client:${origin.sourceLinkId}:$clientMessageId"
}

private fun compareCandidate(
    candidate: AgentMessage,
    existing: AgentMessage,
    preferredLinkId: String?,
): Int {
    // A tombstone never revives, matching the single-link revision policy.
    if (candidate.deleted != existing.deleted) return if (candidate.deleted) 1 else -1
    candidate.seq.compareTo(existing.seq).let { if (it != 0) return it }
    candidate.revision.compareTo(existing.revision).let { if (it != 0) return it }
    if (candidate.isFinal != existing.isFinal) return if (candidate.isFinal) 1 else -1
    deliveryRank(candidate.deliveryState).compareTo(deliveryRank(existing.deliveryState))
        .let { if (it != 0) return it }
    localAttachmentCount(candidate).compareTo(localAttachmentCount(existing))
        .let { if (it != 0) return it }
    val candidatePreferred = candidate.linkId == preferredLinkId
    val existingPreferred = existing.linkId == preferredLinkId
    if (candidatePreferred != existingPreferred) return if (candidatePreferred) 1 else -1
    candidate.messageId.compareTo(existing.messageId).let { if (it != 0) return it }
    return candidate.linkId.compareTo(existing.linkId)
}

private fun deliveryRank(state: AgentDeliveryState): Int = when (state) {
    AgentDeliveryState.SENDING -> 1
    AgentDeliveryState.FAILED -> 2
    AgentDeliveryState.SENT -> 3
}

private fun localAttachmentCount(message: AgentMessage): Int =
    message.attachments.count { it.localPath != null }
