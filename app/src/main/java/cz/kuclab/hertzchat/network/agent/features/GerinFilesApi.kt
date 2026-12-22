package cz.kuclab.hertzchat.network.agent.features

import cz.kuclab.hertzchat.network.agent.AgentApiException
import cz.kuclab.hertzchat.network.agent.AgentContractException
import cz.kuclab.hertzchat.network.agent.GerinAgentContract
import cz.kuclab.hertzchat.network.agent.GerinAgentJson
import java.io.File
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.UUID
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okio.Buffer

private const val MAX_JSON_BYTES = 8L * 1024L * 1024L
private const val MAX_ERROR_BYTES = 64L * 1024L

/**
 * Tenant Files API client (channel-v1 /files, v0.46.18).
 *
 * Bearer tokens are headers only; file IDs travel in the URL path and never in
 * the query - pagination (limit/offset) is the only query usage. There is no
 * magic-byte or MIME content scanning in this API; the server owns
 * ALLOWED_EXTENSIONS/subscription/quota/SHA256 enforcement for this section.
 */
class GerinFilesApi internal constructor(
    baseUrl: String,
    private val client: OkHttpClient,
) {
    private val baseUrl = baseUrl.trimEnd('/')

    @Inject constructor() : this(GerinAgentContract.BASE_URL, defaultClient())

    init {
        require(this.baseUrl.startsWith("https://")) { "Files API requires HTTPS" }
    }

    companion object {
        fun production(): GerinFilesApi = GerinFilesApi(GerinAgentContract.BASE_URL, defaultClient())

        private fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15L, TimeUnit.SECONDS)
            .readTimeout(60L, TimeUnit.SECONDS)
            .writeTimeout(120L, TimeUnit.SECONDS)
            .callTimeout(0L, TimeUnit.MILLISECONDS)
            // API redirects are not part of channel-v1. Following one could
            // forward a Bearer token or turn an endpoint error into a different origin.
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
    }

    /** GET /files?limit=&offset= - the only endpoint with query parameters (pagination). */
    suspend fun list(
        accessToken: String,
        limit: Int = GerinFilesContract.DEFAULT_LIMIT,
        offset: Int = 0,
    ): AgentFilePage {
        require(limit in 1..GerinFilesContract.MAX_LIMIT) { "Invalid list limit" }
        require(offset >= 0) { "Invalid list offset" }
        val path = "${GerinFilesContract.FILES_PATH}?limit=$limit&offset=$offset"
        val response = executeJson(authorized(path, accessToken))
        if (response.code != 200) throw AgentContractException("List files expected HTTP 200")
        return GerinFilesJson.parseList(response.body)
    }

    /**
     * POST /files with exactly one multipart field named "file"; expects HTTP 201.
     * Empty and >50MB files are rejected locally with the stable codes
     * E_INVALID_FILE / E_FILE_TOO_LARGE before any transport call.
     */
    suspend fun upload(
        accessToken: String,
        file: File,
        mimeType: String,
        displayName: String,
    ): AgentFileMeta {
        require(file.isFile) { "Upload file is missing" }
        require(displayName.isNotBlank() && displayName.none { it.isISOControl() }) { "Invalid display name" }
        if (file.length() == 0L) {
            throw GerinFilesLocalException("E_INVALID_FILE", "File is empty")
        }
        if (file.length() > GerinFilesContract.MAX_FILE_BYTES) {
            throw GerinFilesLocalException("E_FILE_TOO_LARGE", "File exceeds the 50MB local limit")
        }
        val mediaType = mimeType.toMediaTypeOrNull() ?: "application/octet-stream".toMediaType()
        val body = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart("file", displayName, file.asRequestBody(mediaType))
            .build()
        val response = executeJson(authorized(GerinFilesContract.FILES_PATH, accessToken, body))
        if (response.code != 201) throw AgentContractException("Upload expected HTTP 201")
        return GerinFilesJson.parseFileWrapper(response.body)
    }

    /** GET /files/<id>/meta. */
    suspend fun meta(accessToken: String, fileId: String): AgentFileMeta {
        val path = "${GerinFilesContract.FILES_PATH}/${encodedFileId(fileId)}/meta"
        val response = executeJson(authorized(path, accessToken))
        if (response.code != 200) throw AgentContractException("File meta expected HTTP 200")
        return GerinFilesJson.parseFileWrapper(response.body)
    }

    /**
     * GET /files/<id> binary download into [destination]; returns the bytes written.
     * Streams through a temporary file capped at [maxBytes]; partial downloads
     * are deleted on any failure.
     */
    suspend fun download(
        accessToken: String,
        fileId: String,
        destination: File,
        maxBytes: Long = GerinFilesContract.MAX_FILE_BYTES,
    ): Long {
        require(maxBytes > 0L) { "Invalid download cap" }
        val encoded = encodedFileId(fileId)
        val request = authorized("${GerinFilesContract.FILES_PATH}/$encoded", accessToken)
        return executeCall(request) { response ->
            if (!response.isSuccessful) throw response.error(MAX_ERROR_BYTES)
            if (response.code != 200) throw AgentContractException("Download expected HTTP 200")
            val stated = response.header("Content-Length")?.toLongOrNull()
            if (stated != null && stated > maxBytes) {
                throw GerinFilesLocalException("E_FILE_TOO_LARGE", "File exceeds the local limit")
            }
            val body = response.body ?: throw AgentContractException("Empty download response")
            val source = body.source()
            val temporary = File(
                destination.parentFile,
                destination.name + "." + UUID.randomUUID().toString() + ".part",
            )
            temporary.parentFile?.mkdirs()
            var total = 0L
            try {
                temporary.outputStream().use { output ->
                    val buffer = ByteArray(16 * 1024)
                    while (true) {
                        val read = source.read(buffer)
                        if (read < 0) break
                        total += read
                        if (total > maxBytes) {
                            throw GerinFilesLocalException("E_FILE_TOO_LARGE", "File exceeds the local limit")
                        }
                        output.write(buffer, 0, read)
                    }
                }
                if (destination.exists() && !destination.delete()) {
                    throw AgentContractException("Could not replace file")
                }
                if (!temporary.renameTo(destination)) {
                    temporary.copyTo(destination, overwrite = true)
                    temporary.delete()
                }
            } catch (error: Throwable) {
                temporary.delete()
                throw error
            }
            total
        }
    }

    /** DELETE /files/<id>; requires the {"deleted": true} confirmation. */
    suspend fun delete(accessToken: String, fileId: String) {
        val path = "${GerinFilesContract.FILES_PATH}/${encodedFileId(fileId)}"
        val request = authorized(path, accessToken).newBuilder().delete().build()
        val response = executeJson(request)
        if (response.code != 200) throw AgentContractException("Delete expected HTTP 200")
        GerinFilesJson.parseDelete(response.body)
    }

    private fun encodedFileId(fileId: String): String {
        require(isValidAgentFileId(fileId)) { "Invalid file id" }
        return URLEncoder.encode(fileId, StandardCharsets.UTF_8.name()).replace("+", "%20")
    }

    private fun request(path: String, body: okhttp3.RequestBody? = null): Request {
        val builder = Request.Builder()
            .url(baseUrl + path)
            .header("Accept", "application/json")
            .header("Cache-Control", "no-store")
        if (body != null) builder.post(body) else builder.get()
        return builder.build()
    }

    private fun authorized(path: String, token: String, body: okhttp3.RequestBody? = null): Request =
        request(path, body).newBuilder().header("Authorization", "Bearer $token").build()

    private suspend fun executeJson(request: Request): JsonResponse =
        executeCall(request) { response ->
            val max = if (response.isSuccessful) MAX_JSON_BYTES else MAX_ERROR_BYTES
            val body = readLimited(response.body?.source(), max)
            if (!response.isSuccessful) throw response.error(body)
            if (body.isBlank()) throw AgentContractException("Empty API response")
            JsonResponse(response.code, body)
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

    private fun readLimited(source: okio.Source?, maxBytes: Long): String {
        if (source == null) return ""
        val buffer = Buffer()
        var total = 0L
        while (total <= maxBytes) {
            val read = source.read(buffer, maxBytes + 1L - total)
            if (read < 0L) break
            total += read
        }
        if (total > maxBytes) throw AgentContractException("API response is too large")
        return buffer.readUtf8()
    }

    private fun okhttp3.Response.error(bodyBytes: Long): AgentApiException {
        val body = readLimited(body?.source(), bodyBytes)
        return error(body)
    }

    private fun okhttp3.Response.error(body: String): AgentApiException {
        val parsed = GerinAgentJson.errorDetails(body)
        val errorCode = parsed?.code ?: "HTTP_$code"
        val retryable = parsed?.retryable ?: (this.code == 429 || this.code >= 500)
        return AgentApiException(
            httpStatus = this.code,
            code = errorCode,
            retryable = retryable,
            requestId = parsed?.requestId ?: header("X-Request-Id"),
        )
    }

    private data class JsonResponse(val code: Int, val body: String)
}
