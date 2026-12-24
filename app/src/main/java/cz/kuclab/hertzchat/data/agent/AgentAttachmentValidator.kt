package cz.kuclab.hertzchat.data.agent

import cz.kuclab.hertzchat.network.agent.AgentContractException
import cz.kuclab.hertzchat.network.agent.AgentLimits
import cz.kuclab.hertzchat.network.agent.GerinAgentContract
import cz.kuclab.hertzchat.network.agent.isAgentMimeAllowed
import cz.kuclab.hertzchat.network.agent.isSupportedAgentDownloadMime
import cz.kuclab.hertzchat.network.agent.normalizeAgentMimeType
import cz.kuclab.hertzchat.network.agent.resolveAgentAttachmentMimeType
import java.io.File
import java.util.zip.ZipFile

/** Local defense-in-depth for uploads/downloads; not a full antivirus or PDF sanitizer. */
object AgentAttachmentValidator {
    private val officeMimes = setOf(
        "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
        "application/vnd.openxmlformats-officedocument.presentationml.presentation",
    )
    private val textMimes = setOf("text/plain", "text/markdown", "text/csv")
    private val pdfActiveContentPatterns = listOf(
        "/JavaScript", "/JS", "/OpenAction", "/AA", "/Launch", "/EmbeddedFile",
    ).map { token ->
        // PDF names end at a delimiter; do not reject benign names such as
        // /JSON merely because they start with the active /JS token.
        Regex(Regex.escape(token) + "(?![A-Za-z0-9])", RegexOption.IGNORE_CASE)
    }

    /** Upload validation keeps the bootstrap allowlist and chat-upload size cap. */
    fun validate(file: File, declaredMimeType: String, limits: AgentLimits): String {
        val mime = normalizeAgentMimeType(declaredMimeType)
        if (!isAgentMimeAllowed(mime, limits.allowedMimeTypes)) {
            throw AgentContractException("Attachment MIME is not allowed")
        }
        validateContent(file, mime, limits.maxFileBytes)
        return mime
    }

    /** Incoming agent files use the live 50 MiB download policy, not upload limits. */
    fun validateDownload(
        file: File,
        declaredMimeType: String,
        fileName: String,
        maxBytes: Long = GerinAgentContract.MAX_ATTACHMENT_DOWNLOAD_BYTES,
    ): String {
        val mime = resolveAgentAttachmentMimeType(fileName, declaredMimeType)
        if (!isSupportedAgentDownloadMime(mime)) {
            throw AgentContractException("Attachment MIME is not allowed")
        }
        validateContent(file, mime, maxBytes)
        return mime
    }

