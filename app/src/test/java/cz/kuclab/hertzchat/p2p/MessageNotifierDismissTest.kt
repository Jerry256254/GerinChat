package cz.kuclab.hertzchat.p2p

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MessageNotifierDismissTest {
    @Test
    fun `opening a thread matches every notification posted for that contact`() {
        assertTrue(notificationBelongsToThread("contact-1", "contact-1"))
        assertFalse(notificationBelongsToThread("contact-2", "contact-1"))
        assertFalse(notificationBelongsToThread(null, "contact-1"))
        assertFalse(notificationBelongsToThread("friend_requests", "contact-1"))
    }
}
