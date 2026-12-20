package cz.kuclab.hertzchat.crypto

enum class IdentityStatus { MISSING, READY, UNREADABLE }

class IdentityMissingException(message: String = "Identity is not provisioned") : IllegalStateException(message)
class IdentityUnreadableException(message: String = "Stored identity is unreadable or inconsistent") : IllegalStateException(message)

/** Fail closed: only a completely absent, database-free state may be provisioned as fresh. */
internal fun classifyIdentityState(
    keyPresent: Boolean,
    keyValid: Boolean,
    registrationId: Int,
    nickname: String?,
    hasAuxiliaryData: Boolean,
    databaseExists: Boolean,
): IdentityStatus {
    val anyIdentityData = keyPresent || registrationId > 0 || !nickname.isNullOrBlank() || hasAuxiliaryData
    if (!anyIdentityData) return if (databaseExists) IdentityStatus.UNREADABLE else IdentityStatus.MISSING
    if (!keyPresent || !keyValid || registrationId <= 0 || nickname.isNullOrBlank()) {
        return IdentityStatus.UNREADABLE
    }
    return IdentityStatus.READY
}
