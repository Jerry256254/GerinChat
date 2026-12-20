package cz.kuclab.hertzchat.data.repository

internal fun List<IncomingFriendRequest>.withoutIncomingContact(contactId: String): List<IncomingFriendRequest> =
    filterNot { it.contactId == contactId }

internal fun List<IncomingFriendRequest>.upsertIncomingRequest(request: IncomingFriendRequest): List<IncomingFriendRequest> =
    withoutIncomingContact(request.contactId) + request
