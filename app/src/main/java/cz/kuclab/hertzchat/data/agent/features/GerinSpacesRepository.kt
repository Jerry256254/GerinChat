package cz.kuclab.hertzchat.data.agent.features

import cz.kuclab.hertzchat.data.agent.GerinAgentRepository
import cz.kuclab.hertzchat.network.agent.AgentSession
import cz.kuclab.hertzchat.network.agent.features.AgentScopeException
import cz.kuclab.hertzchat.network.agent.features.AgentSpace
import cz.kuclab.hertzchat.network.agent.features.GerinSpacesApi
import cz.kuclab.hertzchat.network.agent.features.GerinSpacesGalleryContract
import cz.kuclab.hertzchat.network.agent.features.isValidAgentSpaceId
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Immutable pagination snapshot exposed to the native UI. */
data class GerinSpacesPagination(
    val total: Int = 0,
    val limit: Int = GerinSpacesGalleryContract.SPACES_DEFAULT_LIMIT,
    val offset: Int = 0,
    val hasMore: Boolean = false,
)

/**
 * Native Spaces backend (v0.46.18). Owns the immutable list/detail/busy/error/
 * pagination state for the UI and performs every network call through the
 * shared agent session: [GerinAgentRepository.withFreshAgentSession] keeps
 * token refresh locking common with chat.
 *
 * All spaces are public, server-moderated and limited to
 * [GerinSpacesGalleryContract.MAX_SPACES_PER_ACCOUNT] per account. Renaming
 * sends only {name} and never changes the HTML title. No WebView is opened
 * and no space-file upload/download exists in this batch.
 */
