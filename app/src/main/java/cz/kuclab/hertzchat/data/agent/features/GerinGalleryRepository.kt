package cz.kuclab.hertzchat.data.agent.features

import cz.kuclab.hertzchat.network.agent.features.AgentGallerySpace
import cz.kuclab.hertzchat.network.agent.features.GerinGalleryApi
import cz.kuclab.hertzchat.network.agent.features.GerinSpacesGalleryContract
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Immutable gallery pagination snapshot exposed to the native UI. */
data class GerinGalleryPagination(
    val total: Int = 0,
    val limit: Int = GerinSpacesGalleryContract.GALLERY_DEFAULT_LIMIT,
    val offset: Int = 0,
    val hasMore: Boolean = false,
)

/**
 * Native Gallery backend (v0.46.18). The gallery endpoint is PUBLIC: requests
 * never carry an Authorization header and need no scope, so this repository
 * deliberately has no agent-session dependency.
 *
 * Contract fallback: any error collapses the state to {total:0,spaces:[]} so
 * the UI always has a renderable page. There is no detail or write endpoint.
 */
@Singleton
class GerinGalleryRepository internal constructor(
    private val api: GerinGalleryApi,
) {
    @Inject
    constructor() : this(GerinGalleryApi.production())

    private val mutex = Mutex()

    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    private val _spaces = MutableStateFlow<List<AgentGallerySpace>>(emptyList())
    val spaces: StateFlow<List<AgentGallerySpace>> = _spaces.asStateFlow()

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private val _errorCode = MutableStateFlow<String?>(null)
    val errorCode: StateFlow<String?> = _errorCode.asStateFlow()

    private val _pagination = MutableStateFlow(GerinGalleryPagination())
    val pagination: StateFlow<GerinGalleryPagination> = _pagination.asStateFlow()

    /** Sets the search query without loading; call [load] to apply it. */
    suspend fun setQuery(value: String) = mutex.withLock {
        _query.value = value.trim()
    }

    /** Convenience for the UI: set the query and reload the first page. */
    suspend fun search(value: String) {
        setQuery(value)
        load()
    }

    /** Loads the first page for the current query (default limit 60). */
    suspend fun load() = mutex.withLock {
        _busy.value = _spaces.value.isEmpty()
        _errorCode.value = null
        try {
            val page = api.gallery(
                q = _query.value.takeIf { it.isNotEmpty() },
                limit = GerinSpacesGalleryContract.GALLERY_DEFAULT_LIMIT,
                offset = 0,
            )
            _spaces.value = page.spaces
            _pagination.value = GerinGalleryPagination(
                total = page.total,
                limit = page.limit,
                offset = page.offset,
                hasMore = page.hasMore,
            )
        } catch (error: Throwable) {
            if (error is CancellationException) throw error
            applyFallback(error)
        } finally {
            _busy.value = false
        }
    }

    /** Appends the next page while the derived hasMore holds. */
    suspend fun loadMore() = mutex.withLock {
        val current = _pagination.value
        if (!current.hasMore) return@withLock
        _busy.value = true
        _errorCode.value = null
        try {
            val page = api.gallery(
                q = _query.value.takeIf { it.isNotEmpty() },
                limit = current.limit,
                offset = current.offset + current.limit,
            )
            val hasMore = page.hasMore && page.spaces.isNotEmpty()
            _spaces.value = (_spaces.value + page.spaces).distinctBy { it.id }
            _pagination.value = GerinGalleryPagination(
                total = page.total,
                limit = page.limit,
                offset = page.offset,
                hasMore = hasMore,
            )
        } catch (error: Throwable) {
            if (error is CancellationException) throw error
            applyFallback(error)
        } finally {
            _busy.value = false
        }
    }

    /** Clears query, list and pagination; no network call is made. */
    suspend fun reset() = mutex.withLock {
        _query.value = ""
        _spaces.value = emptyList()
        _busy.value = false
        _errorCode.value = null
        _pagination.value = GerinGalleryPagination()
    }

    /** Public gallery contract: errors fall back to {total:0,spaces:[]}. */
    private fun applyFallback(error: Throwable) {
        _spaces.value = emptyList()
        _pagination.value = GerinGalleryPagination(
            total = 0,
            limit = GerinSpacesGalleryContract.GALLERY_DEFAULT_LIMIT,
            offset = 0,
            hasMore = false,
        )
        _errorCode.value = error.featureErrorCode()
    }
}
