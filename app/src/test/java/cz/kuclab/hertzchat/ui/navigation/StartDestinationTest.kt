package cz.kuclab.hertzchat.ui.navigation

import org.junit.Assert.assertEquals
import org.junit.Test

class StartDestinationTest {
    @Test
    fun `cold start with an identity opens Gerin chat by default`() {
        assertEquals(Routes.GERIN_AGENT, signedInStartDestination(hasIdentity = true))
    }

    @Test
    fun `cold start uses the chosen spawn screen`() {
        assertEquals(Routes.CHAT_LIST, signedInStartDestination(hasIdentity = true, SpawnScreen.CHAT_LIST))
        assertEquals(Routes.CONTACTS, signedInStartDestination(hasIdentity = true, SpawnScreen.CONTACTS))
        assertEquals(Routes.PROFILE, signedInStartDestination(hasIdentity = true, SpawnScreen.PROFILE))
        assertEquals(Routes.GERIN_AGENT, signedInStartDestination(hasIdentity = true, "unknown"))
    }

    @Test
    fun `cold start without an identity stays on onboarding`() {
        assertEquals(Routes.ONBOARDING, signedInStartDestination(hasIdentity = false, SpawnScreen.CHAT_LIST))
    }
}
