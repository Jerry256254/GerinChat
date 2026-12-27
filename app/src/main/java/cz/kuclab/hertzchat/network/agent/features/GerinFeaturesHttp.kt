package cz.kuclab.hertzchat.network.agent.features

import cz.kuclab.hertzchat.network.agent.AgentApiException
import cz.kuclab.hertzchat.network.agent.AgentContractException
import cz.kuclab.hertzchat.network.agent.GerinAgentJson
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.MediaType.Companion.toMediaType
import okio.Buffer

private const val MAX_JSON_BYTES = 8L * 1024L * 1024L
private const val MAX_ERROR_BYTES = 64L * 1024L

internal data class FeatureJsonResponse(val code: Int, val body: String)

internal data class FeatureBinaryResponse(
    val code: Int,
    val body: ByteArray,
    val contentType: String?,
)

/** Shared client defaults: bounded timeouts, never follow redirects with a Bearer token. */
internal fun defaultFeatureHttpClient(): OkHttpClient = OkHttpClient.Builder()
    .connectTimeout(15L, TimeUnit.SECONDS)
    .readTimeout(30L, TimeUnit.SECONDS)
    .writeTimeout(60L, TimeUnit.SECONDS)
    .callTimeout(0L, TimeUnit.MILLISECONDS)
    .followRedirects(false)
    .followSslRedirects(false)
    .build()

internal fun String.jsonRequestBody(): RequestBody =
    toRequestBody("application/json; charset=utf-8".toMediaType())

/**
 * Bounded JSON executor shared by the feature clients. Mirrors the channel-v1
 * client rules: bounded reads, coroutine cancellation closes the socket, and
 * error bodies keep their server error code.
 */
internal suspend fun executeFeatureJson(
    client: OkHttpClient,
    request: Request,
    allowEmpty: Boolean = false,
): FeatureJsonResponse = withContext(Dispatchers.IO) {
    val call = client.newCall(request)
    val completion = currentCoroutineContext()[Job]?.invokeOnCompletion { call.cancel() }
    try {
        call.execute().use { response ->
            val max = if (response.isSuccessful) MAX_JSON_BYTES else MAX_ERROR_BYTES
            val body = readFeatureLimited(response.body?.source(), max)
            if (!response.isSuccessful) throw response.featureError(body)
            if (body.isBlank() && !allowEmpty) throw AgentContractException("Empty API response")
            FeatureJsonResponse(response.code, body)
        }
    } finally {
        completion?.dispose()
    }
}

internal fun Response.featureError(body: String): AgentApiException {
    val parsed = GerinAgentJson.errorDetails(body)
    val status = code
    val errorCode = parsed?.code ?: "HTTP_$status"
    val retryable = parsed?.retryable ?: (status == 429 || status >= 500)
    return AgentApiException(
        httpStatus = status,
        code = errorCode,
        retryable = retryable,
        requestId = parsed?.requestId ?: header("X-Request-Id"),
    )
}

/** Binary GET used by the live browser preview. HTTP 204 is a valid empty frame. */
internal suspend fun executeFeatureBinary(
    client: OkHttpClient,
    request: Request,
    maxBytes: Long,
): FeatureBinaryResponse = withContext(Dispatchers.IO) {
    val call = client.newCall(request)
    val completion = currentCoroutineContext()[Job]?.invokeOnCompletion { call.cancel() }
    try {
        call.execute().use { response ->
            if (response.code == 204) {
                return@withContext FeatureBinaryResponse(204, ByteArray(0), response.header("Content-Type"))
            }
            val max = if (response.isSuccessful) maxBytes else MAX_ERROR_BYTES
            val bytes = readFeatureLimitedBytes(response.body?.source(), max)
            if (!response.isSuccessful) {
                throw response.featureError(bytes.toString(Charsets.UTF_8))
            }
            FeatureBinaryResponse(response.code, bytes, response.header("Content-Type"))
        }
    } finally {
        completion?.dispose()
    }
}

internal fun readFeatureLimitedBytes(source: okio.Source?, maxBytes: Long): ByteArray {
    if (source == null) return ByteArray(0)
    val buffer = Buffer()
    var total = 0L
    while (total <= maxBytes) {
        val read = source.read(buffer, maxBytes + 1L - total)
        if (read < 0L) break
        total += read
    }
    if (total > maxBytes) throw AgentContractException("API response is too large")
    return buffer.readByteArray()
}

internal fun readFeatureLimited(source: okio.Source?, maxBytes: Long): String {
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