    private fun validateContent(file: File, mime: String, maxBytes: Long) {
        if (!file.isFile || file.length() <= 0L) throw AgentContractException("Attachment is empty")
        if (maxBytes <= 0L || file.length() > maxBytes) throw AgentContractException("Attachment is too large")
        val header = file.inputStream().use { input ->
            val bytes = ByteArray(32)
            val count = input.read(bytes)
            if (count <= 0) ByteArray(0) else bytes.copyOf(count)
        }
        val validHeader = when (mime) {
            "image/jpeg" -> header.startsWith(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte()))
            "image/png" -> header.startsWith(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A))
            "image/gif" -> header.startsWith("GIF87a".toByteArray()) || header.startsWith("GIF89a".toByteArray())
            "image/webp" -> header.size >= 12 && header.copyOfRange(0, 4).contentEquals("RIFF".toByteArray()) &&
                header.copyOfRange(8, 12).contentEquals("WEBP".toByteArray())
            "video/mp4", "video/quicktime", "video/x-m4v" -> header.size >= 12 &&
                header.copyOfRange(4, 8).contentEquals("ftyp".toByteArray())
            "video/webm" -> header.startsWith(
                byteArrayOf(0x1A, 0x45, 0xDF.toByte(), 0xA3.toByte()),
            )
            "audio/mpeg" -> header.startsWith("ID3".toByteArray()) ||
                (header.size >= 2 && header[0] == 0xFF.toByte() && (header[1].toInt() and 0xE0) == 0xE0)
            "audio/mp4", "audio/x-m4a" -> header.size >= 12 &&
                header.copyOfRange(4, 8).contentEquals("ftyp".toByteArray())
            "audio/aac" -> header.size >= 2 && header[0] == 0xFF.toByte() && (header[1].toInt() and 0xF0) == 0xF0
            "audio/ogg", "audio/opus" -> header.startsWith("OggS".toByteArray())
            "audio/wav", "audio/x-wav" -> header.size >= 12 &&
                header.copyOfRange(0, 4).contentEquals("RIFF".toByteArray()) &&
                header.copyOfRange(8, 12).contentEquals("WAVE".toByteArray())
            "audio/flac" -> header.startsWith("fLaC".toByteArray())
            "application/pdf" -> header.startsWith("%PDF-".toByteArray()) && !pdfHasActiveContent(file)
            in officeMimes -> validOfficeFile(file, mime)
            in textMimes -> !textHasActiveContent(file)
            else -> false
        }
        if (!validHeader) throw AgentContractException("Attachment content does not match its MIME type")
    }

    fun safeDisplayName(value: String?): String {
        val clean = value.orEmpty()
            .replace('\\', '/')
            .substringAfterLast('/')
            .replace(Regex("[\\p{Cntrl}\\r\\n\\t]"), "_")
            .trim()
            .take(160)
        return clean.ifBlank { "attachment" }
    }

    private fun validOfficeFile(file: File, mime: String): Boolean = runCatching {
        ZipFile(file).use { zip ->
            val names = zip.entries().toList().map { it.name }
            if ("[Content_Types].xml" !in names) return@runCatching false
            val expected = when (mime) {
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document" -> "word/"
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet" -> "xl/"
                else -> "ppt/"
            }
            if (names.none { it.startsWith(expected) }) return@runCatching false
            // Reject macro/active-X/embedded-object payloads until Durry's deep
            // active-content scanner is available. Ordinary inert Office files pass.
            names.none { name ->
                val lower = name.lowercase()
                "vbaproject" in lower || "activex/" in lower || "embeddings/" in lower || "macros/" in lower
            }
        }
    }.getOrDefault(false)

    private fun pdfHasActiveContent(file: File): Boolean {
        // Bounded scan: PDFs are downloaded as inert files and never rendered in WebView.
        val bytes = file.inputStream().use { input ->
            val out = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(16 * 1024)
            var total = 0
            while (total < 2 * 1024 * 1024) {
                val read = input.read(buffer, 0, minOf(buffer.size, 2 * 1024 * 1024 - total))
                if (read < 0) break
                out.write(buffer, 0, read)
                total += read
            }
            out.toByteArray()
        }
        val text = String(bytes, Charsets.ISO_8859_1)
        return pdfActiveContentPatterns.any { it.containsMatchIn(text) }
    }

    private fun textHasActiveContent(file: File): Boolean {
        val bytes = file.inputStream().use { input ->
            val out = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(16 * 1024)
            var total = 0
            while (total < 256 * 1024) {
                val read = input.read(buffer, 0, minOf(buffer.size, 256 * 1024 - total))
                if (read < 0) break
                out.write(buffer, 0, read)
                total += read
            }
            out.toByteArray()
        }
        val unicodeCharset = when {
            bytes.startsWith(byteArrayOf(0xFF.toByte(), 0xFE.toByte())) -> Charsets.UTF_16LE
            bytes.startsWith(byteArrayOf(0xFE.toByte(), 0xFF.toByte())) -> Charsets.UTF_16BE
            else -> null
        }
        if (unicodeCharset == null && bytes.any { it == 0.toByte() }) return true
        if (unicodeCharset != null && (bytes.size - 2) % 2 != 0) return true
        val text = String(bytes, unicodeCharset ?: Charsets.UTF_8)
        if (text.any { it.isISOControl() && it != '\t' && it != '\n' && it != '\r' }) return true
        return text.contains("<script", ignoreCase = true) || text.contains("<html", ignoreCase = true)
    }

    private fun ByteArray.startsWith(prefix: ByteArray): Boolean =
        size >= prefix.size && copyOfRange(0, prefix.size).contentEquals(prefix)
}
