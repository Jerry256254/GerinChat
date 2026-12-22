package cz.kuclab.hertzchat.data.repository

enum class FriendRequestSendStatus { SENT, ALREADY_TRUSTED, SELF, GROUP, ALREADY_PENDING }
enum class IncomingFriendRequestDecision { IGNORE, ACCEPT, REVIEW }

/**
 * One policy point for incoming requests. Existing trusted contacts keep working
 * when new requests are disabled; strangers (including group introductions) are
 * ignored until the user explicitly allows requests again.
 */
internal fun incomingFriendRequestDecision(
    isSelf: Boolean,
    alreadyTrusted: Boolean,
    viaKnownGroup: Boolean,
    requestsEnabled: Boolean,
    autoAccept: Boolean,
): IncomingFriendRequestDecision = when {
    isSelf -> IncomingFriendRequestDecision.IGNORE
    alreadyTrusted -> IncomingFriendRequestDecision.ACCEPT
    !requestsEnabled -> IncomingFriendRequestDecision.IGNORE
    autoAccept || viaKnownGroup -> IncomingFriendRequestDecision.ACCEPT
    else -> IncomingFriendRequestDecision.REVIEW
}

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