@Singleton
class GerinSpacesRepository internal constructor(
    private val sessions: GerinFeatureSessionAccess,
    private val api: GerinSpacesApi,
) {
    @Inject
    constructor(agentRepository: GerinAgentRepository) : this(
        sessions = agentRepository.asFeatureSessionAccess(),
        api = GerinSpacesApi.production(),
    )

    private val mutex = Mutex()

    private val _spaces = MutableStateFlow<List<AgentSpace>>(emptyList())
    val spaces: StateFlow<List<AgentSpace>> = _spaces.asStateFlow()

    private val _detail = MutableStateFlow<AgentSpace?>(null)
    val detail: StateFlow<AgentSpace?> = _detail.asStateFlow()

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private val _errorCode = MutableStateFlow<String?>(null)
    val errorCode: StateFlow<String?> = _errorCode.asStateFlow()

    private val _pagination = MutableStateFlow(GerinSpacesPagination())
    val pagination: StateFlow<GerinSpacesPagination> = _pagination.asStateFlow()

    /** Reloads the first page (offset 0) with the default limit. */
    suspend fun load() = mutex.withLock {
        _busy.value = _spaces.value.isEmpty()
        _errorCode.value = null
        try {
            val page = withReadScope { session ->
                api.listSpaces(
                    session.accessToken,
                    limit = GerinSpacesGalleryContract.SPACES_DEFAULT_LIMIT,
                    offset = 0,
                )
            }
            _spaces.value = page.spaces
            _pagination.value = GerinSpacesPagination(
                total = page.total,
                limit = page.limit,
                offset = page.offset,
                hasMore = page.hasMore,
            )
        } catch (error: Throwable) {
            if (error is CancellationException) throw error
            _errorCode.value = error.featureErrorCode()
        } finally {
            _busy.value = false
        }
    }

    /** Appends the next page when the server reported hasMore. */
    suspend fun loadMore() = mutex.withLock {
        val current = _pagination.value
        if (!current.hasMore) return@withLock
        _busy.value = true
        _errorCode.value = null
        try {
            val page = withReadScope { session ->
                api.listSpaces(
                    session.accessToken,
                    limit = current.limit,
                    offset = current.offset + current.limit,
                )
            }
            // An empty page can never advance pagination, whatever hasMore says.
            val hasMore = page.hasMore && page.spaces.isNotEmpty()
            _spaces.value = (_spaces.value + page.spaces).distinctBy { it.id }
            _pagination.value = GerinSpacesPagination(
                total = page.total,
                limit = page.limit,
                offset = page.offset,
                hasMore = hasMore,
            )
        } catch (error: Throwable) {
            if (error is CancellationException) throw error
            _errorCode.value = error.featureErrorCode()
        } finally {
            _busy.value = false
        }
    }

    /** Clears every piece of feature state; no network call is made. */
    suspend fun reset() = mutex.withLock {
        _spaces.value = emptyList()
        _detail.value = null
        _busy.value = false
        _errorCode.value = null
        _pagination.value = GerinSpacesPagination()
    }

    /** POST /spaces with an optional name; returns the created space or null on error. */
    suspend fun create(name: String? = null): AgentSpace? = mutex.withLock {
        _busy.value = true
        _errorCode.value = null
        try {
            val space = withWriteScope { session -> api.createSpace(session.accessToken, name) }
            _spaces.value = listOf(space) + _spaces.value.filterNot { it.id == space.id }
            _pagination.value = _pagination.value.let { it.copy(total = it.total + 1) }
            space
        } catch (error: Throwable) {
            if (error is CancellationException) throw error
            _errorCode.value = error.featureErrorCode()
            null
        } finally {
            _busy.value = false
        }
    }

    /**
     * PATCH /spaces/<id> with only {name}. The HTML title is not renamed here.
     * Returns the updated space or null on error.
     */
    suspend fun rename(spaceId: String, name: String): AgentSpace? {
        require(isValidAgentSpaceId(spaceId)) { "Invalid space id" }
        val cleanName = name.trim()
        require(cleanName.isNotEmpty()) { "Space name must not be blank" }
        return mutex.withLock {
            _busy.value = true
            _errorCode.value = null
            try {
                val space = withWriteScope { session ->
                    api.renameSpace(session.accessToken, spaceId, cleanName)
                }
                _spaces.value = _spaces.value.map { if (it.id == spaceId) space else it }
                if (_detail.value?.id == spaceId) _detail.value = space
                space
            } catch (error: Throwable) {
                if (error is CancellationException) throw error
                _errorCode.value = error.featureErrorCode()
                null
            } finally {
                _busy.value = false
            }
        }
    }

    /** DELETE /spaces/<id>; returns true when the server confirmed {deleted:true}. */
    suspend fun delete(spaceId: String): Boolean {
        require(isValidAgentSpaceId(spaceId)) { "Invalid space id" }
        return mutex.withLock {
            _busy.value = true
            _errorCode.value = null
            try {
                withWriteScope { session -> api.deleteSpace(session.accessToken, spaceId) }
                _spaces.value = _spaces.value.filterNot { it.id == spaceId }
                if (_detail.value?.id == spaceId) _detail.value = null
                _pagination.value = _pagination.value.let {
                    it.copy(total = (it.total - 1).coerceAtLeast(0))
                }
                true
            } catch (error: Throwable) {
                if (error is CancellationException) throw error
                _errorCode.value = error.featureErrorCode()
                false
            } finally {
                _busy.value = false
            }
        }
    }

    /** GET /spaces/<id>; stores the result in [detail] and returns it, or null on error. */
    suspend fun detail(spaceId: String): AgentSpace? {
        require(isValidAgentSpaceId(spaceId)) { "Invalid space id" }
        return mutex.withLock {
            _busy.value = true
            _errorCode.value = null
            try {
                val space = withReadScope { session -> api.getSpace(session.accessToken, spaceId) }
                _detail.value = space
                space
            } catch (error: Throwable) {
                if (error is CancellationException) throw error
                _errorCode.value = error.featureErrorCode()
                null
            } finally {
                _busy.value = false
            }
        }
    }

    private suspend fun <T> withReadScope(block: suspend (AgentSession) -> T): T =
        sessions.withFreshSession { session ->
            if (GerinSpacesGalleryContract.SCOPE_READ !in session.scopes) {
                throw AgentScopeException(GerinSpacesGalleryContract.SCOPE_READ)
            }
            block(session)
        }

    private suspend fun <T> withWriteScope(block: suspend (AgentSession) -> T): T =
        sessions.withFreshSession { session ->
            if (GerinSpacesGalleryContract.SCOPE_WRITE !in session.scopes) {
                throw AgentScopeException(GerinSpacesGalleryContract.SCOPE_WRITE)
            }
            block(session)
        }
}
