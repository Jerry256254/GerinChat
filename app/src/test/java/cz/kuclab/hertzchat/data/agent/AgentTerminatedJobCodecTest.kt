package cz.kuclab.hertzchat.data.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test


class AgentTerminatedJobCodecTest {
    @Test
    fun `round trip is deterministic and link scoped by the store key`() {
        val encoded = AgentTerminatedJobCodec.encode(linkedSetOf("job-2", "job-1"))
        assertEquals("""["job-1","job-2"]""", encoded)
        assertEquals(setOf("job-1", "job-2"), AgentTerminatedJobCodec.decode(encoded))
        assertTrue(AgentTerminatedJobCodec.decode("[]").isEmpty())
    }

    @Test
    fun `damaged or unsafe metadata fails closed`() {
        listOf(
            "not-json",
            "{}",
            "[null]",
            "[1]",
            "[\"../escape\"]",
            "[\"\"]",
        ).forEach { value ->
            try {
                AgentTerminatedJobCodec.decode(value)
                throw AssertionError("accepted damaged metadata: $value")
            } catch (expected: IllegalStateException) {
                // expected
            }
        }
        try {
            AgentTerminatedJobCodec.encode(setOf("../escape"))
            throw AssertionError("accepted unsafe job id")
        } catch (expected: IllegalArgumentException) {
            // expected
        }
    }
}
