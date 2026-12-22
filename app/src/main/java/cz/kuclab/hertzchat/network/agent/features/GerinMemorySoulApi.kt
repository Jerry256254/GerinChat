package cz.kuclab.hertzchat.network.agent.features

import cz.kuclab.hertzchat.network.agent.AgentApiException
import cz.kuclab.hertzchat.network.agent.AgentContractException
import cz.kuclab.hertzchat.network.agent.GerinAgentContract
import cz.kuclab.hertzchat.network.agent.GerinAgentJson
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import okio.Buffer

private const val MAX_JSON_BYTES = 8L * 1024L * 1024L
private const val MAX_ERROR_BYTES = 64L * 1024L

/**
 * Channel-v1 memory/soul client. The base URL is the channel root
 * (https://heygerin.com/app/api/agent/channel/v1 in production) and is injectable for
 * JVM tests. Bearer tokens are headers only, never query parameters.
 *
 * Soul is read-only: this client deliberately exposes no soul write method.
 */
class GerinMemorySoulApi internal constructor(
    baseUrl: String,
    private val client: OkHttpClient,
) {
    private val baseUrl = baseUrl.trimEnd('/')

    init {
        require(this.baseUrl.startsWith("https://")) { "Agent API requires HTTPS" }
    }

    companion object {
        fun production(): GerinMemorySoulApi = GerinMemorySoulApi(
            GerinAgentContract.BASE_URL + GerinAgentContract.CHANNEL_BASE_PATH,
            defaultClient(),
        )

        private fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15L, TimeUnit.SECONDS)
            .readTimeout(30L, TimeUnit.SECONDS)
            .writeTimeout(60L, TimeUnit.SECONDS)
            .callTimeout(0L, TimeUnit.MILLISECONDS)
            // API redirects are not part of channel-v1. Following one could
            // forward a Bearer token or turn an endpoint error into a different origin.
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
    }

    /** GET /memory (scope gerin.agent.read). ready=false means the agent is preparing. */
    suspend fun getMemory(accessToken: String): AgentMemoryDocument {
        val response = executeJson(authorizedGet(GerinMemorySoulContract.MEMORY_PATH, accessToken))
        if (response.code != 200) throw AgentContractException("Get memory expected HTTP 200")
        return GerinMemorySoulJson.parseMemory(response.body)
    }

    /**
     * PUT /memory (scope gerin.agent.write). Sends the entire list together with the
     * version the edit is based on; the live contract requires a non-null sha256
     * version. The response is the canonical stored document.
     */
    suspend fun putMemory(
        accessToken: String,
        entries: List<String>,
        version: String,
    ): AgentMemoryDocument {
        // Defense in depth: the repository already sanitizes and validates, but
        // invalid documents must never reach the transport from any caller.
        require(entries.size <= GerinMemorySoulContract.MAX_ENTRIES) { "Too many memory entries" }
        require(entries.all { it.length <= GerinMemorySoulContract.MAX_ENTRY_CHARS }) {
            "Memory entry is too long"
        }
        require(entries.sumOf { it.length } <= GerinMemorySoulContract.MAX_DOCUMENT_CHARS) {
            "Memory document is too large"
        }
        require(isValidMemorySoulVersion(version)) { "Invalid memory version" }
        val response = executeJson(
            authorizedPut(
                GerinMemorySoulContract.MEMORY_PATH,
                accessToken,
                GerinMemorySoulJson.memoryPutBody(entries, version),
            ),
        )
        if (response.code != 200) throw AgentContractException("Put memory expected HTTP 200")
        return GerinMemorySoulJson.parseMemory(response.body)
    }

    /** GET /soul (scope gerin.agent.read). Read-only; there is no PUT counterpart. */
    suspend fun getSoul(accessToken: String): AgentSoulDocument {
        val response = executeJson(authorizedGet(GerinMemorySoulContract.SOUL_PATH, accessToken))
        if (response.code != 200) throw AgentContractException("Get soul expected HTTP 200")
        return GerinMemorySoulJson.parseSoul(response.body)
    }

    private fun authorizedGet(path: String, token: String): Request = Request.Builder()
        .url(baseUrl + path)
        .header("Accept", "application/json")
        .header("Cache-Control", "no-store")
        .header("Authorization", "Bearer $token")
        .get()
        .build()

    private fun authorizedPut(path: String, token: String, jsonBody: String): Request = Request.Builder()
        .url(baseUrl + path)
        .header("Accept", "application/json")
        .header("Cache-Control", "no-store")
        .header("Authorization", "Bearer $token")
        .put(jsonBody.toRequestBody("application/json; charset=utf-8".toMediaType()))
        .build()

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
