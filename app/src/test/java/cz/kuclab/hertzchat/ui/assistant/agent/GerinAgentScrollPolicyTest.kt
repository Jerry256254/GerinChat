package cz.kuclab.hertzchat.ui.assistant.agent

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GerinAgentScrollPolicyTest {
    @Test
    fun `new output follows only at the reverse layout bottom`() {
        assertTrue(agentShouldFollowLatest(0))
        assertTrue(agentShouldFollowLatest(1))
        assertFalse(agentShouldFollowLatest(2))
        assertFalse(agentShouldFollowLatest(20))
    }

    @Test
    fun `scroll down uses the same threshold as existing chat screens`() {
        assertFalse(agentScrollDownVisible(0))
        assertFalse(agentScrollDownVisible(1))
        assertFalse(agentScrollDownVisible(2))
        assertTrue(agentScrollDownVisible(3))
        assertTrue(agentScrollDownVisible(20))
    }
}
