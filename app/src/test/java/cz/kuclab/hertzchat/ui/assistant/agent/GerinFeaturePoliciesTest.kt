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
}
