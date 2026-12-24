package cz.kuclab.hertzchat.data.agent

import cz.kuclab.hertzchat.data.agent.AgentLocalCodec.decodeAttachments
import cz.kuclab.hertzchat.data.agent.AgentLocalCodec.decodeOutgoing
import cz.kuclab.hertzchat.data.agent.AgentLocalCodec.encodeAttachments
import cz.kuclab.hertzchat.data.agent.AgentLocalCodec.encodeOutgoing
import cz.kuclab.hertzchat.data.agent.AgentLocalCodec.mergeReceiptAttachments
import cz.kuclab.hertzchat.data.agent.AgentLocalCodec.toEntity
import cz.kuclab.hertzchat.data.agent.AgentLocalCodec.toModel
import cz.kuclab.hertzchat.data.db.AgentMessageEntity
import cz.kuclab.hertzchat.network.agent.AgentAttachment
import cz.kuclab.hertzchat.network.agent.AgentContractException
import cz.kuclab.hertzchat.network.agent.AgentOutgoingAttachment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AgentLocalCodecTest {
    @Test
    fun `attachment metadata round trips without losing local paths or checksums`() {
        val original = listOf(
            AgentAttachment("a1", "photo.png", "image/png", 123L, "/private/photo", "a".repeat(64)),
            AgentAttachment("a2", "document.pdf", "application/pdf", 456L),
        )
        assertEquals(original, decodeAttachments(encodeAttachments(original)))
    }

    @Test
    fun `malformed local checksum is rejected`() {
        val malformed = """[{"attachmentId":"a1","fileName":"photo.png","mimeType":"image/png","sizeBytes":123,"checksum":"bad"}]"""
        try {
            decodeAttachments(malformed)
            throw AssertionError("accepted malformed checksum")
        } catch (expected: AgentContractException) {
            // expected
        }
    }

    @Test
    fun `outbox metadata round trips idempotency ids`() {
        val original = listOf(
            AgentOutgoingAttachment("upload-1", "/private/upload", "a.txt", "text/plain", 10L, "attachment-1"),
        )
        assertEquals(original, decodeOutgoing(encodeOutgoing(original)))
    }

    @Test
    fun `canonical receipt metadata replaces placeholders but keeps local files`() {
        val local = listOf(
            AgentAttachment("upload-local", "old.png", "image/png", 123L, "/private/photo"),
            AgentAttachment("a2", "old.pdf", "application/pdf", 456L, "/private/document", "b".repeat(64)),
        )
        val receipt = listOf(
            AgentAttachment("a1", "canonical.png", "image/png", 123L),
            AgentAttachment("a2", "canonical.pdf", "application/pdf", 456L),
        )
        val merged = mergeReceiptAttachments(receipt, local)
        assertEquals("canonical.png", merged[0].fileName)
        assertEquals("/private/photo", merged[0].localPath)
        assertEquals("canonical.pdf", merged[1].fileName)
        assertEquals("/private/document", merged[1].localPath)
        assertEquals("b".repeat(64), merged[1].checksum)
    }

    @Test
    fun `receipt attachment count mismatch fails before local state changes`() {
        try {
            mergeReceiptAttachments(
                listOf(AgentAttachment("a1", "a.txt", "text/plain", 1L)),
                emptyList(),
            )
            throw AssertionError("accepted attachment count mismatch")
        } catch (expected: AgentContractException) {
            // expected
        }
    }

    @Test
    fun `reordered attachments keep the correct local pair`() {
        val local = listOf(
            AgentAttachment("a1", "one.txt", "text/plain", 1L, "/private/one"),
            AgentAttachment("a2", "two.txt", "text/plain", 2L, "/private/two"),
        )
        val receipt = listOf(
            AgentAttachment("a2", "two-canonical.txt", "text/plain", 2L),
            AgentAttachment("a1", "one-canonical.txt", "text/plain", 1L),
        )
        val merged = mergeReceiptAttachments(receipt, local)
        assertEquals("/private/two", merged[0].localPath)
        assertEquals("/private/one", merged[1].localPath)
    }

    @Test
    fun `duplicate or ambiguous attachment mappings are rejected`() {
        val local = listOf(
            AgentAttachment("local-1", "one.txt", "text/plain", 1L, "/private/one"),
            AgentAttachment("local-2", "two.txt", "text/plain", 1L, "/private/two"),
        )
        val ambiguous = listOf(
            AgentAttachment("remote-1", "one.txt", "text/plain", 1L),
            AgentAttachment("remote-2", "two.txt", "text/plain", 1L),
        )
        try {
            mergeReceiptAttachments(ambiguous, local)
            throw AssertionError("accepted ambiguous equal-size mapping")
        } catch (expected: AgentContractException) {
            // expected
        }
        try {
            mergeReceiptAttachments(listOf(ambiguous[0], ambiguous[0]), local)
            throw AssertionError("accepted duplicate remote ids")
        } catch (expected: AgentContractException) {
            // expected
        }
        try {
            mergeReceiptAttachments(
                listOf(AgentAttachment("local-1", "one.txt", "text/plain", 2L)),
                listOf(local[0]),
            )
            throw AssertionError("accepted exact-id size mismatch")
        } catch (expected: AgentContractException) {
            // expected
        }
    }

    @Test
    fun `missing receipt size and MIME inherit only from the matched validated upload`() {
        val local = AgentAttachment("upload", "photo.png", "image/png", 123L, "/private/photo")
        val receipt = AgentAttachment("remote", "attachment", "application/octet-stream", 0L)
        val merged = mergeReceiptAttachments(listOf(receipt), listOf(local)).single()
        assertEquals("photo.png", merged.fileName)
        assertEquals("image/png", merged.mimeType)
        assertEquals(123L, merged.sizeBytes)
        assertEquals("/private/photo", merged.localPath)
    }

    @Test
    fun `receipt MIME parameters and casing are normalized but conflicts fail closed`() {
        val local = AgentAttachment("a", "a.txt", "text/plain", 10L, "/private/a")
        val normalized = mergeReceiptAttachments(
            listOf(AgentAttachment("a", "a.txt", "Text/Plain; charset=utf-8", 10L)),
            listOf(local),
        ).single()
        assertEquals("text/plain", normalized.mimeType)
        try {
            mergeReceiptAttachments(
                listOf(AgentAttachment("a", "a.txt", "image/png", 10L)),
                listOf(local),
            )
            throw AssertionError("accepted explicit receipt MIME conflict")
        } catch (expected: AgentContractException) {
            // expected
        }
    }

    @Test
    fun `message origin and legacy archived flag round trip without being cleared`() {
        val entity = AgentMessageEntity(
            linkId = "storage",
            messageId = "message",
            clientMessageId = "client",
            seq = 4L,
            fromMe = true,
            text = "text",
            timestamp = 4L,
            revision = 1L,
            replyToOrigin = null,
            deleted = false,
            archived = true,
            deliveryState = "SENT",
            attachmentsJson = "[]",
            sourceLinkId = "origin",
        )
        val model = with(AgentLocalCodec) { entity.toModel() }
        assertEquals("origin", model.sourceLinkId)
        assertEquals(true, model.archived)
        assertEquals(entity, with(AgentLocalCodec) { model.toEntity() })
    }

    @Test
    fun `JSON null local path stays absent rather than becoming a path`() {
        val attachment = decodeAttachments(
            """[{"attachmentId":"a","fileName":"a.txt","mimeType":"text/plain","sizeBytes":1,"localPath":null}]""",
        ).single()
        assertNull(attachment.localPath)
    }

    @Test
    fun `malformed local metadata fails closed`() {
        listOf("not-json", "{}", "[{\"fileName\":\"missing-id\"}]").forEach { value ->
            try {
                decodeAttachments(value)
                throw AssertionError("accepted malformed attachments: $value")
            } catch (expected: AgentContractException) {
                // expected
            }
        }
        try {
            decodeOutgoing("[{\"path\":\"/tmp/no-id\"}]")
            throw AssertionError("accepted malformed outbox")
        } catch (expected: AgentContractException) {
            // expected
        }
    }
}
