package cz.kuclab.hertzchat.network.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentPushContractTest {
    @Test
    fun `opaque agent message payload matches the live contract`() {
        val payload = AgentPushContract.parsePayload(
            """{"eventId":"evt_163","seq":163,"type":"agent.message","messageId":"7bd3bcf2-0ffc-4d21-afba-3ad7a6ff5683","commitAtEpochMs":1798061473793}""".toByteArray(),
        )
        assertEquals("evt_163", payload?.eventId)
        assertEquals(163L, payload?.seq)
        assertEquals("agent.message", payload?.type)
        assertEquals("7bd3bcf2-0ffc-4d21-afba-3ad7a6ff5683", payload?.messageId)
        assertEquals(1798061473793L, payload?.commitAtEpochMs)
    }

    @Test
    fun `malformed mismatched or oversized payloads are ignored`() {
        assertNull(AgentPushContract.parsePayload(ByteArray(0)))
        assertNull(AgentPushContract.parsePayload(ByteArray(4097)))
        assertNull(AgentPushContract.parsePayload("not json".toByteArray()))
        assertNull(
            AgentPushContract.parsePayload(
                """{"eventId":"evt_999","seq":163,"type":"agent.message","messageId":"m1","commitAtEpochMs":1}""".toByteArray(),
            ),
        )
        assertNull(
            AgentPushContract.parsePayload(
                """{"eventId":"evt_163","seq":163,"type":"agent.message","messageId":null,"commitAtEpochMs":1}""".toByteArray(),
            ),
        )
        assertNull(
            AgentPushContract.parsePayload(
                """{"eventId":"evt_163","seq":163,"type":"agent.message","messageId":123,"commitAtEpochMs":1}""".toByteArray(),
            ),
        )
    }

    @Test
    fun `stop and error events may omit a message id`() {
        val stopped = AgentPushContract.parsePayload(
            """{"eventId":"evt_164","seq":164,"type":"agent.stopped","messageId":null,"commitAtEpochMs":1798061473794}""".toByteArray(),
        )
        assertEquals("agent.stopped", stopped?.type)
        assertNull(stopped?.messageId)
    }

    @Test
    fun `endpoints require public-style HTTPS URLs without credentials`() {
        assertEquals(
            "https://distributor.example/endpoint-id",
            AgentPushContract.validatedEndpoint("https://distributor.example/endpoint-id"),
        )
        assertNull(AgentPushContract.validatedEndpoint("http://distributor.example/endpoint"))
        assertNull(AgentPushContract.validatedEndpoint("https://user:secret@distributor.example/endpoint"))
        assertNull(AgentPushContract.validatedEndpoint("https://distributor.example/endpoint#fragment"))
    }

    @Test
    fun `registration attempts expire instead of stranding push`() {
        val now = 1_000_000L
        assertFalse(AgentPushContract.isUnifiedPushAttemptCurrent(0L, now))
        assertTrue(AgentPushContract.isUnifiedPushAttemptCurrent(now - 1_000L, now))
        assertTrue(
            AgentPushContract.isUnifiedPushAttemptCurrent(
                now - AgentPushContract.UNIFIED_PUSH_ATTEMPT_TIMEOUT_MS,
                now,
            ),
        )
        assertFalse(
            AgentPushContract.isUnifiedPushAttemptCurrent(
                now - AgentPushContract.UNIFIED_PUSH_ATTEMPT_TIMEOUT_MS - 1L,
                now,
            ),
        )
        assertFalse(AgentPushContract.isUnifiedPushAttemptCurrent(now + 1L, now))
    }

    @Test
    fun `instances are random per link and reject foreign routing identities`() {
        val legacy = AgentPushContract.instanceForLink("link-1")
        assertTrue(AgentPushContract.isValidInstanceForLink(legacy, "link-1"))
        val first = AgentPushContract.newInstanceForLink("link-1")
        val second = AgentPushContract.newInstanceForLink("link-1")
        assertTrue(first != second)
        assertTrue(AgentPushContract.isValidInstanceForLink(first, "link-1"))
        assertFalse(AgentPushContract.isValidInstanceForLink(first, "link-2"))
        assertFalse(AgentPushContract.isValidInstanceForLink("gerin_..", "link-1"))
        assertFalse(AgentPushContract.isValidInstanceForLink("other_link-1", "link-1"))
    }
}
