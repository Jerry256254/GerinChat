package cz.kuclab.hertzchat.data.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GerinAgentNotifierTest {
    @Test
    fun `message tag is stable across revisions and isolated by link and message`() {
        val tag = agentMessageNotificationTag("link-1", "message-1")
        assertEquals(tag, agentMessageNotificationTag("link-1", "message-1"))
        assertNotEquals(tag, agentMessageNotificationTag("link-1", "message-2"))
        assertNotEquals(tag, agentMessageNotificationTag("link-2", "message-1"))
    }

    @Test
    fun `opt out cancel matches only the exact link tags`() {
        assertTrue(isAgentNotificationTagForLink("gerin_agent:link-1:message-1", "link-1"))
        assertTrue(isAgentNotificationTagForLink("gerin_agent:link-1:7:message-1", "link-1"))
        assertTrue(isAgentNotificationTagForLink("gerin_agent_error:link-1:evt_2", "link-1"))
        assertFalse(isAgentNotificationTagForLink("gerin_agent:link-10:message-1", "link-1"))
        assertFalse(isAgentNotificationTagForLink(null, "link-1"))
    }

    @Test
    fun `delete can address both stable and legacy tags without seq collisions`() {
        val stable = agentMessageNotificationTag("link-1", "message-1")
        val legacy = legacyAgentMessageNotificationTag("link-1", 7L, "message-1")
        assertEquals("gerin_agent:link-1:message-1", stable)
        assertEquals("gerin_agent:link-1:7:message-1", legacy)
        assertNotEquals(stable, legacy)
    }
}
