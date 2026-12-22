package cz.kuclab.hertzchat.network.agent.features

import cz.kuclab.hertzchat.network.agent.AgentContractException
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody

/**
 * Authenticated spaces client for the live contract on
 * https://heygerin.com/app/api/agent/channel/v1/spaces.
 *
 * Read endpoints need the gerin.agent.read scope, write endpoints the
 * gerin.agent.write scope; the caller passes a fresh access token from the
 * shared agent session. All spaces are public, moderated and limited to 20
 * per account. There is intentionally no space-file upload/download here.
 */
class GerinSpacesApi internal constructor(
    baseUrl: String,
    private val client: OkHttpClient,
) {
    private val baseUrl = baseUrl.trimEnd('/')

    init {
        require(this.baseUrl.startsWith("https://")) { "Spaces API requires HTTPS" }
    }

    companion object {
        fun production(): GerinSpacesApi =
            GerinSpacesApi(GerinSpacesGalleryContract.BASE_URL, defaultFeatureHttpClient())
    }

    /** GET /spaces?limit=&offset= -> 200 {spaces,total,limit,offset,hasMore}. */
    suspend fun listSpaces(
        accessToken: String,
        limit: Int = GerinSpacesGalleryContract.SPACES_DEFAULT_LIMIT,
        offset: Int = 0,
    ): AgentSpacePage {
        require(limit in 1..GerinSpacesGalleryContract.SPACES_MAX_LIMIT) { "Invalid limit" }
        require(offset >= 0) { "Invalid offset" }
        val url = spacesUrl()
            .newBuilder()
            .addQueryParameter("limit", limit.toString())
            .addQueryParameter("offset", offset.toString())
            .build()
        val response = executeFeatureJson(client, authorized(url, accessToken))
        if (response.code != 200) throw AgentContractException("List spaces expected HTTP 200")
        return GerinSpacesGalleryJson.parseSpacePage(response.body)
    }

    /** POST /spaces with optional JSON {name} -> 201 {space}. */
    suspend fun createSpace(accessToken: String, name: String? = null): AgentSpace {
        val cleanName = name?.trim()?.takeIf { it.isNotEmpty() }
        val fields = mutableMapOf<String, kotlinx.serialization.json.JsonElement>()
        if (cleanName != null) fields["name"] = JsonPrimitive(cleanName)
        val response = executeFeatureJson(
            client,
            authorized(
                spacesUrl(),
                accessToken,
                method = "POST",
                body = JsonObject(fields).toString().jsonRequestBody(),
            ),
        )
        if (response.code != 201) throw AgentContractException("Create space expected HTTP 201")
        return GerinSpacesGalleryJson.parseSpaceWrapper(response.body)
    }

    /** GET /spaces/<spaceId> -> 200 {space}. */
    suspend fun getSpace(accessToken: String, spaceId: String): AgentSpace {
        require(isValidAgentSpaceId(spaceId)) { "Invalid space id" }
        val response = executeFeatureJson(client, authorized(spaceUrl(spaceId), accessToken))
        if (response.code != 200) throw AgentContractException("Space detail expected HTTP 200")
        return GerinSpacesGalleryJson.parseSpaceWrapper(response.body)
    }

    /**
     * PATCH /spaces/<spaceId> with a body of only {name} -> 200 {space}.
     * Renaming never changes the HTML title; no other field is ever sent.
     */
    suspend fun renameSpace(accessToken: String, spaceId: String, name: String): AgentSpace {
        require(isValidAgentSpaceId(spaceId)) { "Invalid space id" }
        val cleanName = name.trim()
        require(cleanName.isNotEmpty()) { "Space name must not be blank" }
        val body = JsonObject(mapOf("name" to JsonPrimitive(cleanName))).toString()
        val response = executeFeatureJson(
            client,
            authorized(spaceUrl(spaceId), accessToken, method = "PATCH", body = body.jsonRequestBody()),
        )
        if (response.code != 200) throw AgentContractException("Rename space expected HTTP 200")
        return GerinSpacesGalleryJson.parseSpaceWrapper(response.body)
    }

    /** DELETE /spaces/<spaceId> -> 200 {deleted:true}. */
    suspend fun deleteSpace(accessToken: String, spaceId: String) {
        require(isValidAgentSpaceId(spaceId)) { "Invalid space id" }
        val response = executeFeatureJson(
            client,
            authorized(spaceUrl(spaceId), accessToken, method = "DELETE"),
        )
        if (response.code != 200) throw AgentContractException("Delete space expected HTTP 200")
        GerinSpacesGalleryJson.parseDeleteResponse(response.body)
    }

    private fun spacesUrl(): HttpUrl = baseUrl.toHttpUrl()
        .newBuilder()
        .addPathSegments(GerinSpacesGalleryContract.SPACES_PATH.removePrefix("/"))
        .build()

    private fun spaceUrl(spaceId: String): HttpUrl = spacesUrl()
        .newBuilder()
        .addPathSegment(spaceId)
        .build()

    private fun authorized(
        url: HttpUrl,
        accessToken: String,
        method: String = "GET",
        body: RequestBody? = null,
    ): Request {
        val builder = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .header("Cache-Control", "no-store")
            .header("Authorization", "Bearer $accessToken")
        when (method) {
            "GET" -> builder.get()
            "POST" -> builder.post(body ?: "{}".jsonRequestBody())
            "PATCH" -> builder.patch(body ?: "{}".jsonRequestBody())
            "DELETE" -> builder.delete()
            else -> throw IllegalArgumentException("Unsupported method $method")
        }
        return builder.build()
    }
}
