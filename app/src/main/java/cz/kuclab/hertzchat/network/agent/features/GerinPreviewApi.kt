package cz.kuclab.hertzchat.network.agent.features

import cz.kuclab.hertzchat.network.agent.AgentApiException
import cz.kuclab.hertzchat.network.agent.AgentContractException
import cz.kuclab.hertzchat.network.agent.GerinAgentContract
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okio.Buffer

private const val MAX_ERROR_BYTES = 64L * 1024L

/**
 * Tenant file preview API client (channel-v1 /files/<id>/preview).
 *
 * Bearer tokens are headers only; file IDs travel in the URL path and never in
 * the query - the only query parameter is the 1-based page number. Redirects
 * are never followed, so a token cannot leak to a different origin, and the
 * metadata download path is validated against the canonical file row instead
 * of being fetched blindly. Page bodies are capped and must carry the PNG
 * magic before they reach the decoder.
 */
class GerinPreviewApi internal constructor(
    baseUrl: String,
    private val client: OkHttpClient,
) {
    private val baseUrl = baseUrl.trimEnd('/')

    @Inject constructor() : this(GerinAgentContract.BASE_URL, defaultClient())

    init {
        require(this.baseUrl.startsWith("https://")) { "Preview API requires HTTPS" }
    }

    companion object {
        fun production(): GerinPreviewApi = GerinPreviewApi(GerinAgentContract.BASE_URL, defaultClient())

        private fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15L, TimeUnit.SECONDS)
            .readTimeout(60L, TimeUnit.SECONDS)
            .writeTimeout(60L, TimeUnit.SECONDS)
            .callTimeout(0L, TimeUnit.MILLISECONDS)
            // Preview responses are never redirects; following one could
            // forward a Bearer token to a different origin.
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
    }

    /** GET /files/<id>/preview - validated metadata for the exact [fileId]. */
    suspend fun meta(accessToken: String, fileId: String): AgentFilePreviewMeta {
        val path = GerinPreviewContract.previewPath(encodedFileId(fileId))
        val response = executeJson(authorized(path, accessToken))
        if (response.code != 200) throw AgentContractException("Preview meta expected HTTP 200")
        return GerinPreviewJson.parsePreviewMeta(response.body, fileId)
    }

    /**
     * GET /files/<id>/preview?page=<n> - one PNG page as bytes.
     *
     * The page number is validated locally (1..100), the body is capped at
     * [maxBytes] and must carry the PNG magic; anything else is a contract
     * violation. Server error codes (E_PREVIEW_*) propagate as
     * [AgentApiException].
     */
    suspend fun page(
        accessToken: String,
        fileId: String,
        page: Int,
        maxBytes: Long = GerinPreviewContract.MAX_PAGE_BYTES,
    ): ByteArray {
        require(page in 1..GerinPreviewContract.MAX_PAGES) { "Invalid preview page" }
        require(maxBytes > 0L) { "Invalid page cap" }
        val path = "${GerinPreviewContract.previewPath(encodedFileId(fileId))}?page=$page"
        return executeCall(authorized(path, accessToken)) { response ->
            if (!response.isSuccessful) throw response.error(MAX_ERROR_BYTES)
            if (response.code != 200) throw AgentContractException("Preview page expected HTTP 200")
            val contentType = response.header("Content-Type")
            if (contentType != null && !contentType.startsWith("image/png", ignoreCase = true)) {
                throw AgentContractException("Preview page is not a PNG")
            }
            val stated = response.header("Content-Length")?.toLongOrNull()
            if (stated != null && stated > maxBytes) {
                throw GerinPreviewLocalException(
                    GerinPreviewContract.ERROR_TOO_LARGE,
                    "Preview page exceeds the local limit",
                )
            }
            val body = response.body ?: throw AgentContractException("Empty preview response")
            val bytes = readBytesLimited(body.source(), maxBytes)
            if (!isPngBytes(bytes)) {
                throw AgentContractException("Preview page is not a PNG")
            }
            bytes
        }
    }

    private fun encodedFileId(fileId: String): String {
        require(isValidAgentFileId(fileId)) { "Invalid file id" }
        return URLEncoder.encode(fileId, StandardCharsets.UTF_8.name()).replace("+", "%20")
    }

    private fun authorized(path: String, token: String): Request = Request.Builder()
        .url(baseUrl + path)
        .header("Accept", "application/json, image/png")
        .header("Cache-Control", "no-store")
        .header("Authorization", "Bearer $token")
        .get()
        .build()

    private suspend fun executeJson(request: Request): FeatureJsonResponse =
        executeCall(request) { response ->
            val max = if (response.isSuccessful) {
                GerinPreviewContract.MAX_METADATA_BYTES
            } else {
                MAX_ERROR_BYTES
            }
            val body = readFeatureLimited(response.body?.source(), max)
            if (!response.isSuccessful) throw response.featureError(body)
            if (body.isBlank()) throw AgentContractException("Empty API response")
            FeatureJsonResponse(response.code, body)
        }

    /** Cancels the underlying socket when the calling coroutine is cancelled. */
    private suspend fun <T> executeCall(
        request: Request,
        block: (okhttp3.Response) -> T,
    ): T = withContext(Dispatchers.IO) {
        val call = client.newCall(request)
        val completion = currentCoroutineContext()[Job]?.invokeOnCompletion { call.cancel() }
        try {
            call.execute().use(block)
        } finally {
            completion?.dispose()
        }
    }

    private fun readBytesLimited(source: okio.Source?, maxBytes: Long): ByteArray {
        if (source == null) return ByteArray(0)
        val buffer = Buffer()
        var total = 0L
        while (total <= maxBytes) {
            val read = source.read(buffer, maxBytes + 1L - total)
            if (read < 0L) break
            total += read
        }
        if (total > maxBytes) {
            throw GerinPreviewLocalException(
                GerinPreviewContract.ERROR_TOO_LARGE,
                "Preview page exceeds the local limit",
            )
        }
        return buffer.readByteArray()
    }

    private fun okhttp3.Response.error(bodyBytes: Long): AgentApiException {
        val body = readFeatureLimited(body?.source(), bodyBytes)
        return featureError(body)
    }
}
