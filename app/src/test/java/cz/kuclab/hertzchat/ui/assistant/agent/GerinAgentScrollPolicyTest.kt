package cz.kuclab.hertzchat.ui.assistant.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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
    fun `typing keeps one session identity until it is actually hidden`() {
        val started = stableAgentTypingSessionKey(visible = true, jobId = "job-1", retainedKey = null)
        assertEquals("job-1", started)
        assertEquals(
            started,
            stableAgentTypingSessionKey(visible = true, jobId = "job-1", retainedKey = started),
        )
        assertEquals(
            started,
            stableAgentTypingSessionKey(visible = true, jobId = null, retainedKey = started),
        )
        assertNull(stableAgentTypingSessionKey(visible = false, jobId = null, retainedKey = started))
    }

    @Test
    fun `live answer keeps one list key from draft through the final bubble`() {
        val live = gerinLiveAnswerKey("job-9")
        assertEquals("agent-live-job-9", live)
        assertEquals(live, gerinBoundMessageKey("final-1", mapOf("final-1" to live)))
        assertEquals("final-2", gerinBoundMessageKey("final-2", mapOf("final-1" to live)))
        assertEquals(
            "channel",
            stableAgentTypingSessionKey(visible = true, jobId = null, retainedKey = null),
        )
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
