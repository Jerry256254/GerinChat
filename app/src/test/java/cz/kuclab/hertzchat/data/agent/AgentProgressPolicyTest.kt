package cz.kuclab.hertzchat.data.agent

import cz.kuclab.hertzchat.network.agent.AgentProgress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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
        assertEquals(true, done.isDoneLeaseActive(1_000L))
        assertEquals(true, done.isDoneLeaseActive(1_000L + AGENT_DONE_LEASE_MS))
        assertEquals(false, done.isDoneLeaseActive(1_001L + AGENT_DONE_LEASE_MS))
        assertEquals(false, done.isDoneLeaseActive(999L))
        assertEquals(false, done.copy(progressDoneAtEpochMs = null).isDoneLeaseActive(1_000L))
        assertEquals(false, done.copy(progress = AgentProgress("thinking")).isDoneLeaseActive(1_000L))
        assertEquals(done, done.enforceDoneLease(1_000L))
        val expired = done.enforceDoneLease(1_001L + AGENT_DONE_LEASE_MS)
        assertNull(expired.progress)
        assertNull(expired.progressDoneAtEpochMs)
    }

    @Test
    fun `late done requires a current job while real work phases keep existing behavior`() {
        assertEquals(false, shouldApplyAgentProgress("done", hasCurrentJob = false))
        assertEquals(true, shouldApplyAgentProgress("done", hasCurrentJob = true))
        assertEquals(true, shouldApplyAgentProgress("thinking", hasCurrentJob = false))
        assertEquals(true, shouldApplyAgentProgress("using_tools", hasCurrentJob = false))
        assertEquals(true, shouldApplyAgentProgress("waiting_for_user", hasCurrentJob = false))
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
