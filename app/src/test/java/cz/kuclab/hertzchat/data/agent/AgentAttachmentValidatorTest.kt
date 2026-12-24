package cz.kuclab.hertzchat.data.agent

import cz.kuclab.hertzchat.network.agent.AgentContractException
import cz.kuclab.hertzchat.network.agent.AgentLimits
import java.io.File
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class AgentAttachmentValidatorTest {
    private lateinit var directory: File
    private val limits = AgentLimits(
        maxFileBytes = 1024L,
        maxAttachments = 2,
        maxTotalBytes = 2048L,
        allowedMimeTypes = setOf("image/png", "text/plain", "application/vnd.openxmlformats-officedocument.wordprocessingml.document"),
    )

    @Before fun setUp() {
        directory = Files.createTempDirectory("gerin-agent-validator").toFile()
    }

    @After fun tearDown() {
        directory.deleteRecursively()
    }

    @Test
    fun `PNG magic is checked instead of trusting the filename`() {
        val valid = File(directory, "valid.bin").apply {
            writeBytes(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 1, 2, 3))
        }
        assertEquals("image/png", AgentAttachmentValidator.validate(valid, "image/png", limits))
        val fake = File(directory, "fake.png").apply { writeBytes("not a png".toByteArray()) }
        assertRejected(fake, "image/png")
    }

    @Test
    fun `text rejects NUL and active HTML but accepts plain text`() {
        val plain = File(directory, "plain.txt").apply { writeText("hello\nworld") }
        assertEquals("text/plain", AgentAttachmentValidator.validate(plain, "text/plain", limits))
        val active = File(directory, "active.txt").apply { writeText("<script>alert(1)</script>") }
        assertRejected(active, "text/plain")
        val binary = File(directory, "binary.txt").apply { writeBytes(byteArrayOf(1, 0, 2)) }
        assertRejected(binary, "text/plain")
    }

    @Test
    fun `UTF-16 plain text is accepted without allowing binary or active content`() {
        val plain = File(directory, "utf16.txt").apply {
            writeBytes(byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + "hello\nworld".toByteArray(Charsets.UTF_16LE))
        }
        assertEquals("text/plain", AgentAttachmentValidator.validate(plain, "text/plain", limits))
        val active = File(directory, "utf16-active.txt").apply {
            writeBytes(
                byteArrayOf(0xFF.toByte(), 0xFE.toByte()) +
                    "<script>alert(1)</script>".toByteArray(Charsets.UTF_16LE),
            )
        }
        assertRejected(active, "text/plain")
    }

    @Test
    fun `PDF active names are exact tokens rather than substring matches`() {
        val benign = File(directory, "benign.pdf").apply { writeText("%PDF-1.4\n/JSON\n%%EOF") }
        assertEquals(
            "application/pdf",
            AgentAttachmentValidator.validate(
                benign,
                "application/pdf",
                limits.copy(allowedMimeTypes = limits.allowedMimeTypes + "application/pdf"),
            ),
        )
        val active = File(directory, "active.pdf").apply { writeText("%PDF-1.4\n/JS\n%%EOF") }
        try {
            AgentAttachmentValidator.validate(
                active,
                "application/pdf",
                limits.copy(allowedMimeTypes = limits.allowedMimeTypes + "application/pdf"),
            )
            throw AssertionError("accepted active PDF")
        } catch (expected: AgentContractException) {
            // expected
        }
    }

    @Test
    fun `Office macros are rejected while an inert document passes`() {
        val inert = File(directory, "inert.docx")
        writeOffice(inert, includeMacro = false)
        assertEquals(
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            AgentAttachmentValidator.validate(
                inert,
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                limits,
            ),
        )
        val macro = File(directory, "macro.docx")
        writeOffice(macro, includeMacro = true)
        assertRejected(macro, "application/vnd.openxmlformats-officedocument.wordprocessingml.document")
    }

    @Test
    fun `size and MIME limits fail closed`() {
        val large = File(directory, "large.txt").apply { writeBytes(ByteArray(2048)) }
        assertRejected(large, "text/plain")
        val unknown = File(directory, "unknown.exe").apply { writeBytes(byteArrayOf(1)) }
        assertRejected(unknown, "application/octet-stream")
    }

    @Test
    fun `download resolves octet-stream PPTX and still validates Office content`() {
        val pptx = File(directory, "slides.pptx")
        ZipOutputStream(pptx.outputStream()).use { zip ->
            listOf("[Content_Types].xml" to "<Types/>", "ppt/presentation.xml" to "<presentation/>")
                .forEach { (name, text) ->
                    zip.putNextEntry(ZipEntry(name))
                    zip.write(text.toByteArray())
                    zip.closeEntry()
                }
        }
        assertEquals(
            "application/vnd.openxmlformats-officedocument.presentationml.presentation",
            AgentAttachmentValidator.validateDownload(
                pptx,
                "application/octet-stream",
                "slides.pptx",
            ),
        )
        val fake = File(directory, "fake.pptx").apply { writeText("not a zip") }
        assertDownloadRejected(fake, "application/octet-stream", "fake.pptx")
    }

    @Test
    fun `download checks MP4 and WebM magic instead of trusting extensions`() {
        val mp4 = File(directory, "movie.mp4").apply {
            writeBytes(
                byteArrayOf(
                    0, 0, 0, 24,
                    'f'.code.toByte(), 't'.code.toByte(), 'y'.code.toByte(), 'p'.code.toByte(),
                    'i'.code.toByte(), 's'.code.toByte(), 'o'.code.toByte(), 'm'.code.toByte(),
                ),
            )
        }
        assertEquals(
            "video/mp4",
            AgentAttachmentValidator.validateDownload(mp4, "application/octet-stream", "movie.mp4"),
        )
        val webm = File(directory, "movie.webm").apply {
            writeBytes(byteArrayOf(0x1A, 0x45, 0xDF.toByte(), 0xA3.toByte(), 1, 2, 3))
        }
        assertEquals(
            "video/webm",
            AgentAttachmentValidator.validateDownload(webm, "video/webm", "movie.webm"),
        )
        val fake = File(directory, "fake.mp4").apply { writeText("not a video") }
        assertDownloadRejected(fake, "application/octet-stream", "fake.mp4")
    }

    @Test
    fun `display names cannot escape the private directory`() {
        assertEquals("avatar.png", AgentAttachmentValidator.safeDisplayName("../../avatar.png"))
        assertTrue(AgentAttachmentValidator.safeDisplayName(null).isNotBlank())
    }

    private fun assertRejected(file: File, mime: String) {
        try {
            AgentAttachmentValidator.validate(file, mime, limits)
            throw AssertionError("accepted ${file.name}")
        } catch (expected: AgentContractException) {
            // expected
        }
    }

    private fun assertDownloadRejected(file: File, mime: String, fileName: String) {
        try {
            AgentAttachmentValidator.validateDownload(file, mime, fileName)
            throw AssertionError("accepted ${file.name}")
        } catch (expected: AgentContractException) {
            // expected
        }
    }

    private fun writeOffice(file: File, includeMacro: Boolean) {
        ZipOutputStream(file.outputStream()).use { zip ->
            listOf("[Content_Types].xml" to "<Types/>", "word/document.xml" to "<document/>").forEach { (name, text) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(text.toByteArray())
                zip.closeEntry()
            }
            if (includeMacro) {
                zip.putNextEntry(ZipEntry("word/vbaProject.bin"))
                zip.write(byteArrayOf(1, 2, 3))
                zip.closeEntry()
            }
        }
    }
}
