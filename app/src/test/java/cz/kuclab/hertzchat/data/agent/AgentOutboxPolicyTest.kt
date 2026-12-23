package cz.kuclab.hertzchat.data.agent

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentOutboxPolicyTest {
    @Test
    fun `pending sending and ordinary failures are retryable`() {
        assertTrue(isRetryableAgentOutbox("PENDING", null))
        assertTrue(isRetryableAgentOutbox("SENDING", null))
        assertTrue(isRetryableAgentOutbox("FAILED", null))
        assertTrue(isRetryableAgentOutbox("FAILED", "E_UNAVAILABLE"))
    }

    @Test
    fun `replacement and account isolation failures never retry`() {
        assertFalse(isRetryableAgentOutbox("FAILED", "LINK_REPLACED"))
        assertFalse(isRetryableAgentOutbox("FAILED", "ACCOUNT_ISOLATED"))
        assertFalse(isRetryableAgentOutbox("DONE", null))
    }
}
