package cz.kuclab.hertzchat.network.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Regression fixtures copied from Durry's anonymized live channel-v1 captures. */
class GerinAgentDurryContractTest {
    @Test
    fun `live send receipt preserves job state and client id`() {
        val receipt = GerinAgentJson.parseSendReceipt(
            """{"messageId":"user-message-1","seq":57,"createdAt":"2026-12-22T21:57:47.988Z","attachments":[],"clientMessageId":"payload-capture-a1","jobId":"job-1","state":"ceka"}""",
        )
        assertEquals("user-message-1", receipt.messageId)
        assertEquals(57L, receipt.seq)
        assertEquals("payload-capture-a1", receipt.clientMessageId)
        assertEquals("job-1", receipt.jobId)
        assertEquals("ceka", receipt.state)
        assertTrue(receipt.createdAtEpochMs > 0L)
    }

    @Test
    fun `live REST payload keeps numeric baseline and official origins`() {
        val page = GerinAgentJson.parseEventPage(
            """{"events":[{"seq":57,"type":"user.message","conversationId":"conversation-1","createdAt":"2026-12-22T21:57:47.988Z","messageId":"user-message-1","role":"user","origin":"app","appLinkId":"link-1","clientMessageId":"payload-capture-a1","text":"PING","final":true,"attachments":[]},{"seq":58,"type":"agent.progress","conversationId":"conversation-1","createdAt":"2026-12-22T21:57:48.988Z","phase":"thinking"},{"seq":59,"type":"agent.progress","conversationId":"conversation-1","createdAt":"2026-12-22T21:57:56.507Z","phase":"done"},{"seq":60,"type":"agent.message","conversationId":"conversation-1","createdAt":"2026-12-22T21:57:56.140Z","messageId":"assistant-message-1","role":"assistant","origin":"agent","text":"PONG","final":true,"attachments":[],"replyToOrigin":"app"}],"nextSeq":60,"hasMore":false,"oldestSeq":57,"latestSeq":60,"baselineSeq":56}""",
            "link-1",
        )
        assertEquals(56L, page.baselineSeq)
        assertEquals(60L, page.nextSeq)
        val user = page.events[0] as AgentMessageEvent
        assertEquals("app", user.origin)
        assertEquals("link-1", user.sourceLinkId)
        assertEquals("link-1", user.message.sourceLinkId)
        assertEquals("conversation-1", user.conversationId)
        assertEquals("payload-capture-a1", user.message.clientMessageId)
        assertTrue(agentMessageOriginAllowed(user))
        val reply = page.events[3] as AgentMessageEvent
        assertEquals("agent", reply.origin)
        assertEquals("PONG", reply.message.text)
        assertTrue(agentMessageOriginAllowed(reply))
        assertEquals("done", (page.events[2] as AgentProgressEvent).progress.phase)
    }

    @Test
    fun `agent stopped parses from REST and SSE without an origin field`() {
        val body = """{"seq":61,"type":"agent.stopped","conversationId":"conversation-1","createdAt":"2026-12-22T21:58:00.000Z","jobId":"job-1","messageId":"user-message-1"}"""
        val rest = GerinAgentJson.parseEventJson(body, "link-1") as AgentStoppedEvent
        assertEquals("job-1", rest.jobId)
        assertEquals("conversation-1", rest.conversationId)
        assertTrue(rest.createdAtEpochMs > 0L)
        assertEquals("user-message-1", rest.messageId)

        val sse = AgentSseParser("link-1")
        assertNull(sse.feed("event: agent.stopped"))
        assertNull(sse.feed("id: 61"))
        assertNull(sse.feed("data: $body"))
        val live = sse.feed("") as AgentStoppedEvent
        assertEquals(rest, live)
    }

    @Test
    fun `job snapshots distinguish active terminal and idempotent stop`() {
        val active = GerinAgentJson.parseJobSnapshot(
            """{"jobId":"job-1","conversationId":"conversation-1","messageId":"user-message-1","state":"bezi","code":null,"resultMessageId":null,"stopped":false,"terminal":false,"createdAt":"2026-12-22T21:57:47.988Z","updatedAt":"2026-12-22T21:57:48.988Z"}""",
        )
        assertTrue(active.active)
        assertFalse(active.stopped)
        assertNull(active.code)
        assertNull(active.resultMessageId)

        val stopped = GerinAgentJson.parseJobSnapshot(
            """{"jobId":"job-1","conversationId":"conversation-1","messageId":"user-message-1","state":"chyba","code":"E_ZRUSENO","resultMessageId":null,"stopped":true,"terminal":true,"createdAt":"2026-12-22T21:57:47.988Z","updatedAt":"2026-12-22T21:58:00.000Z","alreadyTerminal":false}""",
        )
        assertFalse(stopped.active)
        assertTrue(stopped.stopped)
        assertTrue(stopped.terminal)
        assertEquals("E_ZRUSENO", stopped.code)

        val already = stopped.copy(alreadyTerminal = true)
        assertTrue(already.alreadyTerminal)
        assertTrue(already.stopped)
    }

