package cz.kuclab.hertzchat.ui.chatlist

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Contract for the chat-list order: pinned rows float above everything in
 * their hand-set order, unpinned rows follow by recency. A regression here
 * silently buries pinned chats or scrambles a hand-arranged section.
 */
class ChatListSortTest {

    private fun item(
        id: String,
        pinned: Boolean = false,
        pinOrder: Int = 0,
        lastMessageAt: Long? = null,
        kind: ChatListItemKind = ChatListItemKind.CONTACT,
        blocked: Boolean = false,
    ) = ChatListItem(
        contactId = id,
        nickname = id,
        avatarPath = null,
        pinned = pinned,
        pinOrder = pinOrder,
        lastMessagePreview = null,
        lastMessageAt = lastMessageAt,
        kind = kind,
        isBlocked = blocked,
    )

    @Test
    fun `pinned rows come first in pinOrder regardless of recency`() {
        val sorted = sortChatListItems(
            listOf(
                item("recent-unpinned", lastMessageAt = 300L),
                item("pin-second", pinned = true, pinOrder = 2, lastMessageAt = 100L),
                item("pin-first", pinned = true, pinOrder = 0, lastMessageAt = 50L),
                item("old-unpinned", lastMessageAt = 10L),
            ),
        ).map { it.contactId }
        assertEquals(listOf("pin-first", "pin-second", "recent-unpinned", "old-unpinned"), sorted)
    }

    @Test
    fun `unpinned rows sort by recency with idle threads last`() {
        val sorted = sortChatListItems(
            listOf(
                item("never", lastMessageAt = null),
                item("old", lastMessageAt = 5L),
                item("new", lastMessageAt = 99L),
            ),
        ).map { it.contactId }
        assertEquals(listOf("new", "old", "never"), sorted)
    }

    @Test
    fun `equal pinOrder falls back to recency`() {
        val sorted = sortChatListItems(
            listOf(
                item("pin-old", pinned = true, pinOrder = 0, lastMessageAt = 10L),
                item("pin-new", pinned = true, pinOrder = 0, lastMessageAt = 90L),
            ),
        ).map { it.contactId }
        assertEquals(listOf("pin-new", "pin-old"), sorted)
    }

    @Test
    fun `stale pinOrder never overrides unpinned recency`() {
        val sorted = sortChatListItems(
            listOf(
                item("old", pinOrder = 0, lastMessageAt = 5L),
                item("new", pinOrder = 9, lastMessageAt = 99L),
                item("middle", pinOrder = 1, lastMessageAt = 50L),
            ),
        ).map { it.contactId }
        assertEquals(listOf("new", "middle", "old"), sorted)
    }

    @Test
    fun `equal order Gerin move produces unique consecutive orders`() {
        val items = listOf(
            item("first", pinned = true, pinOrder = 0),
            item("second", pinned = true, pinOrder = 0),
            item(GERIN_CONTACT_ID, pinned = true, pinOrder = 0, kind = ChatListItemKind.GERIN),
        )

        val reordered = reorderPinnedItems(
            items,
            target = items.last(),
            up = true,
        ).orEmpty()

        assertEquals(listOf("first", GERIN_CONTACT_ID, "second"), reordered.map { it.contactId })
        val normalized = reordered.mapIndexed { order, item -> item.copy(pinOrder = order) }
        assertEquals(listOf(0, 1, 2), normalized.map { it.pinOrder })
        assertEquals(3, normalized.map { it.pinOrder }.distinct().size)
    }

    @Test
    fun `blocked rows stay visible at the bottom regardless of pins and recency`() {
        val sorted = sortChatListItems(
            listOf(
                item("blocked-new", blocked = true, pinned = true, pinOrder = 0, lastMessageAt = 999L),
                item("active-old", lastMessageAt = 1L),
                item("active-pin", pinned = true, pinOrder = 0, lastMessageAt = 2L),
                item("blocked-old", blocked = true, lastMessageAt = 3L),
            ),
        ).map { it.contactId }

        assertEquals(listOf("active-pin", "active-old", "blocked-new", "blocked-old"), sorted)
    }
}
