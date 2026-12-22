package cz.kuclab.hertzchat.network.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentOriginPolicyTest {
    private fun event(
        origin: String,
        fromMe: Boolean = true,
        clientMessageId: String? = "client-1",
        sourceLinkId: String? = "link",
    ) = AgentMessageEvent(
        seq = 42L,
        origin = origin,
        final = true,
        sourceLinkId = sourceLinkId,
        message = AgentMessage(
            linkId = "link",
            messageId = "message-1",
            clientMessageId = clientMessageId,
            seq = 42L,
            fromMe = fromMe,
            createdAtEpochMs = 1L,
        ),
    )

    @Test
    fun `agent replies stay visible for every known trigger origin`() {
        assertTrue(agentMessageOriginAllowed(event(origin = "app")))
        assertTrue(agentMessageOriginAllowed(event(origin = "agent", fromMe = false)))
        assertTrue(agentMessageOriginAllowed(event(origin = "web", fromMe = false)))
        assertTrue(agentMessageOriginAllowed(event(origin = "app", fromMe = false)))
        assertFalse(agentMessageOriginAllowed(event(origin = "unknown", fromMe = false)))
    }

    @Test
    fun `web origin alone never admits a user message`() {
        assertFalse(agentMessageOriginAllowed(event(origin = "web")))
        assertFalse(agentMessageOriginAllowed(event(origin = "web"), matchingLocalClientMessage = false))
    }

    @Test
    fun `mislabeled own echo needs both local id and matching link`() {
        assertTrue(
            agentMessageOriginAllowed(event(origin = "web"), matchingLocalClientMessage = true),
        )
        assertFalse(
            agentMessageOriginAllowed(
                event(origin = "web", sourceLinkId = "another-link"),
                matchingLocalClientMessage = true,
            ),
        )
        assertFalse(
            agentMessageOriginAllowed(
                event(origin = "web", clientMessageId = null),
                matchingLocalClientMessage = true,
            ),
        )
    }

    @Test
    fun `mislabeled echo does not hide the following agent reply in the same page`() {
        val page = GerinAgentJson.parseEventPage(
            """{"events":[{"seq":42,"type":"user.message","origin":"web","appLinkId":"link","messageId":"message-1","clientMessageId":"client-1","text":"own"},{"seq":43,"type":"agent.message","origin":"agent","messageId":"reply-1","text":"answer","final":true}],"nextSeq":43,"hasMore":false,"oldestSeq":1,"latestSeq":43,"baselineSeq":1}""",
            "link",
        )
        val echo = page.events[0] as AgentMessageEvent
        val reply = page.events[1] as AgentMessageEvent
        assertTrue(agentMessageOriginAllowed(echo, matchingLocalClientMessage = true))
        assertTrue(agentMessageOriginAllowed(reply))
        assertEquals(43L, reply.seq)
        assertEquals("answer", reply.message.text)
    }
}
