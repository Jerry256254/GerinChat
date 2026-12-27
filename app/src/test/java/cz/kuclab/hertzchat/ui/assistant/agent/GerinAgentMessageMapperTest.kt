package cz.kuclab.hertzchat.ui.assistant.agent

import cz.kuclab.hertzchat.data.db.MessageType
import cz.kuclab.hertzchat.network.agent.AgentAttachment
import cz.kuclab.hertzchat.network.agent.AgentMessage
import cz.kuclab.hertzchat.network.agent.features.AgentSpace
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GerinAgentMessageMapperTest {
    @Test
    fun `downloaded images GIF and videos use native media rows`() {
        assertEquals(MessageType.IMAGE, agentAttachmentUiType(attachment("a.png", "image/png", local = true)))
        assertEquals(MessageType.IMAGE, agentAttachmentUiType(attachment("a.gif", "image/gif", local = true)))
        assertEquals(
            MessageType.VIDEO,
            agentAttachmentUiType(attachment("a.mp4", "application/octet-stream", local = true)),
        )
        assertEquals(
            MessageType.VIDEO,
            agentAttachmentUiType(attachment("a.webm", "video/webm", local = true)),
        )
    }

    @Test
    fun `remote media and Office documents stay file rows`() {
        assertEquals(MessageType.FILE, agentAttachmentUiType(attachment("a.png", "image/png", local = false)))
        assertEquals(
            MessageType.FILE,
            agentAttachmentUiType(attachment("a.pptx", "application/octet-stream", local = true)),
        )
        assertEquals(
            MessageType.FILE,
            agentAttachmentUiType(attachment("a.pdf", "application/pdf", local = true)),
        )
    }

    @Test
    fun `Space cards are derived only for final agent messages`() {
        val text = "Worked in [Aircraft](https://heygerin.com/app/spaces/space1)"
        val spaces = listOf(space())
        val agent = message(text, fromMe = false, final = true)
        val user = message(text, fromMe = true, final = true)
        val draft = message(text, fromMe = false, final = false)
        val deleted = message(text, fromMe = false, final = true, deleted = true)

        assertEquals(
            listOf("space1"),
            gerinAgentMessageRows(listOf(agent), spaces).single().spaceCards.map { it.id },
        )
        assertTrue(gerinAgentMessageRows(listOf(user), spaces).single().spaceCards.isEmpty())
        assertTrue(gerinAgentMessageRows(listOf(draft), spaces).single().spaceCards.isEmpty())
        assertTrue(gerinAgentMessageRows(listOf(deleted), spaces).single().spaceCards.isEmpty())
    }

    @Test
    fun `structured content is parsed and duplicate legacy Space cards are removed`() {
        val agent = message(
            "Worked in [Aircraft](https://heygerin.com/app/spaces/space1)",
            fromMe = false,
            final = true,
        ).copy(
            contentJson = """{"format":"github-flavored-markdown","blocks":[{"type":"markdown","text":"hello","html":"<p>hello</p>"}]}""",
            spacesJson = """[{"id":"space1","name":"Aircraft Register","url":"https://heygerin.com/app/spaces/space1","public":true}]""",
        )
        val row = gerinAgentMessageRows(listOf(agent), listOf(space())).single()
        assertNotNull(row.structuredContent)
        assertEquals(1, row.structuredSpaces.size)
        assertTrue(row.spaceCards.isEmpty())
    }

    @Test
    fun `handover-only messages do not create an empty text bubble`() {
        val handover = message("", fromMe = false, final = true).copy(
            handoverJson = """{"id":"req-1","session":"main","reason":"login"}""",
        )
        val row = gerinAgentMessageRows(listOf(handover)).single()
        assertNull(row.group)
        assertEquals(handover.handoverJson, row.message.handoverJson)
        assertEquals(
            0.5f to 0.5f,
            previewTap(
                offsetX = 50f,
                offsetY = 50f,
                box = androidx.compose.ui.unit.IntSize(100, 100),
                imageWidth = 100,
                imageHeight = 100,
            ),
        )
        assertEquals("example.test", tabLabel("https://www.example.test/path"))
    }

    @Test
    fun `outgoing messages map immediately and widget fences become structured cards`() {
        val outgoing = message("ahoj", fromMe = true, final = true).copy(seq = 0L)
        assertEquals("ahoj", gerinAgentMessageRows(listOf(outgoing)).single().message.text)
        val history = listOf(
            message("older", fromMe = true, final = true).copy(messageId = "u1", seq = 1L, createdAtEpochMs = 1L),
            message("reply", fromMe = false, final = true).copy(messageId = "a1", seq = 2L, createdAtEpochMs = 2L),
            outgoing.copy(messageId = "u2", clientMessageId = "u2", createdAtEpochMs = 3L),
        )
        val firstPaint = visibleGerinAgentRows(emptyList(), history)
        assertEquals(listOf("u1", "a1", "u2"), firstPaint.map { it.message.messageId })
        assertTrue(firstPaint.all { it.structuredContent == null })
        val previous = gerinAgentMessageRows(history.take(2))
        val kept = visibleGerinAgentRows(previous, history)
        assertEquals(listOf("u1", "a1", "u2"), kept.map { it.message.messageId })
        warmGerinAgentMessageRows(history)
        val warmed = visibleGerinAgentRows(emptyList(), history)
        assertEquals(listOf("u1", "a1", "u2"), warmed.map { it.message.messageId })

        val widget = message(
            """
            ```gerin-widget
            {"version":1,"type":"card","title":"Stav","facts":[{"label":"OK","value":"Ano"}]}
            ```
            """.trimIndent(),
            fromMe = false,
            final = true,
        )
        val row = gerinAgentMessageRows(listOf(widget)).single()
        assertNotNull(row.structuredContent)
        assertTrue(row.structuredContent!!.blocks.any { it is cz.kuclab.hertzchat.network.agent.features.AgentContentBlock.Widget })
    }

    private fun attachment(name: String, mime: String, local: Boolean) = AgentAttachment(
        attachmentId = "file1",
        fileName = name,
        mimeType = mime,
        sizeBytes = 12L,
        localPath = if (local) "/private/$name" else null,
    )

    private fun message(
        text: String,
        fromMe: Boolean,
        final: Boolean,
        deleted: Boolean = false,
    ) = AgentMessage(
        linkId = "link1",
        messageId = "message1",
        seq = 1L,
        fromMe = fromMe,
        text = text,
        createdAtEpochMs = 1L,
        isFinal = final,
        deleted = deleted,
    )

    private fun space() = AgentSpace(
        id = "space1",
        name = "Aircraft Register",
        isPublic = true,
        createdAtEpochMs = 0L,
        updatedAtEpochMs = 0L,
        url = "https://heygerin.com/app/spaces/space1",
        title = null,
        description = null,
        imageUrl = null,
    )
}
