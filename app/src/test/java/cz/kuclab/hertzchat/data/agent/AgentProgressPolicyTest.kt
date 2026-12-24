package cz.kuclab.hertzchat.data.agent

import cz.kuclab.hertzchat.network.agent.AgentProgress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentProgressPolicyTest {
    @Test
    fun `done timestamp starts once and repeated done never extends it`() {
        val thinking = GerinAgentState().withProgress(AgentProgress("thinking"), 100L)
        assertNull(thinking.progressDoneAtEpochMs)
        val done = thinking.withProgress(AgentProgress("done"), 200L)
        assertEquals(200L, done.progressDoneAtEpochMs)
        val repeated = done.withProgress(AgentProgress("done"), 250L)
        assertEquals(200L, repeated.progressDoneAtEpochMs)
        val cleared = repeated.withProgress(null, 300L)
        assertNull(cleared.progress)
        assertNull(cleared.progressDoneAtEpochMs)
    }

    @Test
    fun `done lease is bounded and fails closed for missing or backwards time`() {
        val done = GerinAgentState(
            progress = AgentProgress("done"),
            progressDoneAtEpochMs = 1_000L,
        )
        assertTrue(done.isDoneLeaseActive(1_000L))
        assertTrue(done.isDoneLeaseActive(1_000L + AGENT_DONE_LEASE_MS))
        assertFalse(done.isDoneLeaseActive(1_001L + AGENT_DONE_LEASE_MS))
        assertFalse(done.isDoneLeaseActive(999L))
        assertFalse(done.copy(progressDoneAtEpochMs = null).isDoneLeaseActive(1_000L))
        assertFalse(done.copy(progress = AgentProgress("thinking")).isDoneLeaseActive(1_000L))
        assertEquals(done, done.enforceDoneLease(1_000L))
        val expired = done.enforceDoneLease(1_001L + AGENT_DONE_LEASE_MS)
        assertNull(expired.progress)
        assertNull(expired.progressDoneAtEpochMs)
        assertTrue(expired.agentTerminalEventReceived)
        assertFalse(shouldApplyAgentProgress(expired, "done"))
        assertFalse(
            expired.withProgress(AgentProgress("thinking"), 2_000L).agentTerminalEventReceived,
        )
    }

    @Test
    fun `live fixture keeps typing across job disappearance done and final message`() {
        val thinking = GerinAgentState()
            .withProgress(AgentProgress("thinking"), nowEpochMs = 2_672L)

        // Durry fixture: GET /jobs is empty at 7822 ms, before done/final at 8698 ms.
        val orphaned = thinking.reconcileAgentProgress(
            hasCurrentJob = false,
            nowEpochMs = 7_822L,
        )
        assertEquals("thinking", orphaned.progress?.phase)
        assertEquals(7_822L, orphaned.progressOrphanedAtEpochMs)
        assertTrue(shouldApplyAgentProgress(orphaned, "done"))

        val done = orphaned.withProgress(AgentProgress("done"), nowEpochMs = 8_698L)
        assertEquals("done", done.progress?.phase)
        assertEquals(8_698L, done.progressDoneAtEpochMs)
        assertNull(done.progressOrphanedAtEpochMs)
        assertTrue(done.isDoneLeaseActive(8_698L))
        assertTrue(done.reconcileAgentProgress(false, 8_698L).isDoneLeaseActive(8_698L))

        val final = done.markAgentTerminalEventReceived()
        assertNull(final.progress)
        assertTrue(final.agentTerminalEventReceived)
        assertFalse(shouldApplyAgentProgress(final, "done"))
        assertEquals(final, final.withProgress(AgentProgress("done"), nowEpochMs = 8_700L))
    }

    @Test
    fun `late done cannot revive an expired done or orphaned lease at event arrival`() {
        val done = GerinAgentState(
            progress = AgentProgress("done"),
            progressDoneAtEpochMs = 1_000L,
        )
        val lateAfterDone = done.withProgress(
            AgentProgress("done"),
            1_001L + AGENT_DONE_LEASE_MS,
        )
        assertNull(lateAfterDone.progress)
        assertTrue(lateAfterDone.agentTerminalEventReceived)

        val orphaned = GerinAgentState()
            .withProgress(AgentProgress("thinking"), 100L)
            .reconcileAgentProgress(false, 1_000L)
        val lateAfterOrphan = orphaned.withProgress(
            AgentProgress("done"),
            1_001L + AGENT_ORPHANED_PROGRESS_LEASE_MS,
        )
        assertNull(lateAfterOrphan.progress)
        assertTrue(lateAfterOrphan.agentTerminalEventReceived)
        assertFalse(shouldApplyAgentProgress(lateAfterOrphan, "done"))
    }

    @Test
    fun `late work is suppressed after final unless a different current job rearms it`() {
        val terminal = GerinAgentState()
            .withProgress(AgentProgress("thinking"), 100L)
            .markAgentTerminalEventReceived()

        assertFalse(shouldApplyAgentProgress(terminal, "thinking"))
        assertFalse(shouldApplyAgentProgress(terminal, "using_tools"))
        assertFalse(shouldApplyAgentProgress(terminal, "done"))
        assertTrue(shouldApplyAgentProgress(terminal, "thinking", rearmWork = true))
        assertTrue(shouldApplyAgentProgress(terminal, null))
    }

    @Test
    fun `new send or real work rearms done after a terminal event`() {
        val terminal = GerinAgentState()
            .withProgress(AgentProgress("thinking"), 100L)
            .markAgentTerminalEventReceived()
        assertFalse(shouldApplyAgentProgress(terminal, "done"))

        val newSend = terminal.withProgress(AgentProgress("thinking"), 200L)
        assertFalse(newSend.agentTerminalEventReceived)
        assertTrue(shouldApplyAgentProgress(newSend, "done"))

        val newTools = terminal.withProgress(AgentProgress("using_tools"), 300L)
        assertFalse(newTools.agentTerminalEventReceived)
        assertTrue(shouldApplyAgentProgress(newTools, "done"))

        // Clearing progress alone is not new work and must not rearm a stale done.
        val cleared = terminal.withProgress(null, 400L)
        assertTrue(cleared.agentTerminalEventReceived)
        assertFalse(shouldApplyAgentProgress(cleared, "done"))
    }

    @Test
    fun `orphaned work expires instead of typing forever`() {
        val thinking = GerinAgentState().withProgress(AgentProgress("thinking"), 100L)
        val orphaned = thinking.reconcileAgentProgress(false, 1_000L)
        assertEquals("thinking", orphaned.progress?.phase)
        assertEquals(
            orphaned,
            orphaned.reconcileAgentProgress(false, 1_000L + AGENT_ORPHANED_PROGRESS_LEASE_MS),
        )
        val expired = orphaned.reconcileAgentProgress(
            false,
            1_001L + AGENT_ORPHANED_PROGRESS_LEASE_MS,
        )
        assertNull(expired.progress)
        assertNull(expired.progressOrphanedAtEpochMs)
        assertTrue(expired.agentTerminalEventReceived)
        assertFalse(shouldApplyAgentProgress(expired, "done"))

        val jobReturned = orphaned.reconcileAgentProgress(true, 2_000L)
        assertEquals("thinking", jobReturned.progress?.phase)
        assertNull(jobReturned.progressOrphanedAtEpochMs)
    }

    @Test
    fun `new receipt resets stale activity but idempotent receipt preserves it`() {
        val done = AgentProgress("done")
        assertEquals("thinking", receiptProgress(done, wasCurrent = false).phase)
        assertEquals("thinking", receiptProgress(AgentProgress("using_tools"), wasCurrent = false).phase)
        assertEquals(done, receiptProgress(done, wasCurrent = true))
        assertEquals("thinking", receiptProgress(null, wasCurrent = true).phase)
    }
}
