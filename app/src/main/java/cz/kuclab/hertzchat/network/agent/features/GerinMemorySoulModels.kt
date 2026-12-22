package cz.kuclab.hertzchat.network.agent.features

/** Channel-v1 memory/soul contract values shared by the client, repository and tests. */
object GerinMemorySoulContract {
    const val MEMORY_PATH = "/memory"
    const val SOUL_PATH = "/soul"

    // Local safety limits, mirroring the live channel-v1 contract.
    const val MAX_ENTRIES = 500
    const val MAX_ENTRY_CHARS = 2000
    const val MAX_DOCUMENT_CHARS = 64000

    const val READ_SCOPE = "gerin.agent.read"
    const val WRITE_SCOPE = "gerin.agent.write"

    // Server error codes (channel-v1).
    const val E_INVALID_REQUEST = "E_INVALID_REQUEST"
    const val E_VERSION_CONFLICT = "E_VERSION_CONFLICT"
    const val E_MEMORY_FULL = "E_MEMORY_FULL"
    const val E_AGENT_PREPARING = "E_AGENT_PREPARING"
    const val E_UNAVAILABLE = "E_UNAVAILABLE"

    // Client-side codes; the server never sends these.
    const val E_SCOPE_MISSING = "E_SCOPE_MISSING"
    const val E_INVALID_RESPONSE = "E_INVALID_RESPONSE"
    const val E_UNKNOWN = "E_UNKNOWN"
}

/** GET/PUT /memory document. [version] is the server's sha256 optimistic-concurrency token. */
data class AgentMemoryDocument(
    val entries: List<String>,
    val version: String,
    val ready: Boolean,
)

/** GET /soul document. Soul is read-only; no write counterpart exists anywhere in this feature. */
data class AgentSoulDocument(
    val text: String,
    val version: String,
    val ready: Boolean,
)

/** True when [value] looks like a sha256 hex digest, the channel-v1 document version format. */
fun isValidMemorySoulVersion(value: String): Boolean =
    value.length == 64 && value.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }

/**
 * Local memory rules. Sanitize first, then enforce the channel-v1 limits before any
 * network call so invalid documents never reach the transport.
 */
object GerinMemoryRules {
    /** Trims every entry and drops the ones left blank. */
    fun sanitize(entries: List<String>): List<String> =
        entries.map { it.trim() }.filter { it.isNotEmpty() }

    /**
     * Returns the error code for an already-sanitized list, or null when it may be sent.
     * Count and total size map to E_MEMORY_FULL and an over-long entry to E_INVALID_REQUEST,
     * mirroring the server codes so the UI handles local and remote failures uniformly.
     */
    fun validationError(sanitizedEntries: List<String>): String? = when {
        sanitizedEntries.size > GerinMemorySoulContract.MAX_ENTRIES ->
            GerinMemorySoulContract.E_MEMORY_FULL
        sanitizedEntries.any { it.length > GerinMemorySoulContract.MAX_ENTRY_CHARS } ->
            GerinMemorySoulContract.E_INVALID_REQUEST
        sanitizedEntries.sumOf { it.length } > GerinMemorySoulContract.MAX_DOCUMENT_CHARS ->
            GerinMemorySoulContract.E_MEMORY_FULL
        else -> null
    }
}
