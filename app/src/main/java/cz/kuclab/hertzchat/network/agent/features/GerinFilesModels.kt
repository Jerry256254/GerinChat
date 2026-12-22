package cz.kuclab.hertzchat.network.agent.features

import cz.kuclab.hertzchat.network.agent.GerinAgentContract
import java.io.File

/** Live contract constants for the tenant Files section (channel-v1 /files). */
object GerinFilesContract {
    /** Base path of the Files endpoints under the channel-v1 contract base. */
    const val FILES_PATH = GerinAgentContract.CHANNEL_BASE_PATH + "/files"

    const val DEFAULT_LIMIT = 50
    const val MAX_LIMIT = 100

    /** Local safety cap mirroring the server-side 50MB per-file maximum. */
    const val MAX_FILE_BYTES = 50L * 1024L * 1024L

    /** Stable error codes of the Files contract (server-authoritative). */
    val ERROR_CODES = setOf(
        "E_INVALID_FILE",
        "E_UNSUPPORTED_MEDIA",
        "E_FILE_TOO_LARGE",
        "E_STORAGE_FULL",
        "E_SUBSCRIPTION",
        "E_FILE_NOT_FOUND",
        "E_UNAVAILABLE",
    )

    /** Scope required before list/meta/download. */
    const val SCOPE_READ = "gerin.agent.read"

    /** Scope required before upload/delete. */
    const val SCOPE_WRITE = "gerin.agent.write"

    /** Local stable UI code when the paired session lacks the required scope. */
    const val ERROR_SCOPE_DENIED = "E_SCOPE_DENIED"

    /**
     * Local pre-transport codes. E_INVALID_FILE/E_FILE_TOO_LARGE intentionally
     * match the server codes so the UI shows one message for both origins.
     */
    val LOCAL_ERROR_CODES = setOf("E_INVALID_FILE", "E_FILE_TOO_LARGE", ERROR_SCOPE_DENIED)
}

/** One tenant file as returned by list/meta/upload. [checksum] is lowercase sha256 hex when present. */
data class AgentFileMeta(
    val id: String,
    val filename: String,
    val mime: String,
    val sizeBytes: Long,
    val checksum: String? = null,
    val createdAtEpochMs: Long,
)

/** One GET /files page, including the tenant quota counters. */
data class AgentFilePage(
    val files: List<AgentFileMeta>,
    val total: Int,
    val limit: Int,
    val offset: Int,
    val hasMore: Boolean,
    val usedBytes: Long,
    val quotaBytes: Long,
)

/** A downloaded binary in private app storage plus its server metadata. */
data class AgentFileDownload(
    val file: File,
    val meta: AgentFileMeta,
)

/**
 * Path-safe file ID rule. IDs travel in the URL path (never the query), so
 * anything outside this token alphabet is rejected before any network call.
 */
fun isValidAgentFileId(value: String): Boolean =
    value.matches(Regex("[A-Za-z0-9._-]{1,128}")) && value != "." && value != ".."

/**
 * Local pre-transport rejection carrying a stable Files UI code
 * (E_INVALID_FILE for empty uploads, E_FILE_TOO_LARGE for the 50MB cap).
 */
class GerinFilesLocalException(val code: String, message: String) : Exception(message)

/** Local scope-guard failure: the paired session lacks the required read/write scope. */
class GerinFilesScopeException(val requiredScope: String) :
    Exception("Missing required scope: $requiredScope")
