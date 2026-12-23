package cz.kuclab.hertzchat.network.agent.features

import cz.kuclab.hertzchat.network.agent.AgentContractException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class GerinPreviewJsonTest {

    private fun metaBody(
        pages: String = "\"page-1.png\"",
        type: String = "pdf",
        name: String = "doc.pdf",
        download: String = "/app/api/agent/channel/v1/files/file-1",
        pageCount: Int = 1,
    ): String = """{"pages":[$pages],"type":"$type","name":"$name","download":"$download","pageCount":$pageCount}"""

    private fun expectContract(body: String, fileId: String = "file-1") {
        try {
            GerinPreviewJson.parsePreviewMeta(body, fileId)
            fail("accepted invalid metadata: $body")
        } catch (expected: AgentContractException) {
            // expected
        }
    }

    @Test
    fun `valid metadata parses with identity fields`() {
        val meta = GerinPreviewJson.parsePreviewMeta(metaBody(), "file-1")
        assertEquals("file-1", meta.fileId)
        assertEquals("doc.pdf", meta.name)
        assertEquals("pdf", meta.type)
        assertEquals(1, meta.pageCount)
        assertEquals(listOf("page-1.png"), meta.pages)
        assertEquals("/app/api/agent/channel/v1/files/file-1", meta.downloadPath)
    }

    @Test
    fun `data-wrapped metadata parses too`() {
        val wrapped = """{"data":${metaBody()}}"""
        val meta = GerinPreviewJson.parsePreviewMeta(wrapped, "file-1")
        assertEquals("file-1", meta.fileId)
    }

    @Test
    fun `multi-page metadata parses in order`() {
        val meta = GerinPreviewJson.parsePreviewMeta(
            metaBody(pages = "\"page-1.png\",\"page-2.png\",\"page-3.png\"", pageCount = 3),
            "file-1",
        )
        assertEquals(3, meta.pageCount)
        assertEquals(listOf("page-1.png", "page-2.png", "page-3.png"), meta.pages)
    }

    @Test
    fun `page count must be within 1 to 100`() {
        expectContract(metaBody(pageCount = 0))
        expectContract(metaBody(pageCount = 101))
        expectContract(metaBody(pageCount = -3))
        // Boundary: 100 pages is the documented maximum.
        val pages = (1..100).joinToString(",") { "\"page-$it.png\"" }
        val meta = GerinPreviewJson.parsePreviewMeta(metaBody(pages = pages, pageCount = 100), "file-1")
        assertEquals(100, meta.pageCount)
    }

    @Test
    fun `quoted page count is a type violation`() {
        expectContract("""{"pages":["page-1.png"],"type":"pdf","name":"d","download":"/app/api/agent/channel/v1/files/file-1","pageCount":"1"}""")
    }

    @Test
    fun `pages list must match pageCount exactly`() {
        expectContract(metaBody(pages = "\"page-1.png\",\"page-2.png\"", pageCount = 1))
        expectContract(metaBody(pages = "", pageCount = 1))
    }

    @Test
    fun `page names must be canonical and consistent`() {
        expectContract(metaBody(pages = "\"cover.png\"", pageCount = 1))
        expectContract(metaBody(pages = "\"page-0.png\"", pageCount = 1))
        expectContract(metaBody(pages = "\"page-2.png\"", pageCount = 1)) // beyond pageCount
        expectContract(metaBody(pages = "\"page-1.png\",\"page-1.png\"", pageCount = 2)) // duplicate
        expectContract(metaBody(pages = "1", pageCount = 1)) // non-string entry
    }

    @Test
    fun `download path must be the canonical row of the same file`() {
        expectContract(metaBody(download = "/app/api/agent/channel/v1/files/other-file"))
        expectContract(metaBody(download = "https://evil.com/app/api/agent/channel/v1/files/file-1"))
        expectContract(metaBody(download = "https://heygerin.com/app/api/agent/channel/v1/files/file-1"))
        expectContract(metaBody(download = "/app/api/agent/channel/v1/files/file-1?token=x"))
        expectContract(metaBody(download = "/app/api/agent/channel/v1/files/file-1/preview"))
    }

    @Test
    fun `unsupported types are rejected`() {
        expectContract(metaBody(type = "exe"))
        expectContract(metaBody(type = "png"))
        expectContract(metaBody(type = ""))
        // Every documented type is accepted, including legacy Office formats.
        for (type in listOf("pdf", "docx", "xlsx", "pptx", "doc", "xls", "ppt")) {
            val meta = GerinPreviewJson.parsePreviewMeta(metaBody(type = type), "file-1")
            assertEquals(type, meta.type)
        }
    }

    @Test
    fun `names must be sane single-line text`() {
        expectContract(metaBody(name = ""))
        expectContract(metaBody(name = "a\nb"))
        expectContract(metaBody(name = "x".repeat(161)))
        assertEquals(
            "x".repeat(160),
            GerinPreviewJson.parsePreviewMeta(metaBody(name = "x".repeat(160)), "file-1").name,
        )
    }

    @Test
    fun `malformed json and wrong shapes are rejected`() {
        expectContract("not json")
        expectContract("[]")
        expectContract("null")
        expectContract("{}")
        expectContract("""{"pages":["page-1.png"]}""")
    }

    @Test
    fun `invalid expected file id is rejected`() {
        expectContract(metaBody(), fileId = "../etc")
        expectContract(metaBody(), fileId = "")
    }

    @Test
    fun `page name helper validates the canonical pattern`() {
        assertEquals(1, previewPageNumber("page-1.png"))
        assertEquals(100, previewPageNumber("page-100.png"))
        assertEquals(null, previewPageNumber("page-101.png"))
        assertEquals(null, previewPageNumber("page-0.png"))
        assertEquals(null, previewPageNumber("page-1.PNG"))
        assertEquals(null, previewPageNumber("page-1.png "))
        assertEquals(null, previewPageNumber("page-.png"))
    }

    @Test
    fun `png magic validation accepts real headers and rejects others`() {
        val png = byteArrayOf(
            0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
            0, 0, 0, 0x0D, 0x49, 0x48, 0x44, 0x52, // IHDR length+type
            0, 0, 0, 0, 0, 0, 0, 0,
        )
        assertTrue(isPngBytes(png))
        assertTrue(!isPngBytes(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47)))
        assertTrue(!isPngBytes("not a png at all........".toByteArray()))
        assertTrue(!isPngBytes(ByteArray(0)))
        // JPEG magic must not pass.
        assertTrue(!isPngBytes(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0)))
    }
}
