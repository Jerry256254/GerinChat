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

    @Test
    fun disabledRequestsIgnoreStrangersButPreserveTrustedContacts() {
        assertEquals(
            IncomingFriendRequestDecision.IGNORE,
            incomingFriendRequestDecision(
                isSelf = false,
                alreadyTrusted = false,
                viaKnownGroup = false,
                requestsEnabled = false,
                autoAccept = true,
            ),
        )
        assertEquals(
            IncomingFriendRequestDecision.IGNORE,
            incomingFriendRequestDecision(
                isSelf = false,
                alreadyTrusted = false,
                viaKnownGroup = true,
                requestsEnabled = false,
                autoAccept = false,
            ),
        )
        assertEquals(
            IncomingFriendRequestDecision.ACCEPT,
            incomingFriendRequestDecision(
                isSelf = false,
                alreadyTrusted = true,
                viaKnownGroup = false,
                requestsEnabled = false,
                autoAccept = false,
            ),
        )
    }

    @Test
    fun enabledRequestsUseAutoAcceptGroupAndManualReviewPolicy() {
        assertEquals(
            IncomingFriendRequestDecision.ACCEPT,
            incomingFriendRequestDecision(
                isSelf = false,
                alreadyTrusted = false,
                viaKnownGroup = false,
                requestsEnabled = true,
                autoAccept = true,
            ),
        )
        assertEquals(
            IncomingFriendRequestDecision.ACCEPT,
            incomingFriendRequestDecision(
                isSelf = false,
                alreadyTrusted = false,
                viaKnownGroup = true,
                requestsEnabled = true,
                autoAccept = false,
            ),
        )
        assertEquals(
            IncomingFriendRequestDecision.REVIEW,
            incomingFriendRequestDecision(
                isSelf = false,
                alreadyTrusted = false,
                viaKnownGroup = false,
                requestsEnabled = true,
                autoAccept = false,
            ),
        )
        assertEquals(
            IncomingFriendRequestDecision.IGNORE,
            incomingFriendRequestDecision(
                isSelf = true,
                alreadyTrusted = true,
                viaKnownGroup = false,
                requestsEnabled = true,
                autoAccept = true,
            ),
        )
    }
}
