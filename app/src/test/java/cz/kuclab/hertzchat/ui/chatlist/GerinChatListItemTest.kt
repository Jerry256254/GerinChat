package cz.kuclab.hertzchat.ui.chatlist

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Contract for the permanent Gerin assistant row: stable namespaced id, GERIN
 * kind, unpinned by default, takes part in the shared sort, never counts as a
 * real thread for the empty state and is never blockable.
 */
class GerinChatListItemTest {

    private fun contactItem(
        id: String,
        kind: ChatListItemKind = ChatListItemKind.CONTACT,
        pinned: Boolean = false,
        pinOrder: Int = 0,
        lastMessageAt: Long? = null,
    ) = ChatListItem(
        contactId = id,
        nickname = id,
        avatarPath = null,
        pinned = pinned,
        pinOrder = pinOrder,
        lastMessagePreview = null,
        lastMessageAt = lastMessageAt,
        kind = kind,
    )

    private fun gerin(pinState: GerinPinState = GerinPinState()) =
        gerinChatListItem(nickname = "Gerin", subtitle = "Official Gerin app channel", pinState = pinState)

    @Test
    fun `factory uses the stable namespaced id and GERIN kind`() {
        val item = gerin()
        assertEquals("assistant:gerin", GERIN_CONTACT_ID)
        assertEquals(GERIN_CONTACT_ID, item.contactId)
        assertEquals(ChatListItemKind.GERIN, item.kind)
        assertEquals("Gerin", item.nickname)
        // The subtitle takes the place of a last-message preview; there is no thread.
        assertEquals("Official Gerin app channel", item.lastMessagePreview)
        assertNull(item.lastMessageAt)
        assertNull(item.avatarPath)
        assertEquals(0, item.unreadCount)
        assertFalse(item.isSelf)
    }

    @Test
    fun `default pin state is unpinned with zero pinOrder`() {
        assertFalse(GerinPinState().pinned)
        assertEquals(0, GerinPinState().pinOrder)
        val item = gerin()
        assertFalse(item.pinned)
        assertEquals(0, item.pinOrder)
    }

    @Test
    fun `factory applies the persisted manual pin state`() {
        val item = gerin(GerinPinState(pinned = true, pinOrder = 3))
        assertTrue(item.pinned)
        assertEquals(3, item.pinOrder)
    }

    @Test
    fun `gerin row key is namespaced and disjoint from every other row key`() {
        val gerinKey = chatListRowKey(gerin())
        assertEquals("GERIN:assistant:gerin", gerinKey)
        val keys = listOf(
            gerinKey,
            // A real contact or group can never hold the namespaced id, but even
            // if one did, the kind prefix keeps the lazy keys distinct.
            chatListRowKey(contactItem(GERIN_CONTACT_ID, ChatListItemKind.CONTACT)),
            chatListRowKey(contactItem(GERIN_CONTACT_ID, ChatListItemKind.GROUP)),
            incomingRequestRowKey(GERIN_CONTACT_ID),
        )
        assertEquals(keys.size, keys.distinct().size)
    }

    @Test
    fun `unpinned gerin sorts below active threads and above equally idle ones`() {
        // The ViewModel places the Gerin row first in the input list; the stable
        // sort keeps it ahead of other zero-recency rows but below active ones.
        val sorted = sortChatListItems(
            listOf(
                gerin(),
                contactItem("active", lastMessageAt = 5L),
                contactItem("idle"),
            ),
        ).map { it.contactId }
        assertEquals(listOf("active", GERIN_CONTACT_ID, "idle"), sorted)
    }

    @Test
    fun `pinned gerin joins the pinned section in hand-set pinOrder`() {
        val sorted = sortChatListItems(
            listOf(
                contactItem("pin-first", pinned = true, pinOrder = 0),
                contactItem("recent", lastMessageAt = 99L),
                gerin(GerinPinState(pinned = true, pinOrder = 1)),
                contactItem("pin-last", pinned = true, pinOrder = 2),
            ),
        ).map { it.contactId }
        assertEquals(listOf("pin-first", GERIN_CONTACT_ID, "pin-last", "recent"), sorted)
    }

    @Test
    fun `gerin alone never counts as a real thread for the empty state`() {
        assertFalse(hasRealChatThreads(emptyList()))
        assertFalse(hasRealChatThreads(listOf(gerin())))
        assertFalse(hasRealChatThreads(listOf(gerin(GerinPinState(pinned = true, pinOrder = 0)))))
        assertTrue(hasRealChatThreads(listOf(gerin(), contactItem("real"))))
        assertTrue(hasRealChatThreads(listOf(contactItem("g", ChatListItemKind.GROUP))))
    }

    @Test
    fun `only the exact namespaced id is recognized as gerin`() {
        assertTrue(isGerinContactId(GERIN_CONTACT_ID))
        assertTrue(isGerinContactId("assistant:gerin"))
        assertFalse(isGerinContactId("assistant:gerin2"))
        assertFalse(isGerinContactId("assistant:"))
        assertFalse(isGerinContactId("some-contact-hash"))
        assertFalse(isGerinContactId(""))
    }
}
