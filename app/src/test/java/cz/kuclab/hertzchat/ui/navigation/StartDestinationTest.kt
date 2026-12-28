package cz.kuclab.hertzchat.ui.navigation

import org.junit.Assert.assertEquals
import org.junit.Test

class StartDestinationTest {
    @Test
    fun `cold start with an identity opens Gerin chat`() {
        assertEquals(Routes.GERIN_AGENT, signedInStartDestination(hasIdentity = true))
    }

    @Test
    fun `cold start without an identity stays on onboarding`() {
        assertEquals(Routes.ONBOARDING, signedInStartDestination(hasIdentity = false))
    }
}
