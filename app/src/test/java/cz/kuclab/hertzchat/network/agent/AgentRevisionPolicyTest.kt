package cz.kuclab.hertzchat.network.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentRevisionPolicyTest {
    @Test
    fun `same seq final revision replaces a stored partial`() {
        assertTrue(
            shouldApplyAgentMessageRevision(
                existingSeq = 7L,
                existingRevision = 0L,
                existingIsFinal = false,
                incomingSeq = 7L,
                incomingRevision = 1L,
                incomingFinal = true,
            ),
        )
    }

    @Test
    fun `partial cannot hide final or older revision cannot replace newer`() {
        assertFalse(
            shouldApplyAgentMessageRevision(7L, 1L, true, 7L, 0L, false),
        )
        assertFalse(
            shouldApplyAgentMessageRevision(7L, 2L, true, 8L, 1L, true),
        )
        assertFalse(
            shouldApplyAgentMessageRevision(7L, 1L, true, 7L, 1L, true),
        )
    }

    @Test
    fun `newer final revision is accepted`() {
        assertTrue(shouldApplyAgentMessageRevision(7L, 1L, true, 8L, 2L, true))
    }

    @Test
    fun `deleted tombstone rejects later revisions`() {
        assertFalse(
            shouldApplyAgentMessageRevision(
                existingSeq = 7L,
                existingRevision = 1L,
                existingIsFinal = true,
                incomingSeq = 8L,
                incomingRevision = 2L,
                incomingFinal = true,
                existingDeleted = true,
            ),
        )
    }

    @Test
    fun `receipt placeholder accepts canonical echo once but not a later duplicate`() {
        assertTrue(
            shouldApplyAgentMessageRevision(
                existingSeq = 57L,
                existingRevision = AGENT_RECEIPT_REVISION,
                existingIsFinal = true,
                incomingSeq = 57L,
                incomingRevision = 0L,
                incomingFinal = true,
            ),
        )
        assertFalse(
            shouldApplyAgentMessageRevision(
                existingSeq = 57L,
                existingRevision = AGENT_RECEIPT_REVISION,
                existingIsFinal = true,
                incomingSeq = 57L,
                incomingRevision = 0L,
                incomingFinal = false,
            ),
        )
        assertFalse(shouldApplyAgentMessageRevision(57L, 0L, true, 57L, 0L, true))
    }

    @Test
    fun `only a canonical echo triggers idempotent receipt recovery`() {
        assertFalse(agentEchoNeedsReceipt("client-1", null, null))
        assertFalse(agentEchoNeedsReceipt("client-1", "client-1", 0L))
        assertTrue(agentEchoNeedsReceipt("client-1", "server-message-1", 57L))
        assertTrue(agentEchoNeedsReceipt("client-1", "client-1", 57L))
    }

    @Test
    fun `exclusive cursor never re reads the delivered seq`() {
        assertEquals(0L, agentSyncRequestAfter(0L))
        assertEquals(1L, agentSyncRequestAfter(1L))
        assertEquals(7L, agentSyncRequestAfter(7L))
        assertEquals(7L, agentSyncRequestAfter(7L, floor = 7L))
        assertEquals(8L, agentSyncRequestAfter(8L, floor = 7L))
        assertEquals(7L, agentSyncRequestAfter(7L, floor = 6L))
    }

    @Test
    fun `retention floor allows the oldest minus one boundary`() {
        assertEquals(14L, agentRetentionFloor(10L, 15L))
        assertEquals(10L, agentRetentionFloor(10L, 11L))
        assertEquals(10L, agentRetentionFloor(10L, null))
        assertEquals(10L, agentRetentionFloor(10L, 0L))
        assertEquals(15L, agentSyncRequestAfter(15L, agentRetentionFloor(10L, 15L)))
        assertTrue(agentCursorBelowRetention(13L, 10L, 15L))
        assertFalse(agentCursorBelowRetention(14L, 10L, 15L))
        assertFalse(agentCursorBelowRetention(13L, 10L, null))
    }

    @Test
    fun `notification cursor stops at the first unposted message`() {
        val messages = listOf(8L, 9L, 10L).map { seq ->
            AgentMessage(
                linkId = "link",
                messageId = "m$seq",
                seq = seq,
                fromMe = false,
                createdAtEpochMs = 0L,
            )
        }
        assertEquals(8L, advancedAgentNotificationCursor(7L, messages, setOf(8L, 10L)))
        assertEquals(10L, advancedAgentNotificationCursor(7L, messages, setOf(8L, 9L, 10L)))
        assertEquals(7L, advancedAgentNotificationCursor(7L, messages, emptySet()))
    }

    @Test
    fun `receipt adopts real position only for local sentinel rows`() {
        assertEquals(57L to AGENT_RECEIPT_REVISION, agentReceiptPosition(-1L, 0L, 57L))
        assertEquals(57L to AGENT_RECEIPT_REVISION, agentReceiptPosition(0L, 0L, 57L))
        assertEquals(58L to 3L, agentReceiptPosition(58L, 3L, 57L))
    }

    @Test
    fun `attachment ids reject dot segments`() {
        assertTrue(isValidAgentAttachmentId("file-1.png"))
        assertFalse(isValidAgentAttachmentId("."))
        assertFalse(isValidAgentAttachmentId(".."))
        assertFalse(isValidAgentAttachmentId("../secret"))
    }
}
