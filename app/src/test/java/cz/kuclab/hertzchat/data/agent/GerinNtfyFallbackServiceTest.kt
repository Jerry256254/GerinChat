package cz.kuclab.hertzchat.data.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class GerinNtfyFallbackServiceTest {
    @Test
    fun `stream restart key changes with topic and link`() {
        val original = ntfyFallbackStreamKey("link-1", "topic-a")
        assertEquals(original, ntfyFallbackStreamKey("link-1", "topic-a"))
        assertNotEquals(original, ntfyFallbackStreamKey("link-1", "topic-b"))
        assertNotEquals(original, ntfyFallbackStreamKey("link-2", "topic-a"))
    }
}
