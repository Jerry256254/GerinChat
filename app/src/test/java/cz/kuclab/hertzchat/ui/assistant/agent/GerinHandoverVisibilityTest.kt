package cz.kuclab.hertzchat.ui.assistant.agent

import cz.kuclab.hertzchat.network.agent.AgentHandover
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GerinHandoverVisibilityTest {
    private val live = AgentHandover(id = "req-2", session = "main")
    private val ended = AgentHandover(id = "req-1", session = "main")

    @Test
    fun `ended takeover cards stay hidden once the live handover is known`() {
        assertFalse(
            handoverCardVisible(
                messageHandover = ended,
                messageId = "m1",
                latestHandoverMessageId = "m1",
                liveKnown = true,
                liveHandover = null,
                finishedIds = emptySet(),
            ),
        )
        assertFalse(
            handoverCardVisible(
                messageHandover = ended,
                messageId = "m1",
                latestHandoverMessageId = "m2",
                liveKnown = true,
                liveHandover = live,
                finishedIds = emptySet(),
            ),
        )
        assertTrue(
            handoverCardVisible(
                messageHandover = live,
                messageId = "m2",
                latestHandoverMessageId = "m2",
                liveKnown = true,
                liveHandover = live,
                finishedIds = emptySet(),
            ),
        )
    }

    @Test
    fun `a locally finished request stays hidden even if history still carries it`() {
        assertFalse(
            handoverCardVisible(
                messageHandover = live,
                messageId = "m2",
                latestHandoverMessageId = "m2",
                liveKnown = true,
                liveHandover = live,
                finishedIds = setOf("req-2"),
            ),
        )
    }
}
