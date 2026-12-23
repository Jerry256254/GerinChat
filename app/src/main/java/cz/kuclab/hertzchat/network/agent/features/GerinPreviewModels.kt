package cz.kuclab.hertzchat.network.agent.features

import cz.kuclab.hertzchat.network.agent.GerinAgentContract

/**
 * Live contract constants for the tenant file preview endpoints
 * (channel-v1 /files/<id>/preview, Durry structured-content batch).
 *
 * GET /files/<id>/preview returns metadata; GET /files/<id>/preview?page=N
 * returns one PNG page. Both require the read scope. The server renders
 * PDF/DOCX/XLSX/PPTX and legacy DOC/XLS/PPT, at most 100 pages.
 */
object GerinPreviewContract {
    /** Base path of the Files endpoints under the channel-v1 contract base. */
    const val FILES_PATH = GerinAgentContract.CHANNEL_BASE_PATH + "/files"

    /** Server-side maximum of rendered pages per file. */
    const val MAX_PAGES = 100

    /** Local safety cap for one downloaded PNG page (encoded bytes). */
    const val MAX_PAGE_BYTES = 16L * 1024L * 1024L

    /** Local cap for the preview metadata JSON document. */
    const val MAX_METADATA_BYTES = 256L * 1024L

    /** File types the server can render (PPTX MIME is fixed server-side). */
    val SUPPORTED_TYPES = setOf("pdf", "docx", "xlsx", "pptx", "doc", "xls", "ppt")

    /** Stable server error codes of the preview contract. */
    const val ERROR_TOO_LARGE = "E_PREVIEW_TOO_LARGE"
    const val ERROR_UNSUPPORTED = "E_PREVIEW_UNSUPPORTED"
    const val ERROR_FAILED = "E_PREVIEW_FAILED"
    const val ERROR_PAGE_NOT_FOUND = "E_PREVIEW_PAGE_NOT_FOUND"
    const val ERROR_FILE_NOT_FOUND = "E_FILE_NOT_FOUND"

    val ERROR_CODES = setOf(
        ERROR_TOO_LARGE,
        ERROR_UNSUPPORTED,
        ERROR_FAILED,
        ERROR_PAGE_NOT_FOUND,
        ERROR_FILE_NOT_FOUND,
    )

    /** Scope required before any preview call. */
    const val SCOPE_READ = "gerin.agent.read"

    /** Local stable UI code when the paired session lacks the read scope. */
    const val ERROR_SCOPE_DENIED = "E_SCOPE_DENIED"

    /** Local stable UI code when a PNG page cannot be decoded into a bitmap. */
    const val ERROR_DECODE = "E_PREVIEW_DECODE"

    /** Metadata URL path of one file's preview. */
    fun previewPath(fileId: String): String = "$FILES_PATH/$fileId/preview"

    /** The only download path the metadata may point at: the same file's canonical row. */
    fun canonicalDownloadPath(fileId: String): String = "$FILES_PATH/$fileId"
}

/** Validated preview metadata of one tenant file. */
data class AgentFilePreviewMeta(
    val fileId: String,
    val name: String,
    val type: String,
    val pageCount: Int,
    val pages: List<String>,
    /** Canonical channel-v1 path of the original file; never an arbitrary URL. */
    val downloadPath: String,
)

/** PNG magic bytes: 89 50 4E 47 0D 0A 1A 0A. */
private val PNG_MAGIC = byteArrayOf(
    0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
)

/** A page name must look like page-1.png .. page-100.png. */
private val PAGE_NAME_REGEX = Regex("page-([0-9]{1,3})\\.png")

/** Validates a preview page name and returns its 1-based page number, or null. */
fun previewPageNumber(pageName: String): Int? {
    val match = PAGE_NAME_REGEX.matchEntire(pageName) ?: return null
    val number = match.groupValues[1].toIntOrNull() ?: return null
    return number.takeIf { it in 1..GerinPreviewContract.MAX_PAGES }
}

/**
 * True when [bytes] carry the PNG magic and are long enough to hold at least
 * the IHDR chunk header. The decoder remains the final authority; this guard
 * only keeps non-PNG error pages out of the bitmap path.
 */
fun isPngBytes(bytes: ByteArray): Boolean {
    if (bytes.size < PNG_MAGIC.size + 8) return false
    for (index in PNG_MAGIC.indices) {
        if (bytes[index] != PNG_MAGIC[index]) return false
    }
    return true
}

/**
 * Local pre-transport rejection carrying a stable preview UI code
 * (mirrors the server codes so the UI shows one message for both origins).
 */
class GerinPreviewLocalException(val code: String, message: String) : Exception(message)
