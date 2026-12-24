package cz.kuclab.hertzchat.data.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentTerminalJobRegistryTest {
    @Test
    fun `terminal tombstones are isolated by link and survive registry replacement`() {
        val registry = AgentTerminalJobRegistry()
        registry.mark("link-1", "job-1")
        registry.mark("link-2", "job-1")

        assertTrue(registry.isTerminated("link-1", "job-1"))
        assertTrue(registry.isTerminated("link-2", "job-1"))
        assertFalse(registry.isTerminated("link-1", "job-2"))
        assertEquals(setOf("job-1"), registry.idsForLink("link-1"))

        registry.replaceForLink("link-1", setOf("job-3"))
        assertFalse(registry.isTerminated("link-1", "job-1"))
        assertTrue(registry.isTerminated("link-1", "job-3"))
        assertTrue(registry.isTerminated("link-2", "job-1"))
    }

    @Test
    fun `stale active snapshot cannot revive a terminated job or affect a newer one`() {
        val registry = AgentTerminalJobRegistry()
        registry.mark("link-1", "job-final")
        val jobs = listOf(
            ActiveAgentJob("link-1", "job-final", "message-1", 1L, "bezi"),
            ActiveAgentJob("link-1", "job-new", "message-2", 2L, "bezi"),
            ActiveAgentJob("link-2", "job-final", "message-3", 3L, "bezi"),
        )

        assertEquals(
            listOf(jobs[1]),
            filterTerminatedAgentJobs(jobs, "link-1", registry),
        )
    }

    @Test
    fun `registry is bounded and clear removes every link`() {
        val registry = AgentTerminalJobRegistry(capacity = 2)
        registry.mark("link-1", "job-1")
        registry.mark("link-1", "job-2")
        registry.mark("link-1", "job-3")

        assertFalse(registry.isTerminated("link-1", "job-1"))
        assertTrue(registry.isTerminated("link-1", "job-2"))
        assertTrue(registry.isTerminated("link-1", "job-3"))
        registry.clear()
        assertFalse(registry.isTerminated("link-1", "job-2"))
        assertFalse(registry.isTerminated("link-1", "job-3"))
    }
}
