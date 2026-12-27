package cz.kuclab.hertzchat.data.agent.features

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import cz.kuclab.hertzchat.data.agent.GerinAgentRepository
import cz.kuclab.hertzchat.network.agent.AgentContractException
import cz.kuclab.hertzchat.network.agent.AgentSession
import cz.kuclab.hertzchat.network.agent.features.AgentFileDownload
import cz.kuclab.hertzchat.network.agent.features.AgentFileMeta
import cz.kuclab.hertzchat.network.agent.features.AgentFilePage
import cz.kuclab.hertzchat.network.agent.features.GerinFilesApi
import cz.kuclab.hertzchat.network.agent.features.GerinFilesContract
import cz.kuclab.hertzchat.network.agent.features.GerinFilesLocalException
import cz.kuclab.hertzchat.network.agent.features.isValidAgentFileId
import cz.kuclab.hertzchat.network.agent.features.verifyFileChecksum
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Backend for the native tenant Files section (v0.46.18).
 *
 * Session handling is shared with chat through
 * [GerinAgentRepository.withFreshAgentSession] (same refresh lock), but files
 * errors only ever land in [errorCode] - they never mark the chat offline.
 *
 * The server owns ALLOWED_EXTENSIONS, subscription, the 4GB quota and SHA256
 * enforcement for this section; there is deliberately NO magic-byte or MIME
 * content scanning here (that remains only in chat /uploads). Local safety is
 * limited to the 50MB cap, path-safe file IDs, private app storage and
 * checksum verification of downloads. Chat attachment limits and the chat
 * magic validator are intentionally not used.
 *
 * Local guards run before any call: the read scope (gerin.agent.read) for
 * list/meta/download and the write scope (gerin.agent.write) for upload/delete,
 * checked against the paired session scopes. Empty uploads and the 50MB cap are
 * rejected locally with the stable UI codes E_INVALID_FILE / E_FILE_TOO_LARGE;
 * a missing scope maps to E_SCOPE_DENIED.
 *
 * UI contract:
 * - Observe [files], [usedBytes], [quotaBytes], [total], [hasMore], [busy] and
 *   [errorCode]; call [load] first, then [loadMore] while [hasMore] is true.
 * - [upload] takes a picked Android [Uri]; [download] returns the private
 *   [AgentFileDownload.file] plus its [AgentFileDownload.meta] so the UI can
 *   open/save it with the existing MediaStorage; [delete] removes by ID.
 * - [load]/[loadMore]/[reset] never throw (failures land in [errorCode]);
 *   [upload]/[download]/[delete] set [errorCode] and rethrow.
 */
