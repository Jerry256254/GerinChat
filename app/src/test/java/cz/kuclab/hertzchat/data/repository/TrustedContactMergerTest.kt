package cz.kuclab.hertzchat.data.repository

import cz.kuclab.hertzchat.data.db.ContactEntity
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TrustedContactMergerTest {
    private val previous = ContactEntity(
        contactId = "friend",
        nickname = "Old name",
        identityKeyBytes = byteArrayOf(1),
        i2pDestination = "old-destination",
        avatarPath = "/avatar.jpg",
        pinned = true,
        pinOrder = 7,
        blocked = true,
        addedAt = 123L,
        lastSeenOnlineAt = 456L,
        pushTopic = "old-topic",
    )

    @Test
    fun repeatedHandshakePreservesLocalOnlyFields() {
        val merged = mergeTrustedContact(
            previous = previous,
            contactId = "friend",
            nickname = "New name",
            identityKeyBytes = byteArrayOf(2, 3),
            i2pDestination = "new-destination",
            pushTopic = null,
            addedAtMs = 999L,
        )

        assertEquals("New name", merged.nickname)
        assertEquals("new-destination", merged.i2pDestination)
        assertArrayEquals(byteArrayOf(2, 3), merged.identityKeyBytes)
        assertEquals("old-topic", merged.pushTopic)
        assertEquals("/avatar.jpg", merged.avatarPath)
        assertTrue(merged.pinned)
        assertEquals(7, merged.pinOrder)
        assertTrue(merged.blocked)
        assertEquals(123L, merged.addedAt)
        assertEquals(456L, merged.lastSeenOnlineAt)
    }

    @Test
    fun newTopicReplacesOldOneAndNewContactGetsFreshDefaults() {
        val updated = mergeTrustedContact(previous, "friend", "Name", byteArrayOf(2), "dest", "new-topic", 999L)
        assertEquals("new-topic", updated.pushTopic)

        val fresh = mergeTrustedContact(null, "new", "Name", byteArrayOf(4), "dest", null, 999L)
        assertEquals(999L, fresh.addedAt)
        assertFalse(fresh.pinned)
        assertFalse(fresh.blocked)
        assertNull(fresh.avatarPath)
        assertNull(fresh.pushTopic)
    }
}
