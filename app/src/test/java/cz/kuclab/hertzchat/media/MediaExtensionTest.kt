package cz.kuclab.hertzchat.media

import org.junit.Assert.assertEquals
import org.junit.Test

class MediaExtensionTest {
    @Test
    fun `voice MIME types stay M4A rather than becoming video MP4`() {
        assertEquals("m4a", mediaExtensionFor("audio/m4a"))
        assertEquals("m4a", mediaExtensionFor("audio/mp4a-latm"))
        assertEquals("mp4", mediaExtensionFor("video/mp4"))
        assertEquals("m4a", mediaExtensionFor("audio/mp4"))
    }

    @Test
    fun `image and fallback mappings are preserved`() {
        assertEquals("jpg", mediaExtensionFor("image/jpeg"))
        assertEquals("png", mediaExtensionFor("image/png"))
        assertEquals("bin", mediaExtensionFor("application/octet-stream"))
    }
}
