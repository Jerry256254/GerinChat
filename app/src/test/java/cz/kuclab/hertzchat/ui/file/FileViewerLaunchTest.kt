package cz.kuclab.hertzchat.ui.file

import cz.kuclab.hertzchat.data.db.DeliveryState
import cz.kuclab.hertzchat.data.db.MessageEntity
import cz.kuclab.hertzchat.data.db.MessageType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FileViewerLaunchTest {
    @Test
    fun `viewer takes the chat row that was just opened`() {
        val message = sample("file-1")
        FileViewerLaunch.offer(message)
        assertEquals(message, FileViewerLaunch.take("file-1"))
        assertNull(FileViewerLaunch.take("file-1"))
    }

    @Test
    fun `a different message id does not consume the pending row`() {
        val message = sample("file-2")
        FileViewerLaunch.offer(message)
        assertNull(FileViewerLaunch.take("other"))
        assertEquals(message, FileViewerLaunch.take("file-2"))
    }

    @Test
    fun `preview lines keep blank rows`() {
        assertEquals(listOf("a", "", "b"), previewTextLines("a\n\nb"))
        assertEquals(listOf(""), previewTextLines(""))
    }

    private fun sample(id: String) = MessageEntity(
        messageId = id,
        contactId = "self",
        fromMe = true,
        type = MessageType.FILE,
        text = null,
        mediaPath = "/tmp/$id.txt",
        mediaMimeType = "text/plain",
        mediaFileName = "$id.txt",
        timestamp = 1L,
        deliveryState = DeliveryState.DELIVERED,
    )
}
