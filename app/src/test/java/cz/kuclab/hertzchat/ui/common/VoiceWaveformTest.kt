package cz.kuclab.hertzchat.ui.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceWaveformTest {
    @Test
    fun `waveform is deterministic and respects requested count`() {
        val first = VoiceWaveform.create(0.65f, 17)
        val second = VoiceWaveform.create(0.65f, 17)

        assertEquals(17, first.size)
        assertEquals(first, second)
        assertTrue(VoiceWaveform.create(0.5f, 0).isEmpty())
        assertTrue(VoiceWaveform.create(0.5f, -2).isEmpty())
    }

    @Test
    fun `all bars stay inside normalized drawing bounds`() {
        val bars = VoiceWaveform.create(1f, 64)

        assertTrue(bars.all { it.normalizedHeight in 0.08f..1f })
        assertTrue(bars.all { it.alpha in 0f..1f })
        assertTrue(bars.all { it.normalizedHeight.isFinite() && it.alpha.isFinite() })
    }

    @Test
    fun `higher audio level never shortens a bar`() {
        val quiet = VoiceWaveform.create(0.1f, 32)
        val loud = VoiceWaveform.create(0.9f, 32)

        quiet.zip(loud).forEach { (quietBar, loudBar) ->
            assertTrue(loudBar.normalizedHeight >= quietBar.normalizedHeight)
        }
    }

    @Test
    fun `invalid levels have safe finite geometry`() {
        assertEquals(VoiceWaveform.create(0f, 12), VoiceWaveform.create(Float.NaN, 12))
        assertEquals(VoiceWaveform.create(0f, 12), VoiceWaveform.create(Float.NEGATIVE_INFINITY, 12))
        assertEquals(VoiceWaveform.create(1f, 12), VoiceWaveform.create(Float.POSITIVE_INFINITY, 12))
        assertEquals(VoiceWaveform.create(0f, 12), VoiceWaveform.create(-4f, 12))
        assertEquals(VoiceWaveform.create(1f, 12), VoiceWaveform.create(4f, 12))
    }

    @Test
    fun `bar geometry fits every width and keeps multi-bar gaps discrete`() {
        listOf(0.5f, 1f, 2f, 3f, 5f, 92f, 320f).forEach { width ->
            val geometry = VoiceWaveform.geometry(
                width = width,
                requestedBarWidth = 3f,
                requestedGap = 3f,
            )
            assertTrue(geometry.count >= 1)
            assertTrue(geometry.barWidth > 0f)
            assertTrue("width=$width total=${geometry.totalWidth}", geometry.totalWidth <= width + 0.0001f)
            if (geometry.count > 1) assertTrue(geometry.gap >= 1f)
        }
    }

    @Test
    fun `invalid drawing constraints produce no geometry`() {
        assertEquals(0, VoiceWaveform.geometry(0f, 3f, 3f).count)
        assertEquals(0, VoiceWaveform.geometry(Float.NaN, 3f, 3f).count)
        assertEquals(0, VoiceWaveform.geometry(20f, 0f, 3f).count)
        assertEquals(0, VoiceWaveform.geometry(20f, 3f, Float.NaN).count)
    }
}
