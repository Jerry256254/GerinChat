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
    // Full widget/markdown mapping never runs on the composition thread. The
    // local transcript is shown immediately from cheap text rows or from the
    // process cache warmed while history was loaded. Previous rows stay on
    // screen until the background mapping finishes.
    var rows by remember {
        mutableStateOf(cachedGerinAgentMessageRows(messages, spaces) ?: cheapGerinAgentMessageRows(messages))
    }
    LaunchedEffect(messages, spaces) {
        val mapped = withContext(Dispatchers.Default) {
            gerinAgentMessageRows(messages, spaces)
        }
        rememberCachedGerinAgentMessageRows(messages, spaces, mapped)
        rows = mapped
    }
    return visibleGerinAgentRows(rows, messages, spaces)
}

/**
 * First paint shows every local message without parsing markdown or widgets.
 * Missing ids are filled with cheap rows; a just-sent outgoing bubble is
 * appended the same way. The full mapper runs only off the composition thread.
 */
internal fun visibleGerinAgentRows(
    mapped: List<GerinAgentMessageRow>,
    messages: List<AgentMessage>,
    spaces: List<AgentSpace> = emptyList(),
): List<GerinAgentMessageRow> {
    if (messages.isEmpty()) return emptyList()
    cachedGerinAgentMessageRows(messages, spaces)?.let { cached ->
        if (mapped.isEmpty() || mapped.size < cached.size) return cached
    }
    val base = when {
        mapped.isEmpty() -> cheapGerinAgentMessageRows(messages)
        mapped.size < messages.size && mapped.none { row ->
            messages.any { it.messageId == row.message.messageId }
        } -> cheapGerinAgentMessageRows(messages)
        else -> mapped
    }
    val newest = messages.lastOrNull()
    if (newest != null && newest.fromMe && base.none { row ->
            row.message.messageId == newest.messageId ||
                (newest.clientMessageId != null && row.message.clientMessageId == newest.clientMessageId)
        }
    ) {
        return base + cheapGerinAgentMessageRows(listOf(newest))
    }
    if (base.size >= messages.size) return base
    val known = base.mapTo(HashSet()) { it.message.messageId }
    val missing = messages.filter { it.messageId !in known }
    if (missing.isEmpty()) return base
    return (base + cheapGerinAgentMessageRows(missing)).sortedWith(
        compareBy<GerinAgentMessageRow> { it.message.createdAtEpochMs }
            .thenBy { it.message.seq }
            .thenBy { it.message.messageId },
    )
}

/** Text-only rows for the first frame. Widget parsing stays off this path. */
internal fun cheapGerinAgentMessageRows(messages: List<AgentMessage>): List<GerinAgentMessageRow> =
    messages.map { message -> mapGerinAgentMessageRow(message, spaces = emptyList(), parseStructured = false) }

private data class CachedGerinTranscript(
    val messageStamps: List<Int>,
    val spacesStamp: Int,
    val rows: List<GerinAgentMessageRow>,
)

@Volatile
private var lastGerinTranscript: CachedGerinTranscript? = null

internal fun cachedGerinAgentMessageRows(
    messages: List<AgentMessage>,
    spaces: List<AgentSpace>,
): List<GerinAgentMessageRow>? {
    val cached = lastGerinTranscript ?: return null
    if (cached.rows.size != messages.size) return null
    val spacesStamp = spacesStamp(spaces)
    if (cached.spacesStamp != spacesStamp) return null
    if (cached.messageStamps != messages.map(::agentMessageStamp)) return null
    return cached.rows
}

internal fun rememberCachedGerinAgentMessageRows(
    messages: List<AgentMessage>,
    spaces: List<AgentSpace>,
    rows: List<GerinAgentMessageRow>,
) {
    lastGerinTranscript = CachedGerinTranscript(
        messageStamps = messages.map(::agentMessageStamp),
        spacesStamp = spacesStamp(spaces),
        rows = rows,
    )
}

/** Warm the process cache while Room history is loaded, before the chat opens. */
fun warmGerinAgentMessageRows(messages: List<AgentMessage>, spaces: List<AgentSpace> = emptyList()) {
    if (messages.isEmpty()) return
    rememberCachedGerinAgentMessageRows(messages, spaces, gerinAgentMessageRows(messages, spaces))
}

private fun spacesStamp(spaces: List<AgentSpace>): Int =
    spaces.map { it.id to it.name to it.isPublic }.hashCode()

private data class CachedAgentRow(
    val stamp: Int,
    val spacesStamp: Int,
    val row: GerinAgentMessageRow,
)

private val agentRowCache = object : LinkedHashMap<String, CachedAgentRow>(128, 0.75f, true) {
    override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedAgentRow>?): Boolean =
        size > 2_000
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
    message.handoverJson,
    message.attachments.map { it.attachmentId to it.localPath },
    message.retryAvailable,
).hashCode()

fun gerinAgentMessageRows(
    messages: List<AgentMessage>,
    spaces: List<AgentSpace> = emptyList(),
): List<GerinAgentMessageRow> {
    val spacesStamp = spacesStamp(spaces)
    return messages.map { message ->
        val stamp = agentMessageStamp(message)
        val cacheKey = agentRowCacheKey(message)
        synchronized(agentRowCache) {
            val cached = agentRowCache[cacheKey]
            if (cached != null && cached.stamp == stamp && cached.spacesStamp == spacesStamp) {
                return@map cached.row
            }
        }
        val row = mapGerinAgentMessageRow(message, spaces, parseStructured = true)
        synchronized(agentRowCache) {
            agentRowCache[cacheKey] = CachedAgentRow(stamp, spacesStamp, row)
        }
        row
    }
}

private fun mapGerinAgentMessageRow(
    message: AgentMessage,
    spaces: List<AgentSpace>,
    parseStructured: Boolean,
): GerinAgentMessageRow {
        if (message.deleted) return GerinAgentMessageRow(message, null)
        val parseAgent = parseStructured && !message.fromMe && message.isFinal
        val legacySpaceCards = if (parseAgent) {
            gerinSpaceCardsForMessage(message.text, spaces)
        } else {
            emptyList()
        }
        val structuredContent = if (parseAgent) {
            message.contentJson?.let { raw ->
                GerinStructuredContentJson.parseElement(raw)?.let {
                    GerinStructuredContentJson.parseContent(it)
                }
            } ?: gerinContentFromMarkdown(message.text)
        } else {
            null
        }
        val structuredSpaces = if (parseAgent) {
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
        val handoverOnly = !message.handoverJson.isNullOrBlank() &&
            message.text.isBlank() &&
            structuredContent == null
        val hasText = message.text.isNotBlank() ||
            structuredContent != null ||
            (message.attachments.isEmpty() && !handoverOnly)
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
