package cz.kuclab.hertzchat.data.agent

import cz.kuclab.hertzchat.network.agent.AgentContractException
import cz.kuclab.hertzchat.network.agent.AgentJobSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ActiveAgentJobTest {
    private fun job(
        id: String,
        seq: Long,
        state: String = "bezi",
        code: String? = null,
        unconfirmed: Boolean = false,
    ) = ActiveAgentJob(
        linkId = "link-1",
        jobId = id,
        messageId = "message-$id",
        messageSeq = seq,
        state = state,
        code = code,
        stopUnconfirmed = unconfirmed,
    )

    @Test
    fun `queue restoration keeps every job and the durable unconfirmed retry`() {
        val first = job("job-a", 57L)
        val second = job("job-b", 58L, state = "ceka")
        val retry = job("job-c", 59L, state = "chyba", code = "E_ZRUSENO", unconfirmed = true)
        val restored = ActiveAgentJobCodec.decode(
            "link-1",
            ActiveAgentJobCodec.encode(listOf(retry, first, second)),
        )
        assertEquals(listOf(first, second, retry), restored)
        assertEquals("job-c", restored.currentStopJob()?.jobId)
        assertTrue(restored.currentStopJob()?.stopUnconfirmed == true)
        assertEquals("E_ZRUSENO", restored.currentStopJob()?.code)
    }

    @Test
    fun `crossed two job click cannot stop the newer job and older job is retained`() {
        val first = job("job-a", 57L)
        val second = job("job-b", 58L, state = "ceka")
        val jobs = listOf(first, second)
        assertEquals("job-b", jobs.currentStopJob()?.jobId)
        assertNull(jobs.stopJobForClick("job-a"))
        assertEquals(second, jobs.stopJobForClick("job-b"))
        assertEquals(listOf(first, second), jobs)
        assertEquals(first, jobs.filterNot { it.jobId == "job-b" }.currentStopJob())
        val retryFirst = first.copy(state = "chyba", code = "E_ZRUSENO", stopUnconfirmed = true)
        val withOlderRetry = listOf(retryFirst, second)
        assertEquals(second, withOlderRetry.currentStopJob())
        assertEquals(retryFirst, withOlderRetry.stopJobForClick("job-a"))
    }

    @Test
    fun `active and terminal idempotent receipts preserve unconfirmed stop`() {
        val retry = job("job-a", 57L, state = "chyba", code = "E_ZRUSENO", unconfirmed = true)
        val jobs = listOf(retry)
        listOf("ceka", "bezi", "hotovo", "chyba").forEach { state ->
            val receipt = retry.copy(state = state, code = null, stopUnconfirmed = false)
            val result = jobs.applyReceiptJob(receipt)
            assertEquals(jobs, result)
            assertTrue(result.currentStopJob()?.stopUnconfirmed == true)
            assertEquals("E_ZRUSENO", result.currentStopJob()?.code)
        }
    }

    @Test
    fun `normal receipts add and remove only their own job`() {
        val first = job("job-a", 57L)
        val second = job("job-b", 58L, state = "ceka")
        val withBoth = emptyList<ActiveAgentJob>().applyReceiptJob(first).applyReceiptJob(second)
        assertEquals(listOf(first, second), withBoth)
        val afterFirstTerminal = withBoth.applyReceiptJob(first.copy(state = "hotovo"))
        assertEquals(listOf(second), afterFirstTerminal)
    }

    @Test
    fun `reconciliation is bounded and rotates past a failing older job`() {
        val first = job("job-a", 57L)
        val second = job("job-b", 58L)
        val current = job("job-c", 59L)
        val jobs = listOf(first, second, current)
        val (initialTargets, nextCursor) = jobs.reconciliationTargets(0)
        assertEquals(listOf(current, first), initialTargets)
        assertEquals(1, nextCursor)
        val (nextTargets, _) = jobs.reconciliationTargets(nextCursor)
        assertEquals(listOf(current, second), nextTargets)
        assertTrue(nextTargets.size <= 2)
    }

    @Test
    fun `shared jobs map to the observing link and preserve unconfirmed stop`() {
        val retry = job("job-retry", 58L, state = "chyba", code = "E_ZRUSENO", unconfirmed = true)
        val snapshots = listOf(
            AgentJobSnapshot(
                jobId = "job-foreign",
                conversationId = "conversation-1",
                messageId = "message-foreign",
                state = "ceka",
                stopped = false,
                terminal = false,
            ),
            AgentJobSnapshot(
                jobId = "job-retry",
                conversationId = "conversation-1",
                messageId = retry.messageId,
                state = "bezi",
                stopped = false,
                terminal = false,
            ),
        )
        val result = reconcileSharedAgentJobs(
            localLinkId = "link-local",
            conversationId = "conversation-1",
            retained = listOf(job("job-old", 1L), retry),
            snapshots = snapshots,
        ) { messageId -> if (messageId == "message-foreign") 99L else 58L }
        val foreign = result.first { it.jobId == "job-foreign" }
        assertEquals("link-local", foreign.linkId)
        assertEquals(99L, foreign.messageSeq)
        assertEquals(null, result.firstOrNull { it.jobId == "job-old" })
        assertEquals(true, result.first { it.jobId == "job-retry" }.stopUnconfirmed)
        assertEquals("chyba", result.first { it.jobId == "job-retry" }.state)
    }

    @Test
    fun `shared jobs reject another conversation before changing the queue`() {
        val snapshot = AgentJobSnapshot(
            jobId = "job-foreign",
            conversationId = "conversation-2",
            messageId = "message-foreign",
            state = "bezi",
            stopped = false,
            terminal = false,
        )
        try {
            reconcileSharedAgentJobs("link-1", "conversation-1", emptyList(), listOf(snapshot)) { 1L }
            throw AssertionError("accepted cross-conversation job")
        } catch (expected: AgentContractException) {
            // expected
        }
    }

    @Test
    fun `codec rejects cross link duplicate and contradictory retry metadata`() {
        val valid = job("job-a", 57L)
        val invalidValues = listOf(
            ActiveAgentJobCodec.encode(listOf(valid)).replace("\"link-1\"", "\"link-2\""),
            """[{"linkId":"link-1","jobId":"job-a","messageId":"message-a","messageSeq":57,"state":"bezi","stopUnconfirmed":true}]""",
            """[{"linkId":"link-1","jobId":"job-a","messageId":"message-a","messageSeq":57,"state":"bezi"}]""",
        )
        invalidValues.forEach { value ->
            try {
                ActiveAgentJobCodec.decode("link-1", value)
                throw AssertionError("accepted invalid active job metadata")
            } catch (expected: AgentContractException) {
                // expected
            }
        }
        try {
            ActiveAgentJobCodec.encode(listOf(valid, valid))
            throw AssertionError("accepted duplicate job ids")
        } catch (expected: AgentContractException) {
            // expected
        }
    }
}
