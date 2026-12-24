package cz.kuclab.hertzchat.ui.assistant.agent

import org.junit.Assert.assertEquals
import org.junit.Test

class GerinFeaturePoliciesTest {
    @Test
    fun `quota fraction uses actual byte ratio`() {
        assertEquals(0.45f, storageQuotaFraction(1_800_000_000L, 4_000_000_000L), 0.0001f)
        assertEquals(0.5f, storageQuotaFraction(1L, 2L), 0.0f)
    }

    @Test
    fun `quota fraction is safe before load and for invalid counters`() {
        assertEquals(0f, storageQuotaFraction(0L, 0L), 0.0f)
        assertEquals(0f, storageQuotaFraction(10L, 0L), 0.0f)
        assertEquals(0f, storageQuotaFraction(-1L, 100L), 0.0f)
        assertEquals(0f, storageQuotaFraction(10L, -100L), 0.0f)
    }

    @Test
    fun `quota fraction clamps over quota and cannot overflow long`() {
        assertEquals(1f, storageQuotaFraction(200L, 100L), 0.0f)
        assertEquals(1f, storageQuotaFraction(Long.MAX_VALUE, Long.MAX_VALUE), 0.0f)
        assertEquals(1f, storageQuotaFraction(Long.MAX_VALUE, 1L), 0.0f)
    }

    @Test
    fun `usage reset countdown breaks remaining time into compact units`() {
        val now = 1_000_000L
        val reset = now + ((2L * 24L + 3L) * 60L + 4L) * 60_000L
        assertEquals(UsageResetCountdown(2L, 3L, 4L), usageResetCountdown(reset, now))
        assertEquals(UsageResetCountdown(0L, 0L, 1L), usageResetCountdown(now + 1L, now))
        assertEquals(UsageResetCountdown(0L, 0L, 1L), usageResetCountdown(now + 60_000L, now))
        assertEquals(UsageResetCountdown(0L, 1L, 0L), usageResetCountdown(now + 3_600_000L, now))
    }

    @Test
    fun `usage reset countdown handles missing and due values`() {
        assertEquals(null, usageResetCountdown(null, 10L))
        assertEquals(null, usageResetCountdown(10L, 10L))
        assertEquals(null, usageResetCountdown(9L, 10L))
    }
}
