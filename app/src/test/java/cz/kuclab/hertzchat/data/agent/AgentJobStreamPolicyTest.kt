package cz.kuclab.hertzchat.data.agent

import cz.kuclab.hertzchat.network.agent.AgentJobDraft
import cz.kuclab.hertzchat.network.agent.AgentProgress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Job-stream lifecycle policy: typing lease, stale jobs, terminal cleanup, labels. */
class AgentJobStreamPolicyTest {

    @Test
    fun `typing true carries a 25 second lease`() {
        val state = GerinAgentState().withJobTyping(true, nowEpochMs = 1_000L)
        assertTrue(state.jobTyping)
        assertEquals(1_000L + AGENT_JOB_TYPING_LEASE_MS, state.jobTypingUntilEpochMs)
        assertEquals(25_000L, AGENT_JOB_TYPING_LEASE_MS)

        assertTrue(state.enforceJobTypingLease(1_000L).jobTyping)
        assertTrue(state.enforceJobTypingLease(1_000L + AGENT_JOB_TYPING_LEASE_MS - 1L).jobTyping)
        // Expiry fails closed.
        val expired = state.enforceJobTypingLease(1_000L + AGENT_JOB_TYPING_LEASE_MS)
        assertFalse(expired.jobTyping)
        assertEquals(0L, expired.jobTypingUntilEpochMs)
        // Backwards clocks fail closed too.
        assertFalse(state.enforceJobTypingLease(0L).jobTyping)
    }

    @Test
    fun `typing false clears immediately`() {
        val typing = GerinAgentState().withJobTyping(true, 1_000L)
        val cleared = typing.withJobTyping(false, 2_000L)
        assertFalse(cleared.jobTyping)
        assertEquals(0L, cleared.jobTypingUntilEpochMs)
    }

    @Test
    fun `job disappearance alone never clears typing`() {
        val typing = GerinAgentState().withJobTyping(true, nowEpochMs = 5_000L)
        // GET /jobs no longer lists the job (Durry fixture): only the lease runs.
        val reconciled = typing.onActiveJobsChanged(hasCurrentJob = false, nowEpochMs = 6_000L)
        assertTrue(reconciled.jobTyping)
        // The main-channel 30 s done/orphan leases are untouched by this policy.
        assertNull(reconciled.progress)
        // Once the 25 s lease expires, typing clears on its own.
        assertFalse(typing.onActiveJobsChanged(false, 5_000L + AGENT_JOB_TYPING_LEASE_MS).jobTyping)
        // A present job changes nothing either.
        assertTrue(typing.onActiveJobsChanged(hasCurrentJob = true, nowEpochMs = 6_000L).jobTyping)
    }

    @Test
    fun `stale job events are ignored`() {
        assertTrue(shouldApplyJobStreamEvent("job-1", "job-1"))
        assertTrue(shouldApplyJobStreamEvent("job-1", null)) // stream-scoped events carry no id
        assertFalse(shouldApplyJobStreamEvent("job-1", "job-2"))
        assertFalse(shouldApplyJobStreamEvent(null, "job-1"))
        assertFalse(shouldApplyJobStreamEvent(null, null))
    }

    @Test
    fun `terminal cleanup clears every ephemeral value`() {
        val dirty = GerinAgentState(
            jobStreamJobId = "job-1",
            jobTyping = true,
            jobTypingUntilEpochMs = 99_000L,
            agentDrafts = listOf(AgentJobDraft("d1", "partial assistant answer")),
            activityLabel = "Otevírám prohlížeč",
            activityStep = "Hledám",
            activityTools = mapOf("browser" to true),
            progress = AgentProgress("using_tools", "browser", "Otevírám prohlížeč"),
        )
        val cleared = dirty.clearJobStreamState()
        assertNull(cleared.jobStreamJobId)
        assertFalse(cleared.jobTyping)
        assertEquals(0L, cleared.jobTypingUntilEpochMs)
        assertTrue(cleared.agentDrafts.isEmpty())
        assertNull(cleared.activityLabel)
        assertNull(cleared.activityStep)
        assertTrue(cleared.activityTools.isEmpty())
        // Main-channel progress is owned by the main event policy, not this cleanup.
        assertEquals(AgentProgress("using_tools", "browser", "Otevírám prohlížeč"), cleared.progress)
    }

    @Test
    fun `progress label flows into activityLabel and terminal events clear it`() {
        val withLabel = GerinAgentState()
            .withProgress(AgentProgress("using_tools", "browser", "Otevírám prohlížeč"), 100L)
        assertEquals("Otevírám prohlížeč", withLabel.activityLabel)

        // Old events without a label keep the localized fallback (null).
        val legacy = GerinAgentState().withProgress(AgentProgress("thinking"), 100L)
        assertNull(legacy.activityLabel)

        // A label-less progress event clears a previous label.
        val cleared = withLabel.withProgress(AgentProgress("thinking"), 200L)
        assertNull(cleared.activityLabel)

        // Terminal events clear the label with the rest of the progress state.
        val terminal = withLabel.markAgentTerminalEventReceived()
        assertNull(terminal.activityLabel)
        assertNull(terminal.progress)
    }

    @Test
    fun `existing done and orphan leases are preserved with labels present`() {
        // Regression guard for the live fixture: label support must not change
        // the 30 s done/orphan lease behavior.
        val thinking = GerinAgentState()
            .withProgress(AgentProgress("thinking", label = "Přemýšlím"), nowEpochMs = 2_672L)
        val orphaned = thinking.reconcileAgentProgress(hasCurrentJob = false, nowEpochMs = 7_822L)
        assertEquals("thinking", orphaned.progress?.phase)
        assertEquals(7_822L, orphaned.progressOrphanedAtEpochMs)
        val done = orphaned.withProgress(AgentProgress("done"), nowEpochMs = 8_698L)
        assertTrue(done.isDoneLeaseActive(8_698L))
        assertTrue(done.isDoneLeaseActive(8_698L + AGENT_DONE_LEASE_MS))
        assertFalse(done.isDoneLeaseActive(8_699L + AGENT_DONE_LEASE_MS))
        val final = done.markAgentTerminalEventReceived()
        assertFalse(shouldApplyAgentProgress(final, "done"))
    }
}
