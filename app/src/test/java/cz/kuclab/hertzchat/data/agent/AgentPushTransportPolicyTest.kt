package cz.kuclab.hertzchat.data.agent

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentPushTransportPolicyTest {
    @Test
    fun `pending distributor attempt without topic gets immediate ntfy fallback`() {
        assertTrue(
            needsNtfyFallbackDuringPushAttempt(
                enabled = true,
                unifiedPushAttempted = true,
                unifiedPushRegistered = false,
                hasNtfyTopic = false,
            ),
        )
    }

    @Test
    fun `existing transport or opt out never rotates fallback`() {
        assertFalse(needsNtfyFallbackDuringPushAttempt(true, unifiedPushAttempted = true, unifiedPushRegistered = false, hasNtfyTopic = true))
        assertFalse(needsNtfyFallbackDuringPushAttempt(true, unifiedPushAttempted = true, unifiedPushRegistered = true, hasNtfyTopic = false))
        assertFalse(needsNtfyFallbackDuringPushAttempt(false, unifiedPushAttempted = true, unifiedPushRegistered = false, hasNtfyTopic = false))
        assertFalse(needsNtfyFallbackDuringPushAttempt(true, unifiedPushAttempted = false, unifiedPushRegistered = false, hasNtfyTopic = false))
    }
}
