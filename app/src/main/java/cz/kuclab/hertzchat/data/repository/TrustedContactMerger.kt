package cz.kuclab.hertzchat.data.repository

import cz.kuclab.hertzchat.data.db.ContactEntity

/** Refreshes profile fields without resetting local-only contact state on a repeated handshake. */
internal fun mergeTrustedContact(
    previous: ContactEntity?,
    contactId: String,
    nickname: String,
    identityKeyBytes: ByteArray,
    i2pDestination: String,
    pushTopic: String?,
    addedAtMs: Long,
): ContactEntity = previous?.copy(
    nickname = nickname,
    identityKeyBytes = identityKeyBytes,
    i2pDestination = i2pDestination,
    pushTopic = pushTopic ?: previous.pushTopic,
) ?: ContactEntity(
    contactId = contactId,
    nickname = nickname,
    identityKeyBytes = identityKeyBytes,
    i2pDestination = i2pDestination,
    addedAt = addedAtMs,
    pushTopic = pushTopic,
)
