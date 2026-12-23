package cz.kuclab.hertzchat.ui.chatlist

import cz.kuclab.hertzchat.network.agent.AgentAttachment
import cz.kuclab.hertzchat.network.agent.AgentMessage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GerinPreviewTest {
    private val labels = ChatListPreviewLabels(
        photo = "Photo",
        video = "Video",
        voice = "Voice",
        file = "File",
        fromMeFormat = "You: %1\$s",
        textPlusAttachmentsFormat = "%1\$s (+%2\$d)",
        photosCountFormat = "Photos (%1\$d)",
        attachmentsCountFormat = "Attachments (%1\$d)",
    )

    private fun message(
        id: String,
        text: String = "",
        fromMe: Boolean = false,
        timestamp: Long = 1L,
        seq: Long = 1L,
        deleted: Boolean = false,
        replyToOrigin: String? = null,
        attachments: List<AgentAttachment> = emptyList(),
        isFinal: Boolean = true,
    ) = AgentMessage(
        linkId = "link",
        messageId = id,
        seq = seq,
        fromMe = fromMe,
        text = text,
        createdAtEpochMs = timestamp,
        replyToOrigin = replyToOrigin,
        deleted = deleted,
        attachments = attachments,
        isFinal = isFinal,
    )

    private fun attachment(
        id: String,
        mime: String,
        name: String = "file.bin",
        localPath: String? = null,
    ) = AgentAttachment(
        attachmentId = id,
        fileName = name,
        mimeType = mime,
        sizeBytes = 1L,
        localPath = localPath,
    )

    @Test
    fun `no visible messages produces no preview`() {
        assertNull(latestGerinPreview(emptyList(), labels))
        assertNull(latestGerinPreview(listOf(message("deleted", deleted = true)), labels))
    }

    @Test
    fun `latest visible text and timestamp drive the row`() {
        val preview = latestGerinPreview(
            listOf(
                message("old", text = "old", timestamp = 1L),
                message("new", text = "new", timestamp = 2L),
                message("deleted", text = "hidden", timestamp = 3L, deleted = true),
            ),
            labels,
        )
        assertEquals(GerinPreview("new", 2L), preview)
        val item = gerinChatListItem("Gerin", preview?.text, lastMessageAt = preview?.timestamp)
        assertEquals("new", item.lastMessagePreview)
        assertEquals(2L, item.lastMessageAt)
    }

    @Test
    fun `outgoing multiline text uses first line and no origin metadata`() {
        val preview = latestGerinPreview(
            listOf(
                message(
                    "m",
                    text = "first\nsecond",
                    fromMe = true,
                    replyToOrigin = "web",
                ),
            ),
            labels,
        )
        assertEquals("You: first", preview?.text)
    }

    @Test
    fun `single attachment uses the same media labels as other chats`() {
        val image = latestGerinPreview(
            listOf(
                message(
                    "i",
                    attachments = listOf(attachment("i", "image/png", "image.png", "/tmp/image.png")),
                ),
            ),
            labels,
        )
        assertEquals("Photo", image?.text)
        val remoteImage = latestGerinPreview(
            listOf(message("r", attachments = listOf(attachment("r", "image/png", "remote.png")))),
            labels,
        )
        assertEquals("remote.png", remoteImage?.text)
        val file = latestGerinPreview(
            listOf(message("f", attachments = listOf(attachment("f", "application/pdf", "dok.pdf")))),
            labels,
        )
        assertEquals("dok.pdf", file?.text)
    }

    @Test
    fun `text and multiple attachments are counted once`() {
        val preview = latestGerinPreview(
            listOf(
                message(
                    "m",
                    text = "caption",
                    fromMe = true,
                    attachments = listOf(
                        attachment("a", "image/png"),
                        attachment("b", "image/jpeg"),
                    ),
                ),
            ),
            labels,
        )
        assertEquals("You: caption (+2)", preview?.text)
    }

    @Test
    fun `blank and non final newest rows never hide the previous visible preview`() {
        val preview = latestGerinPreview(
            listOf(
                message("visible", text = "visible", timestamp = 1L),
                message("blank", text = "", timestamp = 2L),
                message("partial", text = "partial", timestamp = 3L, isFinal = false),
            ),
            labels,
        )
        assertEquals("visible", preview?.text)
        assertEquals(1L, preview?.timestamp)
    }

    @Test
    fun `timestamp seq and message id provide deterministic tie breaks`() {
        val preview = latestGerinPreview(
            listOf(
                message("a", text = "a", timestamp = 5L, seq = 2L),
                message("b", text = "b", timestamp = 5L, seq = 3L),
                message("c", text = "c", timestamp = 5L, seq = 3L),
            ),
            labels,
        )
        assertEquals("c", preview?.text)
    }
}
