package cz.kuclab.hertzchat.p2p

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class P2pServiceStarterTest {
    @Test
    fun startsOnlyWithIdentityAndReachability() {
        assertTrue(shouldStartP2pService(hasIdentity = true, discoverable = true))
        assertFalse(shouldStartP2pService(hasIdentity = false, discoverable = true))
        assertFalse(shouldStartP2pService(hasIdentity = true, discoverable = false))
        assertFalse(shouldStartP2pService(hasIdentity = false, discoverable = false))
    }
}
