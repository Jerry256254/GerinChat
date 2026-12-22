package cz.kuclab.hertzchat.ui.assistant.agent

import cz.kuclab.hertzchat.data.db.DeliveryState
import cz.kuclab.hertzchat.data.db.LogicalMessageGroup
import cz.kuclab.hertzchat.data.db.MessageEntity
import cz.kuclab.hertzchat.data.db.MessageType
import cz.kuclab.hertzchat.data.db.groupLogicalMessages
import cz.kuclab.hertzchat.network.agent.AgentDeliveryState
import cz.kuclab.hertzchat.network.agent.AgentMessage
import cz.kuclab.hertzchat.ui.chatlist.GERIN_CONTACT_ID

/** UI-only mapping; these rows are never inserted into the P2P messages table. */
data class GerinAgentMessageRow(
    val message: AgentMessage,
    val group: LogicalMessageGroup?,
)

fun gerinAgentMessageRows(messages: List<AgentMessage>): List<GerinAgentMessageRow> =
    messages.map { message ->
        if (message.deleted) return@map GerinAgentMessageRow(message, null)
        val entities = mutableListOf<MessageEntity>()
        val hasText = message.text.isNotEmpty() || message.attachments.isEmpty()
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
            val canPreview = attachment.localPath != null && attachment.mimeType in setOf("image/jpeg", "image/png", "image/webp")
            entities += message.toUiEntity(
                id = attachment.attachmentId,
                type = if (canPreview) MessageType.IMAGE else MessageType.FILE,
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
        GerinAgentMessageRow(message, group)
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
