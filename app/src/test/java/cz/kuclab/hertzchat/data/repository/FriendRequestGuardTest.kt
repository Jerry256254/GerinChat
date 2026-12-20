package cz.kuclab.hertzchat.data.repository

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FriendRequestGuardTest {
    @Test
    fun existingContactSelfGroupAndPendingRequestAreNotSent() {
        assertEquals(
            FriendRequestSendStatus.ALREADY_TRUSTED,
            friendRequestGuardStatus("friend", "me", contactExists = true, groupExists = false, requestPending = false),
        )
        assertEquals(
            FriendRequestSendStatus.SELF,
            friendRequestGuardStatus("me", "me", contactExists = true, groupExists = false, requestPending = false),
        )
        assertEquals(
            FriendRequestSendStatus.GROUP,
            friendRequestGuardStatus("group", "me", contactExists = false, groupExists = true, requestPending = false),
        )
        assertEquals(
            FriendRequestSendStatus.ALREADY_PENDING,
            friendRequestGuardStatus("friend", "me", contactExists = false, groupExists = false, requestPending = true),
        )
    }

    @Test
    fun strangerWithoutPendingRequestMayBeSent() {
        assertNull(friendRequestGuardStatus("new", "me", contactExists = false, groupExists = false, requestPending = false))
    }
}
