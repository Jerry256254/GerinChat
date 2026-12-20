package cz.kuclab.hertzchat.crypto

import org.junit.Assert.assertEquals
import org.junit.Test

class IdentityStateTest {
    @Test
    fun completelyFreshInstallationIsTheOnlyMissingState() {
        assertEquals(
            IdentityStatus.MISSING,
            classifyIdentityState(false, false, 0, null, hasAuxiliaryData = false, databaseExists = false),
        )
    }

    @Test
    fun missingPreferencesWithExistingDatabaseNeverLooksFresh() {
        assertEquals(
            IdentityStatus.UNREADABLE,
            classifyIdentityState(false, false, 0, null, hasAuxiliaryData = false, databaseExists = true),
        )
    }

    @Test
    fun partialOrInvalidIdentityFailsClosed() {
        assertEquals(
            IdentityStatus.UNREADABLE,
            classifyIdentityState(true, false, 123, "Name", hasAuxiliaryData = false, databaseExists = true),
        )
        assertEquals(
            IdentityStatus.UNREADABLE,
            classifyIdentityState(true, true, 0, "Name", hasAuxiliaryData = false, databaseExists = true),
        )
        assertEquals(
            IdentityStatus.UNREADABLE,
            classifyIdentityState(false, false, 123, "Name", hasAuxiliaryData = false, databaseExists = true),
        )
        assertEquals(
            IdentityStatus.UNREADABLE,
            classifyIdentityState(false, false, 0, null, hasAuxiliaryData = true, databaseExists = false),
        )
    }

    @Test
    fun completeIdentityIsReadyEvenBeforeDatabaseProvisioning() {
        assertEquals(
            IdentityStatus.READY,
            classifyIdentityState(true, true, 123, "Name", hasAuxiliaryData = false, databaseExists = false),
        )
    }
}
