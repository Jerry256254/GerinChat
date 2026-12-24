package cz.kuclab.hertzchat.data.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentPushEventCodecTest {
    @Test
    fun `dedupe is idempotent and bounded to the newest events`() {
        var events = emptyList<String>()
        repeat(AgentPushEventCodec.MAX_EVENTS + 20) { index ->
            events = AgentPushEventCodec.append(events, "evt_${index + 1}")
        }
        assertEquals(AgentPushEventCodec.MAX_EVENTS, events.size)
        assertEquals("evt_276", events.last())
        assertEquals(events, AgentPushEventCodec.decode(AgentPushEventCodec.encode(events)))
        val once = AgentPushEventCodec.append(events, "evt_276")
        assertEquals(events.size, once.size)
        assertEquals("evt_276", once.last())
    }

    @Test
    fun `event ids are strict and malformed storage fails closed`() {
        assertTrue(isValidAgentPushEventId("evt_163"))
        assertFalse(isValidAgentPushEventId("evt_0"))
        assertFalse(isValidAgentPushEventId("evt_01"))
        assertFalse(isValidAgentPushEventId("163"))
        try {
            AgentPushEventCodec.decode("""["not-an-event"]""")
            throw AssertionError("accepted malformed dedupe metadata")
        } catch (expected: IllegalStateException) {
            // expected
        }
    }
}
