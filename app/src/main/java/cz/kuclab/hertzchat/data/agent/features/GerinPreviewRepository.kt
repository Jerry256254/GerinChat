package cz.kuclab.hertzchat.data.agent.features

import cz.kuclab.hertzchat.data.agent.GerinAgentRepository
import cz.kuclab.hertzchat.data.agent.NotPairedException
import cz.kuclab.hertzchat.network.agent.AgentApiException
import cz.kuclab.hertzchat.network.agent.AgentContractException
import cz.kuclab.hertzchat.network.agent.AgentSession
import cz.kuclab.hertzchat.network.agent.features.AgentFilePreviewMeta
import cz.kuclab.hertzchat.network.agent.features.AgentScopeException
import cz.kuclab.hertzchat.network.agent.features.GerinPreviewApi
import cz.kuclab.hertzchat.network.agent.features.GerinPreviewContract
import cz.kuclab.hertzchat.network.agent.features.GerinPreviewLocalException
import cz.kuclab.hertzchat.network.agent.features.isValidAgentFileId
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Backend for the native file preview viewer (Durry structured-content batch).
 *
 * Session handling is shared with chat through
 * [GerinAgentRepository.withFreshAgentSession] (same refresh lock), so token
 * refresh stays common while preview errors never mark the whole chat offline.
 * JVM tests substitute a fake [GerinFeatureSessionAccess] and a fake-transport
 * [GerinPreviewApi] through the internal constructor.
 *
 * Local guards run before any call: the file id must be path-safe, the read
 * scope (gerin.agent.read) must be present on the paired session, and page
 * numbers stay within 1..[GerinPreviewContract.MAX_PAGES]. The API additionally
 * validates metadata identity (the download path must be the same file's
 * canonical row), page-count consistency and the PNG magic; redirects are
 * never followed, so a Bearer token cannot leak to another origin.
 *
 * UI contract: call [meta] first, then [page] for each visible page; both
 * throw on failure - map errors with [previewErrorCode]. The original file is
 * opened by the parent through the existing Files download flow using
 * [AgentFilePreviewMeta.downloadPath]; this repository never fetches it.
 */
@Singleton
class GerinPreviewRepository internal constructor(
    private val sessions: GerinFeatureSessionAccess,
    private val api: GerinPreviewApi,
) {
    @Inject
    constructor(agentRepository: GerinAgentRepository) : this(
        sessions = agentRepository.asFeatureSessionAccess(),
        api = GerinPreviewApi.production(),
    )

    /** GET /files/<id>/preview metadata; throws on any failure. */
    suspend fun meta(fileId: String): AgentFilePreviewMeta {
        require(isValidAgentFileId(fileId)) { "Invalid file id" }
        return withReadScope { session -> api.meta(session.accessToken, fileId) }
    }

    /**
     * GET /files/<id>/preview?page=<n> PNG bytes; throws on any failure.
     * When [pageCount] is known (from [meta]), out-of-range pages are rejected
     * locally before any network call.
     */
    suspend fun page(fileId: String, page: Int, pageCount: Int? = null): ByteArray {
        require(isValidAgentFileId(fileId)) { "Invalid file id" }
        require(page in 1..GerinPreviewContract.MAX_PAGES) { "Invalid preview page" }
        if (pageCount != null) {
            require(pageCount in 1..GerinPreviewContract.MAX_PAGES) { "Invalid page count" }
            require(page <= pageCount) { "Preview page out of range" }
        }
        return withReadScope { session -> api.page(session.accessToken, fileId, page) }
    }

    private suspend fun <T> withReadScope(block: suspend (AgentSession) -> T): T =
        sessions.withFreshSession { session ->
            if (GerinPreviewContract.SCOPE_READ !in session.scopes) {
                throw AgentScopeException(GerinPreviewContract.SCOPE_READ)
            }
            block(session)
        }
}

/**
 * Maps any preview failure to the stable error code exposed to the UI.
 * Callers must rethrow [CancellationException] before calling this.
 */
fun previewErrorCode(error: Throwable): String = when (error) {
    is AgentApiException -> error.code
    is GerinPreviewLocalException -> error.code
    is AgentScopeException -> GerinPreviewContract.ERROR_SCOPE_DENIED
    is NotPairedException -> "NOT_PAIRED"
    is AgentContractException -> "PREVIEW_CONTRACT_ERROR"
    is IllegalArgumentException -> "PREVIEW_INVALID_REQUEST"
    else -> "PREVIEW_NETWORK_ERROR"
}
