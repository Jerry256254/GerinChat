package cz.kuclab.hertzchat.ui.assistant.agent

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import cz.kuclab.hertzchat.data.db.DeliveryState
import cz.kuclab.hertzchat.data.db.LogicalMessageGroup
import cz.kuclab.hertzchat.data.db.MessageEntity
import cz.kuclab.hertzchat.data.db.MessageType
import cz.kuclab.hertzchat.data.db.groupLogicalMessages
import cz.kuclab.hertzchat.network.agent.AgentAttachment
import cz.kuclab.hertzchat.network.agent.AgentAttachmentKind
import cz.kuclab.hertzchat.network.agent.AgentDeliveryState
import cz.kuclab.hertzchat.network.agent.AgentMessage
import cz.kuclab.hertzchat.network.agent.agentAttachmentKind
import cz.kuclab.hertzchat.network.agent.features.AgentSpace
import cz.kuclab.hertzchat.network.agent.features.AgentSpaceAttachment
import cz.kuclab.hertzchat.network.agent.features.AgentStructuredContent
import cz.kuclab.hertzchat.network.agent.features.GerinSpaceCard
import cz.kuclab.hertzchat.network.agent.features.GerinStructuredContentJson
import cz.kuclab.hertzchat.network.agent.features.gerinContentFromMarkdown
import cz.kuclab.hertzchat.network.agent.features.gerinSpaceCardsForMessage
import cz.kuclab.hertzchat.ui.chatlist.GERIN_CONTACT_ID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** UI-only mapping; these rows are never inserted into the P2P messages table. */
data class GerinAgentMessageRow(
    val message: AgentMessage,
    val group: LogicalMessageGroup?,
    val spaceCards: List<GerinSpaceCard> = emptyList(),
    val structuredContent: AgentStructuredContent? = null,
    val structuredSpaces: List<AgentSpaceAttachment> = emptyList(),
)

@Composable
fun rememberGerinAgentMessageRows(
    messages: List<AgentMessage>,
    spaces: List<AgentSpace> = emptyList(),
): List<GerinAgentMessageRow> {
    // Widget JSON and history grouping stay off the composition thread. The
    // previous rows remain on screen until the new mapping is ready, and a
    // just-sent outgoing row is appended immediately because user text is cheap.
    var rows by remember { mutableStateOf<List<GerinAgentMessageRow>>(emptyList()) }
    LaunchedEffect(messages, spaces) {
        val mapped = withContext(Dispatchers.Default) {
            gerinAgentMessageRows(messages, spaces)
        }
        // Keep the rows already on screen if a later mapping is still catching up
        // with a shorter list. New ids are appended by visibleGerinAgentRows.
        rows = mapped
    }
    return visibleGerinAgentRows(rows, messages, spaces)
}

/**
 * First paint must show the local transcript immediately. An empty mapped list
 * while messages are already loaded is the open-chat delay; map those rows now
 * instead of waiting for the background pass. Later syncs keep the previous
 * rows until the new mapping arrives, and a just-sent outgoing row is appended
 * immediately because user text is cheap.
 */
internal fun visibleGerinAgentRows(
    mapped: List<GerinAgentMessageRow>,
    messages: List<AgentMessage>,
    spaces: List<AgentSpace> = emptyList(),
): List<GerinAgentMessageRow> {
    val base = when {
        messages.isEmpty() -> emptyList()
        mapped.isEmpty() -> gerinAgentMessageRows(messages, spaces)
        mapped.size < messages.size && mapped.none { row ->
            messages.any { it.messageId == row.message.messageId }
        } -> gerinAgentMessageRows(messages, spaces)
        else -> mapped
    }
    val newest = messages.lastOrNull()
    if (newest != null && newest.fromMe && base.none { row ->
            row.message.messageId == newest.messageId ||
                (newest.clientMessageId != null && row.message.clientMessageId == newest.clientMessageId)
        }
    ) {
        return base + gerinAgentMessageRows(listOf(newest), spaces)
    }
    if (base.size >= messages.size) return base
    val known = base.mapTo(HashSet()) { it.message.messageId }
    val missing = messages.filter { it.messageId !in known }
    if (missing.isEmpty()) return base
    return (base + gerinAgentMessageRows(missing, spaces)).sortedWith(
        compareBy<GerinAgentMessageRow> { it.message.createdAtEpochMs }
            .thenBy { it.message.seq }
            .thenBy { it.message.messageId },
    )
}

private data class CachedAgentRow(
    val stamp: Int,
    val spacesStamp: Int,
    val row: GerinAgentMessageRow,
)

private val agentRowCache = object : LinkedHashMap<String, CachedAgentRow>(128, 0.75f, true) {
    override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedAgentRow>?): Boolean =
        size > 400
}

private fun agentRowCacheKey(message: AgentMessage): String =
    "${message.linkId}:${message.messageId}"

