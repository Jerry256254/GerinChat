package cz.kuclab.hertzchat.data.agent

import cz.kuclab.hertzchat.data.agent.AgentLocalCodec.decodeAttachments
import cz.kuclab.hertzchat.data.agent.AgentLocalCodec.decodeOutgoing
import cz.kuclab.hertzchat.data.agent.AgentLocalCodec.encodeAttachments
import cz.kuclab.hertzchat.data.agent.AgentLocalCodec.encodeOutgoing
import cz.kuclab.hertzchat.network.agent.AgentAttachment
import cz.kuclab.hertzchat.network.agent.AgentContractException
import cz.kuclab.hertzchat.network.agent.AgentOutgoingAttachment
import org.junit.Assert.assertEquals
import org.junit.Test

class AgentLocalCodecTest {
    @Test
    fun `attachment metadata round trips without losing local paths`() {
        val original = listOf(
            AgentAttachment("a1", "photo.png", "image/png", 123L, "/private/photo"),
            AgentAttachment("a2", "document.pdf", "application/pdf", 456L),
        )
        assertEquals(original, decodeAttachments(encodeAttachments(original)))
    }

    @Test
    fun `outbox metadata round trips idempotency ids`() {
        val original = listOf(
            AgentOutgoingAttachment("upload-1", "/private/upload", "a.txt", "text/plain", 10L, "attachment-1"),
        )
        assertEquals(original, decodeOutgoing(encodeOutgoing(original)))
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
