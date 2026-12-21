package cz.kuclab.hertzchat.ui.chat

import cz.kuclab.hertzchat.data.db.DeliveryState
import cz.kuclab.hertzchat.data.db.MessageEntity
import cz.kuclab.hertzchat.data.db.MessageType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeliveryPrivacyTest {
    private fun message(id: String, state: DeliveryState) = MessageEntity(
        messageId = id,
        contactId = "peer",
        fromMe = true,
        type = MessageType.TEXT,
        timestamp = 1L,
        deliveryState = state,
    )

    @Test
    fun `delivered and legacy read rows are indistinguishable from sent`() {
        assertEquals(DeliveryState.SENT, privateDeliveryState(listOf(message("1", DeliveryState.SENT))))
        assertEquals(DeliveryState.SENT, privateDeliveryState(listOf(message("2", DeliveryState.DELIVERED))))
        assertEquals(DeliveryState.SENT, privateDeliveryState(listOf(message("3", DeliveryState.READ))))
    }

    @Test
    fun `failure is not hidden by another sent item in a batch`() {
        val state = privateDeliveryState(
            listOf(message("1", DeliveryState.SENT), message("2", DeliveryState.FAILED)),
        )
        assertEquals(DeliveryState.FAILED, state)
    }

    @Test
    fun `pending work keeps its progress state`() {
        val state = privateDeliveryState(
            listOf(message("1", DeliveryState.SENT), message("2", DeliveryState.SENDING)),
        )
        assertEquals(DeliveryState.PENDING, state)
    }

    @Test
    fun `only active work has a visible delivery indicator`() {
        assertTrue(deliveryIndicatorVisible(DeliveryState.PENDING))
        assertTrue(deliveryIndicatorVisible(DeliveryState.SENDING))
        assertFalse(deliveryIndicatorVisible(DeliveryState.SENT))
        assertFalse(deliveryIndicatorVisible(DeliveryState.DELIVERED))
        assertFalse(deliveryIndicatorVisible(DeliveryState.READ))
        assertFalse(deliveryIndicatorVisible(DeliveryState.FAILED))
    }
}
