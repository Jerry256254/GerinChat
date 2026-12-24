package cz.kuclab.hertzchat.network.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentAttachmentTypesTest {
    @Test
    fun `octet-stream and blank MIME use known filename extensions`() {
        assertEquals(
            "application/vnd.openxmlformats-officedocument.presentationml.presentation",
            resolveAgentAttachmentMimeType("slides.PPTX", "application/octet-stream"),
        )
        assertEquals("video/mp4", resolveAgentAttachmentMimeType("movie.mp4", ""))
        assertEquals("image/png", resolveAgentAttachmentMimeType("../photo.png", null))
    }

    @Test
    fun `explicit conflicting MIME is never overridden by filename`() {
        assertEquals(
            "application/zip",
            resolveAgentAttachmentMimeType("document.docx", "application/zip"),
        )
        assertFalse(isSupportedAgentDownloadMime("application/zip"))
        assertEquals(
            "application/octet-stream",
            resolveAgentAttachmentMimeType("payload.bin", "application/octet-stream"),
        )
        assertFalse(isSupportedAgentDownloadMime("application/octet-stream"))
    }

    @Test
    fun `server allowlist comparison ignores casing and MIME parameters`() {
        assertTrue(isAgentMimeAllowed("Text/Plain; charset=utf-8", setOf("text/plain")))
        assertTrue(isAgentMimeAllowed("text/plain", setOf("Text/Plain; charset=utf-8")))
        assertFalse(isAgentMimeAllowed("image/png", setOf("text/plain")))
    }

    @Test
    fun `preview kinds cover GIF and all documented video extensions`() {
        assertEquals(AgentAttachmentKind.IMAGE, agentAttachmentKind("a.gif", "image/gif"))
        assertEquals(AgentAttachmentKind.IMAGE, agentAttachmentKind("a.png", "application/octet-stream"))
        assertEquals(AgentAttachmentKind.VIDEO, agentAttachmentKind("a.mp4", "video/mp4"))
        assertEquals(AgentAttachmentKind.VIDEO, agentAttachmentKind("a.webm", "application/octet-stream"))
        assertEquals(AgentAttachmentKind.VIDEO, agentAttachmentKind("a.mov", "application/octet-stream"))
        assertEquals(AgentAttachmentKind.VIDEO, agentAttachmentKind("a.m4v", "application/octet-stream"))
        assertEquals(AgentAttachmentKind.FILE, agentAttachmentKind("a.pdf", "application/pdf"))
        assertTrue(isSupportedAgentDownloadMime("video/quicktime"))
        assertTrue(isSupportedAgentDownloadMime("video/x-m4v"))
        assertTrue(isSupportedAgentDownloadMime("audio/mpeg"))
        assertEquals("audio/mpeg", resolveAgentAttachmentMimeType("note.mp3", "application/octet-stream"))
    }
}
