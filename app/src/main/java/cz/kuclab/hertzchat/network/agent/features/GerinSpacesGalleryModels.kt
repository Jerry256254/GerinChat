package cz.kuclab.hertzchat.network.agent.features

import cz.kuclab.hertzchat.network.agent.GerinAgentContract
import java.net.URI

/**
 * Live contract for the native Spaces + Gallery features (v0.46.18).
 * Base: [GerinAgentContract.CHANNEL_BASE_PATH] on https://heygerin.com.
 *
 * Spaces are authenticated channel-v1 resources (read/write scopes), always
 * public, at most [MAX_SPACES_PER_ACCOUNT] per account and server-moderated.
 * Gallery is a PUBLIC anonymous endpoint: no Authorization, no scope.
 */
object GerinSpacesGalleryContract {
    const val BASE_URL = GerinAgentContract.BASE_URL
    const val CHANNEL_BASE_PATH = GerinAgentContract.CHANNEL_BASE_PATH
    const val SPACES_PATH = "$CHANNEL_BASE_PATH/spaces"
    const val GALLERY_PATH = "$CHANNEL_BASE_PATH/gallery"

    const val SPACES_DEFAULT_LIMIT = 50
    const val SPACES_MAX_LIMIT = 100
    const val GALLERY_DEFAULT_LIMIT = 60
    const val GALLERY_MAX_LIMIT = 100
    const val MAX_SPACES_PER_ACCOUNT = 20

    const val SCOPE_READ = "gerin.agent.read"
    const val SCOPE_WRITE = "gerin.agent.write"

    const val ERROR_INVALID_REQUEST = "E_INVALID_REQUEST"
    const val ERROR_SPACE_REJECTED = "E_SPACE_REJECTED"
    const val ERROR_NOT_FOUND = "E_NOT_FOUND"
    const val ERROR_FORBIDDEN_SCOPE = "E_FORBIDDEN_SCOPE"
    val SPACE_ERROR_CODES = setOf(
        ERROR_INVALID_REQUEST,
        ERROR_SPACE_REJECTED,
        ERROR_NOT_FOUND,
        ERROR_FORBIDDEN_SCOPE,
    )
}

/** One moderated public space as returned by the spaces endpoints. */
data class AgentSpace(
    val id: String,
    val name: String,
    val isPublic: Boolean,
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long,
    val url: String?,
    val title: String?,
    val description: String?,
    val imageUrl: String?,
)

data class AgentSpacePage(
    val spaces: List<AgentSpace>,
    val total: Int,
    val limit: Int,
    val offset: Int,
    val hasMore: Boolean,
)

/** One public gallery entry. Gallery has no detail or write endpoint. */
data class AgentGallerySpace(
    val id: String,
    val name: String,
    val title: String?,
    val description: String?,
    val imageUrl: String?,
    val url: String?,
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long,
)

data class AgentGalleryPage(
    val total: Int,
    val spaces: List<AgentGallerySpace>,
    val limit: Int,
    val offset: Int,
) {
    /** Gallery responses carry no hasMore flag; derive it from total. */
    val hasMore: Boolean
        get() = offset + spaces.size < total
}

/** Local scope guard: the server answers E_FORBIDDEN_SCOPE, we never send a doomed request. */
class AgentScopeException(val requiredScope: String) :
    Exception("Missing required scope: $requiredScope")

private val SPACE_ID_REGEX = Regex("[A-Za-z0-9._-]{1,128}")

/** Space ids travel in URL paths; anything outside this set is rejected before the transport. */
fun isValidAgentSpaceId(value: String): Boolean =
    SPACE_ID_REGEX.matches(value) && value != "." && value != ".."

/**
 * Only HTTPS URLs on heygerin.com (or its subdomains) may be surfaced to the
 * native UI. No WebView is ever opened; this guard keeps rendered links and
 * images on the first-party origin and rejects userinfo/port/lookalike tricks.
 */
fun isValidHeygerinPublicUrl(value: String): Boolean {
    if (value.isBlank() || value.length > 2048) return false
    val uri = runCatching { URI(value) }.getOrNull() ?: return false
    if (uri.scheme?.lowercase() != "https") return false
    if (uri.rawUserInfo != null) return false
    val host = uri.host?.lowercase() ?: return false
    if (host != "heygerin.com" && !host.endsWith(".heygerin.com")) return false
    if (uri.port != -1 && uri.port != 443) return false
    return true
}

private val SPACE_ACTION_PATH = Regex("^/app/spaces/([A-Za-z0-9._-]{1,128})/?$")

/** Only the frozen public Space root may leave the app through an external Intent. */
fun heygerinSpaceActionUrlOrNull(value: String?): String? {
    if (value == null || !isValidHeygerinPublicUrl(value)) return null
    val uri = runCatching { URI(value) }.getOrNull() ?: return null
    if (uri.rawQuery != null || uri.rawFragment != null) return null
    val match = SPACE_ACTION_PATH.matchEntire(uri.rawPath.orEmpty()) ?: return null
    if (!isValidAgentSpaceId(match.groupValues[1])) return null
    return value
}
