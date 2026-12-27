package cz.kuclab.hertzchat.ui.file

import java.io.File
import java.util.zip.ZipFile

enum class FilePreviewKind { IMAGE, VIDEO, AUDIO, PDF, TEXT, OFFICE, OTHER }

private val ImageExt = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp")
private val VideoExt = setOf("mp4", "webm", "mov", "m4v", "mkv")
private val AudioExt = setOf("mp3", "m4a", "aac", "ogg", "wav", "flac", "opus")
private val TextExt = setOf(
    "txt", "md", "markdown", "json", "csv", "log", "xml", "yml", "yaml",
    "ini", "cfg", "conf", "srt", "vtt", "html", "htm", "css", "js", "kt", "py",
)
private val OfficeExt = setOf("docx", "xlsx", "pptx", "doc", "xls", "ppt", "odt", "ods", "odp")

fun filePreviewKind(mimeType: String?, name: String): FilePreviewKind {
    val mime = mimeType.orEmpty().substringBefore(';').trim().lowercase()
    val ext = name.substringAfterLast('.', "").lowercase()
    return when {
        mime.startsWith("image/") || ext in ImageExt -> FilePreviewKind.IMAGE
        mime.startsWith("video/") || ext in VideoExt -> FilePreviewKind.VIDEO
        mime.startsWith("audio/") || ext in AudioExt -> FilePreviewKind.AUDIO
        mime == "application/pdf" || ext == "pdf" -> FilePreviewKind.PDF
        mime.startsWith("text/") || mime == "application/json" || ext in TextExt -> FilePreviewKind.TEXT
        ext in OfficeExt || mime.contains("officedocument") || mime.contains("msword") ||
            mime.contains("ms-excel") || mime.contains("ms-powerpoint") -> FilePreviewKind.OFFICE
        else -> FilePreviewKind.OTHER
    }
}

fun filePreviewLabel(kind: FilePreviewKind): String = when (kind) {
    FilePreviewKind.IMAGE -> "IMG"
    FilePreviewKind.VIDEO -> "VID"
    FilePreviewKind.AUDIO -> "AUD"
    FilePreviewKind.PDF -> "PDF"
    FilePreviewKind.TEXT -> "TXT"
    FilePreviewKind.OFFICE -> "DOC"
    FilePreviewKind.OTHER -> "FILE"
}

/** Best-effort local text extract for Office Open XML packages. */
fun extractOfficePreviewText(file: File, name: String): String? {
    val ext = name.substringAfterLast('.', "").lowercase()
    if (ext !in setOf("docx", "xlsx", "pptx", "odt")) return null
    return runCatching {
        ZipFile(file).use { zip ->
            val entries = zip.entries().toList().map { it.name }
            val targets = when (ext) {
                "docx", "odt" -> entries.filter { it == "word/document.xml" || it == "content.xml" }
                "xlsx" -> entries.filter { it == "xl/sharedStrings.xml" }
                "pptx" -> entries.filter { it.startsWith("ppt/slides/slide") && it.endsWith(".xml") }.sorted()
                else -> emptyList()
            }
            val text = targets.joinToString("\n\n") { path ->
                zip.getInputStream(zip.getEntry(path)).bufferedReader().use { reader ->
                    val buf = CharArray(8_192)
                    val out = StringBuilder()
                    while (out.length < 48_000) {
                        val n = reader.read(buf)
                        if (n < 0) break
                        out.append(buf, 0, n)
                    }
                    out.toString()
                }
                    .replace(Regex("<[^>]+>"), " ")
                    .replace(Regex("\\s+"), " ")
                    .trim()
            }
            text.takeIf { it.isNotBlank() }?.take(32_000)
        }
    }.getOrNull()
}
