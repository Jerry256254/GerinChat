package cz.kuclab.hertzchat.ui.chatlist

import cz.kuclab.hertzchat.data.db.DeliveryState
import cz.kuclab.hertzchat.data.db.MessageEntity
import cz.kuclab.hertzchat.data.db.MessageType
import cz.kuclab.hertzchat.data.db.groupLogicalMessages
import org.junit.Assert.assertEquals
import org.junit.Test

/** Contract for localized chat-list previews; tests supply labels explicitly. */
class ChatListPreviewTest {
    private val labels = ChatListPreviewLabels(
        photo = "Photo",
        video = "Video",
        voice = "Voice message",
        file = "File",
        fromMeFormat = "You: %1\$s",
        textPlusAttachmentsFormat = "%1\$s (+%2\$d)",
        photosCountFormat = "Photos (%1\$d)",
        attachmentsCountFormat = "Attachments (%1\$d)",
    )

    private fun message(fromMe: Boolean, type: MessageType, text: String? = null, fileName: String? = null) =
        MessageEntity(
            messageId = "m",
            contactId = "c",
            fromMe = fromMe,
            type = type,
            text = text,
            mediaFileName = fileName,
            timestamp = 1L,
            deliveryState = DeliveryState.DELIVERED,
        )

    @Test
    fun `incoming text shows raw`() {
        assertEquals("Ahoj", previewFor(message(fromMe = false, type = MessageType.TEXT, text = "Ahoj"), labels))
    }

    @Test
    fun `outgoing text is prefixed`() {
        assertEquals("You: Ahoj", previewFor(message(fromMe = true, type = MessageType.TEXT, text = "Ahoj"), labels))
    }

    @Test
    fun `multiline text previews its first line`() {
        assertEquals(
            "You: jedna",
            previewFor(message(fromMe = true, type = MessageType.TEXT, text = "jedna\ndva"), labels),
        )
    }

    @Test
    fun `media shows a label`() {
        assertEquals("Photo", previewFor(message(fromMe = false, type = MessageType.IMAGE), labels))
        assertEquals("You: Video", previewFor(message(fromMe = true, type = MessageType.VIDEO), labels))
        assertEquals("Voice message", previewFor(message(fromMe = false, type = MessageType.VOICE), labels))
        assertEquals(
            "You: dok.pdf",
            previewFor(message(fromMe = true, type = MessageType.FILE, fileName = "dok.pdf"), labels),
        )
        assertEquals("File", previewFor(message(fromMe = false, type = MessageType.FILE), labels))
    }

    @Test
    fun `batch preview includes text and attachment count once`() {
        val items = listOf(
            message(fromMe = true, type = MessageType.TEXT, text = "Ahoj").copy(messageId = "t", batchId = "b", batchTotal = 3),
            message(fromMe = true, type = MessageType.IMAGE).copy(messageId = "i1", batchId = "b", batchIndex = 1, batchTotal = 3),
            message(fromMe = true, type = MessageType.IMAGE).copy(messageId = "i2", batchId = "b", batchIndex = 2, batchTotal = 3),
        )

        assertEquals("You: Ahoj (+2)", previewForLogicalGroup(groupLogicalMessages(items).single(), labels))
    }

    @Test
    fun `batch preview does not discard additional text items`() {
        val items = listOf(
            message(fromMe = true, type = MessageType.TEXT, text = "Ahoj").copy(messageId = "t1", batchId = "b", batchIndex = 0, batchTotal = 3),
            message(fromMe = true, type = MessageType.TEXT, text = "druhá část").copy(messageId = "t2", batchId = "b", batchIndex = 1, batchTotal = 3),
            message(fromMe = true, type = MessageType.IMAGE).copy(messageId = "i", batchId = "b", batchIndex = 2, batchTotal = 3),
        )

        assertEquals(
            "You: Ahoj druhá část (+1)",
            previewForLogicalGroup(groupLogicalMessages(items).single(), labels),
        )
    }
}
