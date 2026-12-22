package cz.kuclab.hertzchat.ui.contacts

import cz.kuclab.hertzchat.ui.chatlist.GERIN_CONTACT_ID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class ContactsKeySpaceTest {
    @Test
    fun contactRowsHaveStableNamespacedKeys() {
        assertEquals("contact:abc", contactRowKey("abc"))
        assertEquals(contactRowKey("abc"), contactRowKey("abc"))
    }

    @Test
    fun contactAndGerinRowsCannotCollide() {
        assertNotEquals(GERIN_CONTACT_ID, contactRowKey(GERIN_CONTACT_ID))
        assertNotEquals(GERIN_CONTACT_ID, contactRowKey("shared-id"))
    }
}
