package cz.kuclab.hertzchat.data.agent.features

import cz.kuclab.hertzchat.data.agent.NotPairedException
import cz.kuclab.hertzchat.network.agent.AgentApiException
import cz.kuclab.hertzchat.network.agent.AgentContractException
import cz.kuclab.hertzchat.network.agent.AgentSession
import cz.kuclab.hertzchat.network.agent.features.AgentFileMeta
import cz.kuclab.hertzchat.network.agent.features.GerinFilesContract
import cz.kuclab.hertzchat.network.agent.features.GerinFilesLocalException
import cz.kuclab.hertzchat.network.agent.features.GerinFilesScopeException
import java.io.File
import java.io.InputStream

/** A picked Uri already copied into the private cache, ready for multipart upload. */
internal data class StagedFileUpload(
    val file: File,
    val mimeType: String,
    val displayName: String,
)

/** Raised when the Files section is used before the Gerin agent is paired. */
class GerinFilesNotPairedException : Exception("Gerin agent is not paired")

/**
 * Display-name sanitizer for the Files section. There is deliberately no MIME
 * allowlist or magic-byte validation here: the server enforces
 * ALLOWED_EXTENSIONS/subscription/quota for tenant files.
 */
internal fun safeFileDisplayName(value: String?): String {
    val clean = value.orEmpty()
        .replace('\\', '/')
        .substringAfterLast('/')
        .replace(Regex("[\\p{Cntrl}\\r\\n\\t]"), "_")
        .trim()
        .take(160)
    return clean.ifBlank { "file" }
}

/**
 * Copies [input] into [destination], failing with the stable E_FILE_TOO_LARGE
 * code when the stream exceeds [maxBytes]. The partial file is deleted on any
 * failure so oversized picks never linger.
 */
internal fun copyStreamWithCap(input: InputStream, destination: File, maxBytes: Long) {
    require(maxBytes > 0L) { "Invalid copy cap" }
    destination.parentFile?.mkdirs()
    var total = 0L
    try {
        destination.outputStream().use { output ->
            val buffer = ByteArray(16 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                total += read
                if (total > maxBytes) {
                    throw GerinFilesLocalException("E_FILE_TOO_LARGE", "File exceeds the 50MB local limit")
                }
                output.write(buffer, 0, read)
            }
        }
    } catch (error: Throwable) {
        destination.delete()
        throw error
    }
}

/** Appends page entries the UI does not have yet, keeping the existing order. */
internal fun appendUniqueFiles(
    existing: List<AgentFileMeta>,
    incoming: List<AgentFileMeta>,
): List<AgentFileMeta> {
    if (incoming.isEmpty()) return existing
    val known = existing.mapTo(HashSet()) { it.id }
    val fresh = incoming.filter { known.add(it.id) }
    return if (fresh.isEmpty()) existing else existing + fresh
}

/** Prepends a freshly uploaded file, deduplicated by id. */
internal fun prependUniqueFiles(existing: List<AgentFileMeta>, uploaded: AgentFileMeta): List<AgentFileMeta> =
    if (existing.any { it.id == uploaded.id }) existing else listOf(uploaded) + existing

/**
 * Local read/write scope guard, checked against the paired session scopes
 * before any Files call: [GerinFilesContract.SCOPE_READ] for list/meta/download,
 * [GerinFilesContract.SCOPE_WRITE] for upload/delete.
 */
internal fun requireFilesScope(session: AgentSession, requiredScope: String) {
    if (requiredScope !in session.scopes) throw GerinFilesScopeException(requiredScope)
}

/** Maps any failure to the stable errorCode exposed to the Files UI. */
internal fun filesErrorCode(error: Throwable): String = when (error) {
    is AgentApiException -> error.code
    is GerinFilesLocalException -> error.code
    is GerinFilesScopeException -> GerinFilesContract.ERROR_SCOPE_DENIED
    is GerinFilesNotPairedException -> "NOT_PAIRED"
    is NotPairedException -> "NOT_PAIRED"
    is AgentContractException -> "FILES_CONTRACT_ERROR"
    else -> "FILES_NETWORK_ERROR"
}
