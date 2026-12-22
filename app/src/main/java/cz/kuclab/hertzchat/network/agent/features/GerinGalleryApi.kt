package cz.kuclab.hertzchat.network.agent.features

import cz.kuclab.hertzchat.network.agent.AgentContractException
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * PUBLIC gallery client for GET /app/api/agent/channel/v1/gallery on
 * https://heygerin.com.
 *
 * This endpoint is anonymous: requests never carry an Authorization header
 * and need no scope. There is no detail or write endpoint. Callers fall back
 * to {total:0,spaces:[]} on errors; this client stays strict so the fallback
 * decision stays with the repository.
 */
class GerinGalleryApi internal constructor(
    baseUrl: String,
    private val client: OkHttpClient,
) {
    private val baseUrl = baseUrl.trimEnd('/')

    init {
        require(this.baseUrl.startsWith("https://")) { "Gallery API requires HTTPS" }
    }

    companion object {
        fun production(): GerinGalleryApi =
            GerinGalleryApi(GerinSpacesGalleryContract.BASE_URL, defaultFeatureHttpClient())
    }

    /**
     * GET /gallery?q=&limit=&offset= -> 200 {total,spaces,limit,offset}.
     * Never adds Authorization: the gallery is public and scope-free.
     */
    suspend fun gallery(
        q: String? = null,
        limit: Int = GerinSpacesGalleryContract.GALLERY_DEFAULT_LIMIT,
        offset: Int = 0,
    ): AgentGalleryPage {
        require(limit in 1..GerinSpacesGalleryContract.GALLERY_MAX_LIMIT) { "Invalid limit" }
        require(offset >= 0) { "Invalid offset" }
        val urlBuilder = baseUrl.toHttpUrl()
            .newBuilder()
            .addPathSegments(GerinSpacesGalleryContract.GALLERY_PATH.removePrefix("/"))
            .addQueryParameter("limit", limit.toString())
            .addQueryParameter("offset", offset.toString())
        val cleanQuery = q?.trim()?.takeIf { it.isNotEmpty() }
        if (cleanQuery != null) urlBuilder.addQueryParameter("q", cleanQuery)
        // Deliberately no Authorization header and no credentials of any kind.
        val request = Request.Builder()
            .url(urlBuilder.build())
            .header("Accept", "application/json")
            .header("Cache-Control", "no-store")
            .get()
            .build()
        val response = executeFeatureJson(client, request)
        if (response.code != 200) throw AgentContractException("Gallery expected HTTP 200")
        return GerinSpacesGalleryJson.parseGalleryPage(response.body)
    }
}
