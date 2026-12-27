package cz.kuclab.hertzchat.data.db

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MessageGroupingTest {
    @Test
    fun `ordinary messages stay separate and ordered`() {
        val groups = groupLogicalMessages(listOf(message("b", timestamp = 2), message("a", timestamp = 1)))

        assertEquals(listOf("a", "b"), groups.map { it.key })
        assertTrue(groups.all { it.items.size == 1 })
    }

    @Test
    fun `batch items form one group in batch index order`() {
        val groups = groupLogicalMessages(
            listOf(
                message("photo-2", "batch-1", 2, 3, timestamp = 10),
                message("text", "batch-1", 0, 3, timestamp = 10),
                message("photo-1", "batch-1", 1, 3, timestamp = 10),
            ),
        )

        assertEquals(1, groups.size)
        assertEquals("batch:batch-1", groups.single().key)
        assertEquals(listOf("text", "photo-1", "photo-2"), groups.single().items.map { it.messageId })
    }

    @Test
    fun `different batches never merge`() {
        val groups = groupLogicalMessages(
            listOf(
                message("a", "one", 0, 2, timestamp = 1),
                message("b", "one", 1, 2, timestamp = 1),
                message("c", "two", 0, 2, timestamp = 2),
                message("d", "two", 1, 2, timestamp = 2),
            ),
        )

        assertEquals(setOf("batch:one", "batch:two"), groups.map { it.key }.toSet())
        assertTrue(groups.all { it.items.size == 2 })
    }

    @Test
    fun `shared animation clock is needed only for actual outgoing pending rows`() {
        val sent = groupLogicalMessages(listOf(message("sent", timestamp = 1)))
        assertFalse(hasPendingOutgoingMessages(sent))

        val pending = groupLogicalMessages(
            listOf(message("pending", timestamp = 2, deliveryState = DeliveryState.SENDING)),
        )
        assertTrue(hasPendingOutgoingMessages(pending))

        val incomingPending = groupLogicalMessages(
            listOf(message("incoming", timestamp = 3, fromMe = false, deliveryState = DeliveryState.PENDING)),
        )
        assertFalse(hasPendingOutgoingMessages(incomingPending))
    }

    @Test
    fun `cheap first paint keeps every message and newest first`() {
        val rows = cz.kuclab.hertzchat.ui.chat.cheapDisplayMessageGroups(
            listOf(
                message("old", timestamp = 1),
                message("new", timestamp = 2),
            ),
        )
        assertEquals(listOf("new", "old"), rows.map { it.key })
        assertEquals(1, rows.first().items.size)
    }

    private fun message(
        id: String,
        batchId: String? = null,
        batchIndex: Int = 0,
        batchTotal: Int = 1,
        timestamp: Long,
        fromMe: Boolean = true,
        deliveryState: DeliveryState = DeliveryState.SENT,
    ) = MessageEntity(
        messageId = id,
        contactId = "thread",
        fromMe = fromMe,
        type = MessageType.TEXT,
        text = id,
        timestamp = timestamp,
        seq = timestamp,
        deliveryState = deliveryState,
        batchId = batchId,
        batchIndex = batchIndex,
        batchTotal = batchTotal,
    )
}
