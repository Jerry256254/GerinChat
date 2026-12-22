package cz.kuclab.hertzchat.ui.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BlockedHatchTest {
    @Test
    fun hatchCoversTheWholeCardWithEvenSpacing() {
        val starts = blockedHatchStarts(width = 100f, height = 50f, spacing = 20f)

        assertEquals(-50f, starts.first(), 0f)
        assertTrue(starts.last() < 150f)
        assertTrue(starts.last() + 20f >= 150f)
        starts.zipWithNext().forEach { (first, second) ->
            assertEquals(20f, second - first, 0f)
        }
    }

    @Test
    fun emptyCardsProduceNoLines() {
        assertTrue(blockedHatchStarts(0f, 50f, 20f).isEmpty())
        assertTrue(blockedHatchStarts(100f, 0f, 20f).isEmpty())
    }

    @Test(expected = IllegalArgumentException::class)
    fun nonPositiveSpacingIsRejected() {
        blockedHatchStarts(100f, 50f, 0f)
    }
}
