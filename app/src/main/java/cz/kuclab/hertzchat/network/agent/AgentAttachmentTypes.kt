package cz.kuclab.hertzchat.network.agent

/** Native preview kind derived from both MIME and the documented filename fallback. */
enum class AgentAttachmentKind { IMAGE, VIDEO, FILE }

private val ExtensionMimes = mapOf(
    "jpg" to "image/jpeg",
    "jpeg" to "image/jpeg",
    "png" to "image/png",
    "webp" to "image/webp",
    "gif" to "image/gif",
    "mp4" to "video/mp4",
    "webm" to "video/webm",
    "mov" to "video/quicktime",
    "m4v" to "video/x-m4v",
    "pdf" to "application/pdf",
    "docx" to "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
    "xlsx" to "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
    "pptx" to "application/vnd.openxmlformats-officedocument.presentationml.presentation",
    "txt" to "text/plain",
    "md" to "text/markdown",
    "markdown" to "text/markdown",
    "csv" to "text/csv",
    "mp3" to "audio/mpeg",
    "m4a" to "audio/mp4",
    "aac" to "audio/aac",
    "ogg" to "audio/ogg",
    "wav" to "audio/wav",
    "flac" to "audio/flac",
    "opus" to "audio/opus",
)

private val VideoMimes = setOf("video/mp4", "video/webm", "video/quicktime", "video/x-m4v")
private val ImageMimes = setOf("image/jpeg", "image/png", "image/webp", "image/gif")
private val AudioMimes = setOf(
    "audio/mpeg", "audio/mp4", "audio/aac", "audio/ogg", "audio/wav", "audio/flac", "audio/opus",
    "audio/x-wav", "audio/x-m4a",
)

/** Agent send_file downloads may be 50 MiB; this is separate from the 20 MiB chat-upload cap. */
val SUPPORTED_AGENT_DOWNLOAD_MIMES: Set<String> =
    GerinAgentContract.DEFAULT_MIME_TYPES + VideoMimes + AudioMimes

fun normalizeAgentMimeType(value: String?): String =
    value.orEmpty().substringBefore(';').trim().lowercase().ifBlank { "application/octet-stream" }

/**
 * Durry documents application/octet-stream as the fallback for unknown server
 * extensions, including PPTX. Resolve only that fallback (or a blank MIME) from
 * a known filename extension; a conflicting explicit MIME never gets overridden.
 */
fun resolveAgentAttachmentMimeType(fileName: String?, declaredMimeType: String?): String {
    val declared = normalizeAgentMimeType(declaredMimeType)
    if (declared != "application/octet-stream") return declared
    val baseName = fileName.orEmpty().replace('\\', '/').substringAfterLast('/')
    val extension = baseName.substringAfterLast('.', "").lowercase()
    return ExtensionMimes[extension] ?: declared
}

fun isSupportedAgentDownloadMime(mimeType: String?): Boolean =
    normalizeAgentMimeType(mimeType) in SUPPORTED_AGENT_DOWNLOAD_MIMES

fun isAgentMimeAllowed(mimeType: String?, allowedMimeTypes: Set<String>): Boolean {
    val mime = normalizeAgentMimeType(mimeType)
    return allowedMimeTypes.any { normalizeAgentMimeType(it) == mime }
}

fun agentAttachmentKind(fileName: String?, declaredMimeType: String?): AgentAttachmentKind {
    return when (resolveAgentAttachmentMimeType(fileName, declaredMimeType)) {
        in ImageMimes -> AgentAttachmentKind.IMAGE
        in VideoMimes -> AgentAttachmentKind.VIDEO
        else -> AgentAttachmentKind.FILE
    }
}