    @Test
    fun `stop visibility follows the current job and empty composer`() {
        assertTrue(agentStopButtonVisible("job-1", "ceka", false, true))
        assertTrue(agentStopButtonVisible("job-1", "bezi", false, true))
        assertFalse(agentStopButtonVisible("job-1", "bezi", false, false))
        assertFalse(agentStopButtonVisible(null, "bezi", false, true))
        assertFalse(agentStopButtonVisible("job-1", "hotovo", false, true))
        assertFalse(agentStopButtonVisible("job-1", "chyba", false, true))
        assertTrue(agentStopButtonVisible("job-1", "chyba", true, true))
    }

    @Test
    fun `receipt attachments are required and keep canonical metadata`() {
        val receipt = GerinAgentJson.parseSendReceipt(
            """{"messageId":"user-message-1","seq":57,"createdAt":"2026-12-22T21:57:47.988Z","attachments":[{"attachmentId":"file-1","filename":"note.txt","mime":"text/plain","size":12}],"clientMessageId":"payload-capture-a1","jobId":"job-1","state":"ceka"}""",
        )
        assertEquals(1, receipt.attachments.size)
        assertEquals("file-1", receipt.attachments[0].attachmentId)
        assertEquals("note.txt", receipt.attachments[0].fileName)
        assertEquals("text/plain", receipt.attachments[0].mimeType)
        assertEquals(12L, receipt.attachments[0].sizeBytes)
    }

    @Test
    fun `stop retry policy requires retryable and offline always disables`() {
        assertEquals(
            AgentStopErrorAction.RETRY_UNCONFIRMED,
            agentStopErrorAction(AgentApiException(503, "E_AGENT_STOP_FAILED", retryable = true)),
        )
        assertEquals(
            AgentStopErrorAction.FAIL,
            agentStopErrorAction(AgentApiException(503, "E_AGENT_STOP_FAILED", retryable = false)),
        )
        assertEquals(
            AgentStopErrorAction.JOB_NOT_FOUND,
            agentStopErrorAction(AgentApiException(404, "E_JOB_NOT_FOUND")),
        )
        assertTrue(agentStopButtonEnabled(networkOnline = true, connected = true, stopInProgress = false))
        assertFalse(agentStopButtonEnabled(networkOnline = false, connected = true, stopInProgress = false))
        assertFalse(agentStopButtonEnabled(networkOnline = true, connected = true, stopInProgress = true))
        assertFalse(agentStopButtonEnabled(networkOnline = true, connected = false, stopInProgress = false))
    }

    @Test
    fun `stopped event requires conversation identity and timestamp`() {
        val valid = """{"seq":61,"type":"agent.stopped","conversationId":"conversation-1","createdAt":"2026-12-22T21:58:00.000Z","jobId":"job-1","messageId":"user-message-1"}"""
        listOf(
            valid.replace("\"conversationId\":\"conversation-1\",", ""),
            valid.replace("\"createdAt\":\"2026-12-22T21:58:00.000Z\",", ""),
        ).forEach { body ->
            try {
                GerinAgentJson.parseEventJson(body, "link-1")
                throw AssertionError("accepted incomplete stopped event")
            } catch (expected: AgentContractException) {
                // expected
            }
        }
    }

    @Test
    fun `malformed stop snapshots are rejected instead of fake success`() {
        val invalid = """{"jobId":"job-1","conversationId":"conversation-1","messageId":"user-message-1","state":"hotovo","code":null,"resultMessageId":"assistant-message-1","stopped":true,"terminal":true,"alreadyTerminal":false}"""
        try {
            GerinAgentJson.parseJobSnapshot(invalid)
            throw AssertionError("accepted a contradictory stop snapshot")
        } catch (expected: AgentContractException) {
            // expected
        }
        try {
            GerinAgentJson.parseEventJson(
                """{"seq":61,"type":"agent.stopped","jobId":"../private"}""",
                "link-1",
            )
            throw AssertionError("accepted an unsafe job id")
        } catch (expected: AgentContractException) {
            // expected
        }
    }
}
