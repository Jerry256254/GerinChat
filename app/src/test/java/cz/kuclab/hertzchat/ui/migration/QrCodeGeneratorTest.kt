package cz.kuclab.hertzchat.ui.migration

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QrCodeGeneratorTest {
    @Test
    fun `UTF-8 Czech payload is deterministic and contains both inks`() {
        val first = qrPixels("Příliš žluťoučký kůň", 64)
        val second = qrPixels("Příliš žluťoučký kůň", 64)

        assertEquals(64 * 64, first.size)
        assertArrayEquals(first, second)
        assertTrue(first.any { it == -0x1000000 })
        assertTrue(first.any { it == -1 })
    }

    @Test
    fun `different payload changes the matrix`() {
        val first = qrPixels("Hertz ID A", 64)
        val second = qrPixels("Hertz ID B", 64)
        assertFalse(first.contentEquals(second))
    }
}