private fun agentMessageStamp(message: AgentMessage): Int = listOf(
    message.linkId,
    message.messageId,
    message.clientMessageId,
    message.fromMe,
    message.revision,
    message.seq,
    message.text,
    message.deleted,
    message.isFinal,
    message.deliveryState,
    message.contentJson,
    message.spacesJson,
    message.attachments.map { it.attachmentId to it.localPath },
    message.retryAvailable,
).hashCode()

fun gerinAgentMessageRows(
    messages: List<AgentMessage>,
    spaces: List<AgentSpace> = emptyList(),
): List<GerinAgentMessageRow> {
    val spacesStamp = spaces.map { it.id to it.name to it.isPublic }.hashCode()
    return messages.map { message ->
        val stamp = agentMessageStamp(message)
        val cacheKey = agentRowCacheKey(message)
        synchronized(agentRowCache) {
            val cached = agentRowCache[cacheKey]
            if (cached != null && cached.stamp == stamp && cached.spacesStamp == spacesStamp) {
                return@map cached.row
            }
        }
        val row = mapGerinAgentMessageRow(message, spaces)
        synchronized(agentRowCache) {
            agentRowCache[cacheKey] = CachedAgentRow(stamp, spacesStamp, row)
        }
        row
    }
}

private fun mapGerinAgentMessageRow(
    message: AgentMessage,
    spaces: List<AgentSpace>,
): GerinAgentMessageRow {
        if (message.deleted) return GerinAgentMessageRow(message, null)
        val legacySpaceCards = if (!message.fromMe && message.isFinal) {
            gerinSpaceCardsForMessage(message.text, spaces)
        } else {
            emptyList()
        }
        val structuredContent = if (!message.fromMe && message.isFinal) {
            message.contentJson?.let { raw ->
                GerinStructuredContentJson.parseElement(raw)?.let {
                    GerinStructuredContentJson.parseContent(it)
                }
            } ?: gerinContentFromMarkdown(message.text)
        } else {
            null
        }
        val structuredSpaces = if (!message.fromMe && message.isFinal) {
            GerinStructuredContentJson.parseElement(message.spacesJson)?.let {
                GerinStructuredContentJson.parseSpaces(it)
            } ?: emptyList()
        } else {
            emptyList()
        }
        val spaceCards = legacySpaceCards.filterNot { card ->
            structuredSpaces.any { it.id == card.id }
        }
        val entities = mutableListOf<MessageEntity>()
        val hasText = message.text.isNotEmpty() || message.attachments.isEmpty() || structuredContent != null
        val batchId = if (message.attachments.size + (if (hasText) 1 else 0) > 1) message.messageId else null
        var index = 0
        val total = message.attachments.size + (if (hasText) 1 else 0)
        if (hasText) {
            entities += message.toUiEntity(
                id = message.messageId,
                type = MessageType.TEXT,
                text = message.text,
                batchId = batchId,
                index = index++,
                total = total,
            )
        }
        message.attachments.forEach { attachment ->
            entities += message.toUiEntity(
                id = attachment.attachmentId,
                type = agentAttachmentUiType(attachment),
                text = null,
                mediaPath = attachment.localPath,
                mimeType = attachment.mimeType,
                fileName = attachment.fileName,
                batchId = batchId,
                index = index++,
                total = total,
            )
        }
        val group = groupLogicalMessages(entities).firstOrNull()
        return GerinAgentMessageRow(
            message = message,
            group = group,
            spaceCards = spaceCards,
            structuredContent = structuredContent,
            structuredSpaces = structuredSpaces,
        )
}

internal fun agentAttachmentUiType(attachment: AgentAttachment): MessageType {
    if (attachment.localPath == null) return MessageType.FILE
    return when (agentAttachmentKind(attachment.fileName, attachment.mimeType)) {
        AgentAttachmentKind.IMAGE -> MessageType.IMAGE
        AgentAttachmentKind.VIDEO -> MessageType.VIDEO
        AgentAttachmentKind.FILE -> MessageType.FILE
    }
}

private fun AgentMessage.toUiEntity(
    id: String,
    type: MessageType,
    text: String?,
    batchId: String?,
    index: Int,
    total: Int,
    mediaPath: String? = null,
    mimeType: String? = null,
    fileName: String? = null,
): MessageEntity = MessageEntity(
    messageId = id,
    contactId = GERIN_CONTACT_ID,
    fromMe = fromMe,
    type = type,
    text = text,
    mediaPath = mediaPath,
    mediaMimeType = mimeType,
    mediaFileName = fileName,
    timestamp = createdAtEpochMs,
    seq = seq,
    deliveryState = when (deliveryState) {
        AgentDeliveryState.SENDING -> DeliveryState.SENDING
        AgentDeliveryState.SENT -> DeliveryState.SENT
        AgentDeliveryState.FAILED -> DeliveryState.FAILED
    },
    batchId = batchId,
    batchIndex = index,
    batchTotal = total,
)
