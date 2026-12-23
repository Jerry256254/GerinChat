package cz.kuclab.hertzchat.network.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Per-job live stream SSE framing, validation, caps and sanitizing. */
class GerinAgentJobStreamTest {

    private fun parse(vararg lines: String): AgentJobStreamEvent? {
        val parser = AgentJobStreamSseParser()
        var result: AgentJobStreamEvent? = null
        lines.forEach { line -> parser.feed(line)?.let { result = it } }
        return result
    }

    @Test
    fun `state typing step activity and drafts events parse`() {
        val state = parse("event: state", "data: {\"jobId\":\"job-1\",\"state\":\"bezi\"}", "") as AgentJobStateEvent
        assertEquals("job-1", state.jobId)
        assertEquals("bezi", state.state)
        assertFalse(state.terminal)

        val typing = parse("event: typing", "data: {\"typing\":true}", "") as AgentJobTypingEvent
        assertTrue(typing.typing)

        val step = parse("event: step", "data: {\"text\":\"Hledám v dokumentech\"}", "") as AgentJobStepEvent
        assertEquals("Hledám v dokumentech", step.text)

        val activity = parse(
            "event: activity",
            "data: {\"tools\":{\"browser\":true,\"files\":false,\"unknown_code\":true}}",
            "",
        ) as AgentJobActivityEvent
        assertEquals(GerinAgentContract.ACTIVITY_TOOL_CODES.size, activity.tools.size)
        assertEquals(true, activity.tools["browser"])
        assertEquals(false, activity.tools["files"])
        assertFalse(activity.tools.containsKey("unknown_code"))
        // All fourteen codes are present, defaulting to false.
        GerinAgentContract.ACTIVITY_TOOL_CODES.forEach { code ->
            assertTrue(activity.tools.containsKey(code))
        }

        val drafts = parse(
            "event: drafts",
            "data: {\"drafts\":[{\"id\":\"d1\",\"text\":\"Partial ans\"},{\"id\":\"d2\",\"text\":\"wer\"}]}",
            "",
        ) as AgentJobDraftsEvent
        assertEquals(listOf(AgentJobDraft("d1", "Partial ans"), AgentJobDraft("d2", "wer")), drafts.drafts)
    }

    @Test
    fun `terminal states are hotovo and chyba`() {
        listOf("hotovo", "chyba").forEach { state ->
            val event = parse("event: state", "data: {\"jobId\":\"job-1\",\"state\":\"$state\"}", "") as AgentJobStateEvent
            assertTrue(event.terminal)
        }
        listOf("ceka", "bezi").forEach { state ->
            val event = parse("event: state", "data: {\"jobId\":\"job-1\",\"state\":\"$state\"}", "") as AgentJobStateEvent
            assertFalse(event.terminal)
        }
    }

    @Test
    fun `heartbeat comments and retry hints are framing not content`() {
        val parser = AgentJobStreamSseParser()
        assertNull(parser.feed(": heartbeat"))
        assertNull(parser.feed("retry: 2000"))
        assertEquals(2000L, parser.retryMillis)
        assertNull(parser.feed("event: typing"))
        assertNull(parser.feed("data: {\"typing\":false}"))
        val event = parser.feed("") as AgentJobTypingEvent
        assertFalse(event.typing)
        assertNull(parser.feed(": heartbeat"))
    }

    @Test
    fun `multiline data frames parse`() {
        val event = parse(
            "event: step",
            "data: {\"text\":",
            "data: \"hello\"}",
            "",
        ) as AgentJobStepEvent
        // Multiline data joins with a newline; the JSON stays valid because the
        // split lands between tokens.
        assertEquals("hello", event.text)
    }

    @Test
    fun `unknown event types are ignored before their data is parsed`() {
        // Malformed JSON in a future unknown event must not throw.
        assertNull(parse("event: future_event", "data: {not json at all", ""))
        assertNull(parse("event: set_step", "data: \"\u0000\"", ""))
        // A known event with malformed JSON still fails closed.
        try {
            parse("event: typing", "data: {not json", "")
            throw AssertionError("accepted malformed known event")
        } catch (expected: AgentContractException) {
            // expected
        }
    }

