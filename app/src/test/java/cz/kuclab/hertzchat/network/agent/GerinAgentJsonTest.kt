package cz.kuclab.hertzchat.network.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GerinAgentJsonTest {
    @Test
    fun `token accepts server snake case and bootstrap accepts camel case`() {
        val token = GerinAgentJson.parseToken(
            """{"access_token":"access","refresh_token":"refresh","expires_in":900,"scope":"gerin.agent.read gerin.agent.write","link_id":"link","baseline_seq":41,"conversation_id":"conversation"}""",
        )
        assertEquals("access", token.accessToken)
        assertEquals("link", token.linkId)
        assertEquals(41L, token.baselineSeq)
        val bootstrap = GerinAgentJson.parseBootstrap(
            """{"linkId":"link","conversationId":"conversation","baselineSeq":41,"accountLabel":"ja***@kuclab.org","scopes":["gerin.agent.read","gerin.agent.write"],"limits":{"maxFileBytes":1024,"maxAttachments":2,"maxTotalBytes":2048,"allowedMimeTypes":["text/plain"]},"notify":{"enabled":true},"serverTime":"2026-12-22T18:00:00Z"}""",
        )
        assertEquals("link", bootstrap.linkId)
        assertEquals(1024L, bootstrap.limits.maxFileBytes)
        assertEquals(setOf("text/plain"), bootstrap.limits.allowedMimeTypes)
        assertTrue(bootstrap.notifyEnabled)
        assertEquals(1797962400000L, bootstrap.serverTimeEpochMs)
    }

    @Test
    fun `bootstrap reads Durry notify transports and configurable ntfy server`() {
        val bootstrap = GerinAgentJson.parseBootstrap(
            """{"linkId":"link","conversationId":"conversation","baselineSeq":41,"scopes":["gerin.agent.read"],"notify":{"wakePing":true,"contentInPing":false,"transports":["unifiedpush","ntfy"],"preferredTransport":"unifiedpush","ntfyServer":"https://ntfy.example/base/","payloadEvents":["agent.message","message.deleted"],"payloadFields":["eventId","seq","type","messageId","commitAtEpochMs"]}}""",
        )
        assertTrue(bootstrap.notifyEnabled)
        assertTrue(bootstrap.notify.wakePing)
        assertFalse(bootstrap.notify.contentInPing)
        assertEquals(setOf("unifiedpush", "ntfy"), bootstrap.notify.transports)
        assertEquals("unifiedpush", bootstrap.notify.preferredTransport)
        assertEquals("https://ntfy.example/base", bootstrap.notify.ntfyServer)
        assertEquals(setOf("agent.message", "message.deleted"), bootstrap.notify.payloadEvents)
    }

    @Test
    fun `message events preserve origin finality and reply metadata`() {
        val agent = GerinAgentJson.parseEventJson(
            """{"seq":8,"type":"agent.message","origin":"agent","messageId":"m1","text":"answer","final":true,"replyToOrigin":"web","createdAt":"2026-12-22T18:00:00Z","attachments":[]}""",
            "link",
        ) as AgentMessageEvent
        assertTrue(agent.final)
        assertTrue(agentMessageOriginAllowed(agent))
        assertEquals("web", agent.message.replyToOrigin)
        val webUser = GerinAgentJson.parseEventJson(
            """{"seq":9,"type":"user.message","origin":"web","messageId":"m2","text":"secret","final":true}""",
            "link",
        ) as AgentMessageEvent
        assertFalse(agentMessageOriginAllowed(webUser))
        val appUser = webUser.copy(origin = "app", message = webUser.message.copy(fromMe = true))
        assertTrue(agentMessageOriginAllowed(appUser))
        val nonFinal = agent.copy(final = false)
        assertFalse(nonFinal.final)
    }

    @Test
    fun `JSON null never becomes a literal null identifier or origin`() {
        val event = GerinAgentJson.parseEventJson(
            """{"seq":11,"type":"agent.message","origin":"agent","messageId":"m-null","text":"answer","final":true,"replyToOrigin":null,"appLinkId":null,"clientMessageId":null}""",
            "link",
        ) as AgentMessageEvent
        assertNull(event.sourceLinkId)
        assertNull(event.message.sourceLinkId)
        assertNull(event.message.clientMessageId)
        assertNull(event.message.replyToOrigin)
    }

    @Test
    fun `progress is allowlisted and never carries freeform step text`() {
        val event = GerinAgentJson.parseEventJson(
            """{"seq":3,"type":"agent.progress","phase":"thinking","tool":"browser","step":"private model text"}""",
            "link",
        ) as AgentProgressEvent
        assertEquals(AgentProgress("thinking", "browser"), event.progress)
        val unknownTool = GerinAgentJson.parseEventJson(
            """{"seq":4,"type":"agent.progress","phase":"using_tools","tool":"arbitrary free text"}""",
            "link",
        ) as AgentProgressEvent
        assertNull(unknownTool.progress.tool)
        val unexpected = GerinAgentJson.parseEventJson(
            """{"seq":5,"type":"agent.progress","phase":"not-allowed"}""",
            "link",
        ) as AgentProgressEvent
        assertEquals("thinking", unexpected.progress.phase)
    }

    @Test
    fun `SSE handles heartbeats multiline data and rejects cursor mismatches`() {
        val parser = AgentSseParser("link")
        assertNull(parser.feed(": heartbeat"))
        assertNull(parser.feed("event: agent.progress"))
        assertNull(parser.feed("id: 7"))
        assertNull(parser.feed("data: {\"seq\":7,"))
        assertNull(parser.feed("data: \"type\":\"agent.progress\",\"phase\":\"thinking\"}"))
        val event = parser.feed("")
        assertEquals(7L, event?.seq)
        assertTrue(event is AgentProgressEvent)

        val badId = AgentSseParser("link")
        badId.feed("id: 8")
        badId.feed("data: {\"seq\":7,\"type\":\"agent.progress\",\"phase\":\"thinking\"}")
        try {
            badId.feed("")
            throw AssertionError("accepted id/seq mismatch")
        } catch (expected: AgentContractException) {
            // expected
        }
    }

    @Test
    fun `cursor error retains oldest and latest sequence`() {
        val error = GerinAgentJson.errorDetails(
            """{"error":{"code":"CURSOR_EXPIRED","retryable":false,"requestId":"req"},"oldestSeq":100,"latestSeq":200}""",
        )!!
        assertEquals("CURSOR_EXPIRED", error.code)
        assertEquals(100L, error.oldestSeq)
        assertEquals(200L, error.latestSeq)
    }

    @Test
    fun `agent message without an explicit final flag is rejected`() {
        try {
            GerinAgentJson.parseEventJson(
                """{"seq":10,"type":"agent.message","origin":"agent","messageId":"m3","text":"partial"}""",
                "link",
            )
            throw AssertionError("accepted missing final flag")
        } catch (expected: AgentContractException) {
            // expected
        }
    }

    @Test
    fun `event pages require cursors and reject out of order events`() {
        val valid = GerinAgentJson.parseEventPage(
            """{"events":[{"seq":7,"type":"agent.progress","phase":"thinking"}],"nextSeq":7,"hasMore":false,"oldestSeq":1,"latestSeq":7,"baselineSeq":1}""",
            "link",
        )
        assertEquals(7L, valid.nextSeq)
        assertFalse(valid.hasMore)
        val malformed = listOf(
            """{"events":[],"nextSeq":1,"hasMore":false,"oldestSeq":1,"latestSeq":1}""",
            """{"events":[{"seq":8,"type":"agent.progress","phase":"thinking"},{"seq":7,"type":"agent.progress","phase":"done"}],"nextSeq":8,"hasMore":false,"oldestSeq":1,"latestSeq":8,"baselineSeq":1}""",
            """{"events":[{"seq":8,"type":"agent.progress","phase":"thinking"}],"nextSeq":7,"hasMore":false,"oldestSeq":1,"latestSeq":8,"baselineSeq":1}""",
        )
        malformed.forEach { body ->
            try {
                GerinAgentJson.parseEventPage(body, "link")
                throw AssertionError("accepted malformed event page")
            } catch (expected: AgentContractException) {
                // expected
            }
        }
    }

    @Test
    fun `event page accepts explicit null oldest seq but not an omitted one`() {
        val page = GerinAgentJson.parseEventPage(
            """{"events":[],"nextSeq":41,"hasMore":false,"oldestSeq":null,"latestSeq":41,"baselineSeq":41}""",
            "link",
        )
        assertNull(page.oldestSeq)
        try {
            GerinAgentJson.parseEventPage(
                """{"events":[],"nextSeq":41,"hasMore":false,"latestSeq":41,"baselineSeq":41}""",
                "link",
            )
            throw AssertionError("accepted omitted oldestSeq")
        } catch (expected: AgentContractException) {
            // expected
        }
    }

    @Test
    fun `deletion requires origin and preserves its link identity`() {
        try {
            GerinAgentJson.parseEventJson("""{"seq":4,"type":"message.deleted","messageId":"m1"}""", "link")
            throw AssertionError("accepted deletion without origin")
        } catch (expected: AgentContractException) {
            // expected
        }
        val event = GerinAgentJson.parseEventJson(
            """{"seq":4,"type":"message.deleted","messageId":"m1","origin":"app","appLinkId":"link"}""",
            "link",
        ) as AgentDeletedEvent
        assertEquals("link", event.sourceLinkId)
    }

    @Test
    fun `same seq is limited to revisions of one message identity`() {
        val revisionPage = """{"events":[{"seq":7,"type":"agent.message","origin":"agent","messageId":"m1","text":"partial","final":false},{"seq":7,"type":"agent.message","origin":"agent","messageId":"m1","text":"final","final":true}],"nextSeq":7,"hasMore":false,"oldestSeq":1,"latestSeq":7,"baselineSeq":1}"""
        assertEquals(2, GerinAgentJson.parseEventPage(revisionPage, "link").events.size)
        val distinctPage = revisionPage.replace("\"messageId\":\"m1\",\"text\":\"final\"", "\"messageId\":\"m2\",\"text\":\"final\"")
        try {
            GerinAgentJson.parseEventPage(distinctPage, "link")
            throw AssertionError("accepted distinct messages at one seq")
        } catch (expected: AgentContractException) {
            // expected
        }
    }

    @Test
    fun `unknown event is explicit and only ephemeral descriptors are safe to ignore`() {
        val event = GerinAgentJson.parseEventJson("""{"seq":1,"type":"future.unknown"}""", "link") as AgentUnknownEvent
        assertTrue(event.safeToIgnore)
        val possibleMessage = GerinAgentJson.parseEventJson(
            """{"seq":2,"type":"future.unknown","messageId":"m1","text":"hello"}""",
            "link",
        ) as AgentUnknownEvent
        assertFalse(possibleMessage.safeToIgnore)
    }
}