@Singleton
class GerinFilesRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val agentRepository: GerinAgentRepository,
    private val api: GerinFilesApi,
) {
    private val operationLock = Mutex()
    private var nextOffset: Int = 0

    private val _files = MutableStateFlow<List<AgentFileMeta>>(emptyList())
    val files: StateFlow<List<AgentFileMeta>> = _files.asStateFlow()

    private val _usedBytes = MutableStateFlow(0L)
    val usedBytes: StateFlow<Long> = _usedBytes.asStateFlow()

    private val _quotaBytes = MutableStateFlow(0L)
    val quotaBytes: StateFlow<Long> = _quotaBytes.asStateFlow()

    private val _total = MutableStateFlow(0)
    val total: StateFlow<Int> = _total.asStateFlow()

    private val _hasMore = MutableStateFlow(false)
    val hasMore: StateFlow<Boolean> = _hasMore.asStateFlow()

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private val _errorCode = MutableStateFlow<String?>(null)
    val errorCode: StateFlow<String?> = _errorCode.asStateFlow()

    /** Loads the first page, replacing the visible list. Failures land in [errorCode]. */
    suspend fun load() {
        withContext(Dispatchers.IO) {
            operationLock.withLock {
                _busy.value = _files.value.isEmpty()
                _errorCode.value = null
                try {
                    val page = withSession(GerinFilesContract.SCOPE_READ) { session ->
                        api.list(session.accessToken, GerinFilesContract.DEFAULT_LIMIT, 0)
                    }
                    applyPageLocked(page, append = false)
                    nextOffset = page.offset + page.files.size
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Throwable) {
                    _errorCode.value = filesErrorCode(error)
                } finally {
                    _busy.value = false
                }
            }
        }
    }

    /** Loads the next page while [hasMore]; appends without duplicates. No-op while busy or exhausted. */
    suspend fun loadMore() {
        withContext(Dispatchers.IO) {
            operationLock.withLock {
                if (_busy.value || !_hasMore.value) return@withLock
                _busy.value = true
                _errorCode.value = null
                try {
                    val page = withSession(GerinFilesContract.SCOPE_READ) { session ->
                        api.list(session.accessToken, GerinFilesContract.DEFAULT_LIMIT, nextOffset)
                    }
                    applyPageLocked(page, append = true)
                    nextOffset = page.offset + page.files.size
                    // An empty page must never spin the pagination loop.
                    if (page.files.isEmpty()) _hasMore.value = false
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Throwable) {
                    _errorCode.value = filesErrorCode(error)
                } finally {
                    _busy.value = false
                }
            }
        }
    }

    /** Clears the visible list and quota counters; the server copy is untouched. */
    suspend fun reset() {
        withContext(Dispatchers.IO) {
            operationLock.withLock {
                _files.value = emptyList()
                _usedBytes.value = 0L
                _quotaBytes.value = 0L
                _total.value = 0
                _hasMore.value = false
                _busy.value = false
                _errorCode.value = null
                nextOffset = 0
            }
        }
    }

    /**
     * Uploads a picked [uri] as a tenant file. The content is first copied into
     * the private cache with the 50MB local cap; the resolver MIME falls back to
     * application/octet-stream and the display name is sanitized. The temporary
     * copy is deleted once the server accepted or rejected the upload.
     */
    suspend fun upload(uri: Uri): AgentFileMeta = withContext(Dispatchers.IO) {
        operationLock.withLock {
            _busy.value = true
            _errorCode.value = null
            try {
                val staged = stageUri(uri)
                val meta = try {
                    withSession(GerinFilesContract.SCOPE_WRITE) { session ->
                        api.upload(session.accessToken, staged.file, staged.mimeType, staged.displayName)
                    }
                } finally {
                    staged.file.delete()
                }
                _files.value = prependUniqueFiles(_files.value, meta)
                _total.value = _total.value + 1
                val quota = _quotaBytes.value
                _usedBytes.value = if (quota > 0L) {
                    (_usedBytes.value + meta.sizeBytes).coerceAtMost(quota)
                } else {
                    _usedBytes.value + meta.sizeBytes
                }
                meta
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                _errorCode.value = filesErrorCode(error)
                throw error
            } finally {
                _busy.value = false
            }
        }
    }

    /**
     * Downloads a tenant file into private app storage and returns it together
     * with fresh server metadata so the UI can open/save it via MediaStorage.
     * The ID is validated before any network call; the size cap, the metadata
     * size and the sha256 checksum (when present) are all verified, and any
     * mismatch deletes the local copy.
     */
    suspend fun download(fileId: String): AgentFileDownload = withContext(Dispatchers.IO) {
        require(isValidAgentFileId(fileId)) { "Invalid file id" }
        operationLock.withLock {
            _busy.value = true
            _errorCode.value = null
            try {
                withSession(GerinFilesContract.SCOPE_READ) { session ->
                    val meta = api.meta(session.accessToken, fileId)
                    if (meta.sizeBytes > GerinFilesContract.MAX_FILE_BYTES) {
                        throw GerinFilesLocalException("E_FILE_TOO_LARGE", "File exceeds the 50MB local limit")
                    }
                    val directory = File(context.filesDir, "agent_files").apply { mkdirs() }
                    val destination = File(directory, fileId)
                    val written = api.download(
                        session.accessToken,
                        fileId,
                        destination,
                        GerinFilesContract.MAX_FILE_BYTES,
                    )
                    if (written != meta.sizeBytes) {
                        destination.delete()
                        throw AgentContractException("Downloaded size does not match metadata")
                    }
                    if (meta.checksum != null && !verifyFileChecksum(destination, meta.checksum)) {
                        destination.delete()
                        throw AgentContractException("Downloaded checksum does not match metadata")
                    }
                    AgentFileDownload(destination, meta)
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                _errorCode.value = filesErrorCode(error)
                throw error
            } finally {
                _busy.value = false
            }
        }
    }

    /** Deletes a tenant file by ID and updates the visible list and counters. */
    suspend fun delete(fileId: String) {
        require(isValidAgentFileId(fileId)) { "Invalid file id" }
        withContext(Dispatchers.IO) {
            operationLock.withLock {
                _busy.value = true
                _errorCode.value = null
                try {
                    withSession(GerinFilesContract.SCOPE_WRITE) { session -> api.delete(session.accessToken, fileId) }
                    val removed = _files.value.firstOrNull { it.id == fileId }
                    _files.value = _files.value.filterNot { it.id == fileId }
                    if (removed != null) {
                        _total.value = (_total.value - 1).coerceAtLeast(0)
                        _usedBytes.value = (_usedBytes.value - removed.sizeBytes).coerceAtLeast(0)
                    }
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Throwable) {
                    _errorCode.value = filesErrorCode(error)
                    throw error
                } finally {
                    _busy.value = false
                }
            }
        }
    }

    private fun applyPageLocked(page: AgentFilePage, append: Boolean) {
        _files.value = if (append) appendUniqueFiles(_files.value, page.files) else page.files
        _total.value = page.total
        _usedBytes.value = page.usedBytes
        _quotaBytes.value = page.quotaBytes
        _hasMore.value = page.hasMore
    }

    /** Copies a picked Uri into the private cache; no chat MIME allowlist or magic bytes here. */
    private fun stageUri(uri: Uri): StagedFileUpload {
        val resolver = context.contentResolver
        val mimeType = resolver.getType(uri) ?: "application/octet-stream"
        val displayName = safeFileDisplayName(queryDisplayName(resolver, uri) ?: uri.lastPathSegment)
        val directory = File(context.cacheDir, "agent_files_upload").apply { mkdirs() }
        val file = File(directory, UUID.randomUUID().toString())
        try {
            resolver.openInputStream(uri)?.use { input ->
                copyStreamWithCap(input, file, GerinFilesContract.MAX_FILE_BYTES)
            } ?: throw AgentContractException("File could not be opened")
            if (file.length() == 0L) {
                throw GerinFilesLocalException("E_INVALID_FILE", "File is empty")
            }
        } catch (error: Throwable) {
            file.delete()
            throw error
        }
        return StagedFileUpload(
            file = file,
            mimeType = mimeType,
            displayName = displayName,
        )
    }

    private fun queryDisplayName(resolver: ContentResolver, uri: Uri): String? =
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }

    private suspend fun <T> withSession(requiredScope: String, block: suspend (AgentSession) -> T): T {
        if (!agentRepository.hasSession()) throw GerinFilesNotPairedException()
        return agentRepository.withFreshAgentSession { session ->
            requireFilesScope(session, requiredScope)
            block(session)
        }
    }
}