    @Test
    fun `known events fail closed on missing or invalid fields`() {
        listOf(
            arrayOf("event: state", "data: {\"state\":\"bezi\"}", ""), // missing jobId
            arrayOf("event: state", "data: {\"jobId\":\"../bad\",\"state\":\"bezi\"}", ""), // unsafe jobId
            arrayOf("event: state", "data: {\"jobId\":\"job-1\",\"state\":\"bogus\"}", ""), // bad state
            arrayOf("event: typing", "data: {}", ""), // missing typing
            arrayOf("event: typing", "data: {\"typing\":\"yes\"}", ""), // non-boolean typing
            arrayOf("event: typing", "data: {\"typing\":\"true\"}", ""), // quoted booleans are not booleans
            arrayOf("event: step", "data: {}", ""), // missing text
            arrayOf("event: activity", "data: {}", ""), // missing tools
            arrayOf("event: activity", "data: {\"tools\":{\"browser\":\"yes\"}}", ""), // non-boolean flag
            arrayOf("event: activity", "data: {\"tools\":{\"browser\":\"true\"}}", ""), // quoted flag
            arrayOf("event: drafts", "data: {}", ""), // missing drafts
            arrayOf("event: drafts", "data: {\"drafts\":[{\"text\":\"x\"}]}", ""), // missing id
            arrayOf("data: {\"typing\":true}", ""), // missing event type
        ).forEach { lines ->
            try {
                parse(*lines)
                throw AssertionError("accepted invalid event: ${lines.joinToString()}")
            } catch (expected: AgentContractException) {
                // expected
            }
        }
    }

    @Test
    fun `step text follows the live 60 char truncation rule`() {
        val exact60 = "x".repeat(60)
        val step60 = parse("event: step", "data: {\"text\":\"$exact60\"}", "") as AgentJobStepEvent
        assertEquals(exact60, step60.text)

        val over61 = "x".repeat(61)
        val step61 = parse("event: step", "data: {\"text\":\"$over61\"}", "") as AgentJobStepEvent
        assertEquals(60, step61.text.length)
        assertEquals("x".repeat(60), step61.text)

        val long = "y".repeat(500)
        val stepLong = parse("event: step", "data: {\"text\":\"$long\"}", "") as AgentJobStepEvent
        assertEquals(60, stepLong.text.length)

        // Surrogate pairs are never split by the truncation.
        val emoji = "a".repeat(59) + "\uD83D\uDE00" + "tail"
        val stepEmoji = parse("event: step", "data: {\"text\":\"$emoji\"}", "") as AgentJobStepEvent
        assertEquals(59, stepEmoji.text.length)
        assertFalse(stepEmoji.text.last().isSurrogate())
    }

    @Test
    fun `drafts drop JSON-like payloads and enforce the 12000 char boundary`() {
        val atLimit = "a".repeat(MAX_JOB_DRAFT_CHARS)
        val overLimit = "a".repeat(MAX_JOB_DRAFT_CHARS + 1)
        assertEquals(12_000, MAX_JOB_DRAFT_CHARS)
        val drafts = sanitizeJobDrafts(
            listOf(
                AgentJobDraft("d1", atLimit), // exactly at the contract limit: kept
                AgentJobDraft("d2", overLimit), // one over: dropped
                AgentJobDraft("d3", "{\"tool\":\"browser\"}"), // JSON-like: dropped
                AgentJobDraft("d4", "  [1,2,3]"), // JSON-like after whitespace: dropped
                AgentJobDraft("d5", "Normal partial answer"),
                AgentJobDraft("", "blank id"), // dropped
                AgentJobDraft("d6", "   "), // blank text: dropped
            ),
        )
        assertEquals(listOf(AgentJobDraft("d1", atLimit), AgentJobDraft("d5", "Normal partial answer")), drafts)
    }

    @Test
    fun `draft count and total memory stay bounded`() {
        val many = (1..10).map { AgentJobDraft("d$it", "text$it") }
        assertEquals(MAX_JOB_DRAFTS, sanitizeJobDrafts(many).size)

        val full = "a".repeat(MAX_JOB_DRAFT_CHARS)
        val fiveFull = (1..5).map { AgentJobDraft("d$it", full) }
        assertEquals(5, sanitizeJobDrafts(fiveFull).size)
        assertEquals(MAX_JOB_DRAFT_TOTAL_CHARS, sanitizeJobDrafts(fiveFull).sumOf { it.text.length })

        // A sixth full draft exceeds both the count and the total bound.
        val sixFull = (1..6).map { AgentJobDraft("d$it", full) }
        assertEquals(5, sanitizeJobDrafts(sixFull).size)
    }

    @Test
    fun `activity sanitizing keeps only the fourteen known codes`() {
        val sanitized = sanitizeActivityTools(
            mapOf("browser" to true, "terminal" to true, "hacker_code" to true, "files" to false),
        )
        assertEquals(GerinAgentContract.ACTIVITY_TOOL_CODES.size, sanitized.size)
        assertEquals(true, sanitized["browser"])
        assertEquals(true, sanitized["terminal"])
        assertEquals(false, sanitized["files"])
        assertFalse(sanitized.containsKey("hacker_code"))
        assertEquals(emptyActivityTools(), sanitizeActivityTools(emptyMap()))
    }

    @Test
    fun `empty frames and comment-only frames emit nothing`() {
        val parser = AgentJobStreamSseParser()
        assertNull(parser.feed(""))
        assertNull(parser.feed(": heartbeat"))
        assertNull(parser.feed(""))
        assertNull(parser.feed("event: typing"))
        assertNull(parser.feed("")) // no data -> nothing emitted
    }
}
