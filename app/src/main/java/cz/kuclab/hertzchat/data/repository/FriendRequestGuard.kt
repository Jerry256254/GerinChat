package cz.kuclab.hertzchat.data.repository

enum class FriendRequestSendStatus { SENT, ALREADY_TRUSTED, SELF, GROUP, ALREADY_PENDING }

/** Returns a no-send status, or null when a new request may be sent. */
internal fun friendRequestGuardStatus(
    targetContactId: String,
    selfContactId: String,
    contactExists: Boolean,
    groupExists: Boolean,
    requestPending: Boolean,
): FriendRequestSendStatus? = when {
    targetContactId == selfContactId -> FriendRequestSendStatus.SELF
    contactExists -> FriendRequestSendStatus.ALREADY_TRUSTED
    groupExists -> FriendRequestSendStatus.GROUP
    requestPending -> FriendRequestSendStatus.ALREADY_PENDING
    else -> null
}
