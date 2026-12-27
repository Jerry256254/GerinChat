package cz.kuclab.hertzchat.data.agent

import cz.kuclab.hertzchat.network.agent.AgentAttachment
import cz.kuclab.hertzchat.network.agent.AgentDeliveryState
import cz.kuclab.hertzchat.network.agent.AgentMessage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentConversationTest {
    private fun message(
        id: String,
        linkId: String = "storage",
        sourceLinkId: String? = "origin",
        clientMessageId: String? = null,
        seq: Long = 1L,
        revision: Long = 0L,
        fromMe: Boolean = true,
        deleted: Boolean = false,
        deliveryState: AgentDeliveryState = AgentDeliveryState.SENT,
        attachments: List<AgentAttachment> = emptyList(),
    ) = AgentMessage(
        linkId = linkId,
        messageId = id,
        clientMessageId = clientMessageId,
        seq = seq,
        fromMe = fromMe,
        text = id,
        createdAtEpochMs = seq,
        revision = revision,
        deleted = deleted,
        deliveryState = deliveryState,
        attachments = attachments,
        sourceLinkId = sourceLinkId,
    )

    @Test
    fun `canonical message stored under two links appears once with newest revision`() {
        val result = dedupeConversationMessages(
            listOf(
                message("m", linkId = "old", seq = 4L, revision = 0L),
                message("m", linkId = "new", seq = 4L, revision = 2L),
            ),
        )
        assertEquals(1, result.size)
        assertEquals("new", result.single().linkId)
        assertEquals(2L, result.single().revision)
    }

    @Test
    fun `optimistic and canonical rows merge only for the same origin and client key`() {
        val result = dedupeConversationMessages(
            listOf(
                message(
                    "client-1",
                    clientMessageId = "client-1",
                    sourceLinkId = "A",
                    seq = 0L,
                    deliveryState = AgentDeliveryState.SENDING,
                ),
                message(
                    "server-1",
                    clientMessageId = "client-1",
                    sourceLinkId = "A",
                    seq = 8L,
                ),
            ),
        )
        assertEquals(1, result.size)
        assertEquals("server-1", result.single().messageId)
    }

    @Test
    fun `same client key from different devices never collapses optimistic messages`() {
        val result = dedupeConversationMessages(
            listOf(
                message(
                    "shared-client",
                    sourceLinkId = "A",
                    clientMessageId = "shared-client",
                    seq = 0L,
                    deliveryState = AgentDeliveryState.SENDING,
                ),
                message(
                    "shared-client",
                    sourceLinkId = "B",
                    clientMessageId = "shared-client",
                    seq = 0L,
                    deliveryState = AgentDeliveryState.SENDING,
                ),
            ),
        )
        assertEquals(2, result.size)
        assertEquals(setOf("A", "B"), result.map { it.sourceLinkId }.toSet())
    }

    @Test
    fun `same client key from different devices remains distinct after canonical echo`() {
        val result = dedupeConversationMessages(
            listOf(
                message("server-a", sourceLinkId = "A", clientMessageId = "shared", seq = 1L),
                message("server-b", sourceLinkId = "B", clientMessageId = "shared", seq = 2L),
            ),
        )
        assertEquals(2, result.size)
    }

    @Test
    fun `conversation tombstone wins across storage copies`() {
        val result = dedupeConversationMessages(
            listOf(
                message("m", linkId = "old", seq = 4L),
                message("m", linkId = "new", seq = 5L, deleted = true),
            ),
        )
        assertEquals(1, result.size)
        assertTrue(result.single().deleted)
    }

    @Test
    fun `downloaded local attachment wins over an equivalent metadata only copy`() {
        val downloaded = message(
            "m",
            linkId = "old",
            seq = 4L,
            attachments = listOf(
                AgentAttachment("a", "a.txt", "text/plain", 1L, "/tmp/a.txt"),
            ),
        )
        val metadataOnly = message("m", linkId = "new", seq = 4L)
        val result = dedupeConversationMessages(listOf(metadataOnly, downloaded), preferredLinkId = "new")
        assertEquals("/tmp/a.txt", result.single().attachments.single().localPath)
    }

    @Test
    fun `published history stays visible and only appends new cloud rows`() {
        val local = listOf(
            message("old-user", seq = 1L, fromMe = true),
            message("old-agent", seq = 2L, fromMe = false),
            message("last-user", seq = 3L, fromMe = true),
            message("last-agent", seq = 4L, fromMe = false),
        )
        assertEquals(local, mergePublishedAgentHistory(local, emptyList()))
        val appended = mergePublishedAgentHistory(
            local,
            local + message("new-agent", seq = 5L, fromMe = false),
        )
        assertEquals(listOf("old-user", "old-agent", "last-user", "last-agent", "new-agent"), appended.map { it.messageId })
        val partialCloud = mergePublishedAgentHistory(local, local.takeLast(2))
        assertEquals(listOf("old-user", "old-agent", "last-user", "last-agent"), partialCloud.map { it.messageId })
    }
}
