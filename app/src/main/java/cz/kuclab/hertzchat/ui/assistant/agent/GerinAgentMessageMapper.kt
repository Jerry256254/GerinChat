package cz.kuclab.hertzchat.ui.assistant.agent

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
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
import cz.kuclab.hertzchat.network.agent.features.gerinSpaceCardsForMessage
import cz.kuclab.hertzchat.ui.chatlist.GERIN_CONTACT_ID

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
    // Initial history is available immediately; every later emission keeps the
    // previous rows visible while JSON parsing and grouping run off the main thread.
    val rows = remember { mutableStateOf(gerinAgentMessageRows(messages, spaces)) }
    LaunchedEffect(messages, spaces) {
        val messageSnapshot = messages
        val spaceSnapshot = spaces
        val mapped = withContext(Dispatchers.IO) {
            gerinAgentMessageRows(messageSnapshot, spaceSnapshot)
        }
        rows.value = mapped
    }
    return rows.value
}

fun gerinAgentMessageRows(
    messages: List<AgentMessage>,
    spaces: List<AgentSpace> = emptyList(),
): List<GerinAgentMessageRow> =
    messages.map { message ->
        if (message.deleted) return@map GerinAgentMessageRow(message, null)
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
            }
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
        GerinAgentMessageRow(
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
