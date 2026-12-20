package cz.kuclab.hertzchat.ui.chatlist

import org.junit.Assert.assertEquals
import org.junit.Test

class ChatListKeySpaceTest {
    private fun item(id: String, kind: ChatListItemKind = ChatListItemKind.CONTACT) = ChatListItem(
        contactId = id,
        nickname = id,
        avatarPath = null,
        pinned = false,
        lastMessagePreview = null,
        lastMessageAt = null,
        kind = kind,
    )

    @Test
    fun crossedScanRequestAndContactNeverShareALazyKey() {
        val keys = listOf(
            incomingRequestRowKey("same-id"),
            chatListRowKey(item("same-id")),
        )
        assertEquals(keys.size, keys.distinct().size)
    }

    @Test
    fun contactAndGroupWithSameIdAlsoHaveDisjointKeys() {
        val keys = listOf(
            chatListRowKey(item("same-id", ChatListItemKind.CONTACT)),
            chatListRowKey(item("same-id", ChatListItemKind.GROUP)),
        )
        assertEquals(keys.size, keys.distinct().size)
    }
}
