package cz.kuclab.hertzchat.ui.chat

import cz.kuclab.hertzchat.data.db.MessageType
import cz.kuclab.hertzchat.ui.theme.HertzDimensions
import org.junit.Assert.assertEquals
import org.junit.Test

class MessageBubbleGeometryTest {
    @Test
    fun `text bubbles stay compact while attachment bubbles keep their usable minimum`() {
        assertEquals(HertzDimensions.MessageBubbleMinWidth, singleBubbleMinWidth(MessageType.TEXT))
        assertEquals(HertzDimensions.AttachmentBubbleMinWidth, singleBubbleMinWidth(MessageType.FILE))
        assertEquals(HertzDimensions.AttachmentBubbleMinWidth, singleBubbleMinWidth(MessageType.VOICE))
    }

    @Test
    fun `batch minimum follows its content instead of forcing every bubble full width`() {
        assertEquals(
            HertzDimensions.MessageBubbleMinWidth,
            batchBubbleMinWidth(hasMedia = false, hasText = true, hasAttachments = false),
        )
        assertEquals(
            HertzDimensions.MessageBubbleMinWidth,
            batchBubbleMinWidth(hasMedia = true, hasText = false, hasAttachments = true),
        )
        assertEquals(
            HertzDimensions.AttachmentBubbleMinWidth,
            batchBubbleMinWidth(hasMedia = false, hasText = false, hasAttachments = true),
        )
    }
}
