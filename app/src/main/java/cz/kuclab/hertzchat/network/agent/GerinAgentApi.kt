package cz.kuclab.hertzchat.network.agent

import java.io.BufferedReader
import java.io.File
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.FormBody
import okhttp3.Headers
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okio.Buffer

private const val MAX_JSON_BYTES = 8L * 1024L * 1024L
private const val MAX_ERROR_BYTES = 64L * 1024L
private const val MAX_SSE_LINE_CHARS = 1_000_000

/** Small channel-v1 client. Bearer tokens are headers only, never query parameters. */
class GerinAgentApi internal constructor(
    baseUrl: String,
    private val client: OkHttpClient,
) {
    private val baseUrl = baseUrl.trimEnd('/')
    // The server sends heartbeats about every 20 s. A finite timeout lets a
    // half-open socket reconnect instead of hanging forever with no frames.
    private val streamClient = client.newBuilder().readTimeout(90L, TimeUnit.SECONDS).build()

    init {
        require(this.baseUrl.startsWith("https://")) { "Agent API requires HTTPS" }
    }

    companion object {
        fun production(): GerinAgentApi = GerinAgentApi(GerinAgentContract.BASE_URL, defaultClient())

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

    suspend fun pairingIntent(deviceName: String, appVersion: String): AgentPairingIntent {
        val body = JsonObject(
            mapOf(
                "device_name" to JsonPrimitive(deviceName),
                "app_version" to JsonPrimitive(appVersion),
            ),
        ).toString()
        return GerinAgentJson.parsePairingIntent(
            executeJson(request(GerinAgentContract.PAIRING_INTENT_PATH, jsonPost(body))).body,
        )
    }

    suspend fun exchangeCode(code: String, verifier: String): AgentTokenResponse {
        val form = FormBody.Builder()
            .add("grant_type", "authorization_code")
            .add("code", code)
            .add("redirect_uri", GerinAgentContract.REDIRECT_URI)
            .add("client_id", GerinAgentContract.CLIENT_ID)
            .add("code_verifier", verifier)
            .build()
        return GerinAgentJson.parseToken(
            executeJson(request(GerinAgentContract.TOKEN_PATH, formPost(form))).body,
        )
    }

    suspend fun refresh(refreshToken: String): AgentTokenResponse {
        val form = FormBody.Builder()
            .add("grant_type", "refresh_token")
            .add("refresh_token", refreshToken)
            .add("client_id", GerinAgentContract.CLIENT_ID)
            .build()
        val response = GerinAgentJson.parseToken(
            executeJson(request(GerinAgentContract.TOKEN_PATH, formPost(form))).body,
        )
        if (response.refreshToken == refreshToken) {
            throw AgentContractException("Refresh token was not rotated")
        }
        return response
    }

    suspend fun revoke(refreshToken: String) {
        val form = FormBody.Builder()
            .add("token", refreshToken)
            .add("token_type_hint", "refresh_token")
            .add("client_id", GerinAgentContract.CLIENT_ID)
            .build()
        executeJson(request(GerinAgentContract.REVOKE_PATH, formPost(form)), allowEmpty = true)
    }

    suspend fun bootstrap(accessToken: String): AgentBootstrap =
        GerinAgentJson.parseBootstrap(executeJson(authorized(GerinAgentContract.CHANNEL_BASE_PATH + "/bootstrap", accessToken)).body)

    suspend fun events(accessToken: String, linkId: String, after: Long, limit: Int = 200): AgentEventPage {
        require(limit in 1..200)
        val path = GerinAgentContract.CHANNEL_BASE_PATH + "/events?after=$after&limit=$limit"
        return GerinAgentJson.parseEventPage(executeJson(authorized(path, accessToken)).body, linkId)
    }

    suspend fun sendMessage(
        accessToken: String,
        clientMessageId: String,
        text: String,
        attachmentIds: List<String>,
        tools: List<AgentTool> = emptyList(),
    ): AgentSendReceipt {
        require(isValidOutgoingAgentToolSelection(tools)) { "Invalid tool selection" }
        val fields = mutableMapOf<String, kotlinx.serialization.json.JsonElement>(
            "clientMessageId" to JsonPrimitive(clientMessageId),
            "text" to JsonPrimitive(text),
            "attachmentIds" to JsonArray(attachmentIds.map(::JsonPrimitive)),
        )
        // Omitted when empty so tool-less sends keep the exact legacy request
        // shape. Retries persist and resend the same array, so the server's
        // idempotency check (which includes tools) always sees an identical body.
        if (tools.isNotEmpty()) {
            fields["tools"] = JsonArray(
                tools.map { tool ->
                    JsonObject(
                        buildMap {
                            put("type", JsonPrimitive(tool.type))
                            put("name", JsonPrimitive(tool.name))
                            if (tool.id != null) put("id", JsonPrimitive(tool.id))
                        },
                    )
                },
            )
        }
        val body = JsonObject(fields).toString()
        val response = executeJson(
            authorized(GerinAgentContract.CHANNEL_BASE_PATH + "/messages", accessToken, jsonPost(body)),
        )
        if (response.code !in setOf(200, 202)) {
            throw AgentContractException("Send message expected HTTP 202 or idempotent HTTP 200")
        }
        val receipt = GerinAgentJson.parseSendReceipt(response.body)
        if (response.code == 200 && !receipt.idempotent) {
            throw AgentContractException("HTTP 200 send replay was not idempotent")
        }
        if (receipt.clientMessageId != clientMessageId) {
            throw AgentContractException("Send receipt clientMessageId mismatch")
        }
        return receipt
    }

    suspend fun jobs(accessToken: String): List<AgentJobSnapshot> {
        val response = executeJson(
            authorized(GerinAgentContract.CHANNEL_BASE_PATH + "/jobs", accessToken),
        )
        if (response.code != 200) throw AgentContractException("Jobs list expected HTTP 200")
        return GerinAgentJson.parseJobList(response.body)
    }

    suspend fun job(accessToken: String, jobId: String): AgentJobSnapshot {
        val path = GerinAgentContract.CHANNEL_BASE_PATH + "/jobs/${encodedJobId(jobId)}"
        return GerinAgentJson.parseJobSnapshot(executeJson(authorized(path, accessToken)).body)
    }

    suspend fun stopJob(accessToken: String, jobId: String): AgentJobSnapshot {
        val path = GerinAgentContract.CHANNEL_BASE_PATH + "/jobs/${encodedJobId(jobId)}/stop"
        // Durry's contract requires an empty POST body, not a JSON {} document.
        val empty = "".toRequestBody("application/json; charset=utf-8".toMediaType())
        return GerinAgentJson.parseJobSnapshot(
            executeJson(authorized(path, accessToken, empty)).body,
            requireStopResponse = true,
        )
    }

    suspend fun upload(
        accessToken: String,
        clientUploadId: String,
        file: File,
        mimeType: String,
        displayName: String,
    ): AgentUploadReceipt {
        require(file.isFile && file.length() > 0L) { "Upload file is missing" }
        require(displayName.isNotBlank() && displayName.length <= 160 && displayName.none { it.isISOControl() }) {
            "Invalid display name"
        }
        val mediaType = mimeType.toMediaTypeOrNull() ?: "application/octet-stream".toMediaType()
        val body = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart("clientUploadId", clientUploadId)
            // The staged file has a random UUID name. The server must receive the
            // user's real filename so extension/MIME handling and downloads work.
            .addFormDataPart("file", displayName, file.asRequestBody(mediaType))
            .build()
        return GerinAgentJson.parseUploadReceipt(
            executeJson(
                authorized(GerinAgentContract.CHANNEL_BASE_PATH + "/uploads", accessToken, body),
            ).body,
            fallbackClientUploadId = clientUploadId,
        )
    }

    suspend fun download(
        accessToken: String,
        attachmentId: String,
        destination: File,
        maxBytes: Long,
    ) {
        require(isValidAgentAttachmentId(attachmentId)) { "Invalid attachment id" }
        val encoded = URLEncoder.encode(attachmentId, StandardCharsets.UTF_8.name()).replace("+", "%20")
        val request = authorized(GerinAgentContract.CHANNEL_BASE_PATH + "/files/$encoded", accessToken)
        executeCall(request) { response ->
            if (!response.isSuccessful) throw response.error(MAX_ERROR_BYTES)
            val body = response.body ?: throw AgentContractException("Empty download response")
            val source = body.source()
            val temporary = File(destination.parentFile, destination.name + "." + UUID.randomUUID().toString() + ".part")
            temporary.parentFile?.mkdirs()
            var total = 0L
            try {
                temporary.outputStream().use { output ->
                    val buffer = ByteArray(16 * 1024)
                    while (true) {
                        val read = source.read(buffer)
                        if (read < 0) break
                        total += read
                        if (total > maxBytes) throw AgentContractException("Attachment exceeds the local limit")
                        output.write(buffer, 0, read)
                    }
                }
                if (total == 0L) throw AgentContractException("Empty attachment")
                if (destination.exists() && !destination.delete()) throw AgentContractException("Could not replace attachment")
                if (!temporary.renameTo(destination)) {
                    temporary.copyTo(destination, overwrite = true)
                    temporary.delete()
                }
            } catch (error: Throwable) {
                temporary.delete()
                throw error
            }
        }
    }

    suspend fun notifyTopic(accessToken: String, action: String, topic: String? = null) {
        require(action in setOf("set", "rotate", "disable"))
        val fields = mutableMapOf<String, kotlinx.serialization.json.JsonElement>(
            "action" to JsonPrimitive(action),
        )
        if (topic != null) fields["topic"] = JsonPrimitive(topic)
        executeJson(
            authorized(
                GerinAgentContract.CHANNEL_BASE_PATH + "/notify-topic",
                accessToken,
                jsonPost(JsonObject(fields).toString()),
            ),
            allowEmpty = true,
        )
    }

    suspend fun notifyUnifiedPush(
        accessToken: String,
        action: String,
        endpoint: String? = null,
    ): AgentNotifyReceipt {
        require(action in setOf("set", "rotate", "disable"))
        val canonicalEndpoint = endpoint?.let {
            AgentPushContract.validatedEndpoint(it)
                ?: throw IllegalArgumentException("Invalid UnifiedPush endpoint")
        }
        require((action == "disable") == (canonicalEndpoint == null)) {
            "UnifiedPush endpoint is required except for disable"
        }
        val fields = mutableMapOf<String, kotlinx.serialization.json.JsonElement>(
            "action" to JsonPrimitive(action),
            "transport" to JsonPrimitive("unifiedpush"),
        )
        if (canonicalEndpoint != null) fields["endpoint"] = JsonPrimitive(canonicalEndpoint)
        val response = executeJson(
            authorized(
                GerinAgentContract.CHANNEL_BASE_PATH + "/notify-topic",
                accessToken,
                jsonPost(JsonObject(fields).toString()),
            ),
            allowEmpty = true,
        )
        val receipt = if (response.body.isBlank()) {
            AgentNotifyReceipt(notifyEnabled = action != "disable", transport = "unifiedpush")
        } else {
            GerinAgentJson.parseNotifyReceipt(response.body)
        }
        if (receipt.notifyEnabled != (action != "disable") ||
            (receipt.transport != null && receipt.transport != "unifiedpush")
        ) {
            throw AgentContractException("Unexpected UnifiedPush registration receipt")
        }
        return receipt
    }

    suspend fun resync(accessToken: String) {
        executeJson(
            authorized(
                GerinAgentContract.CHANNEL_BASE_PATH + "/resync",
                accessToken,
                jsonPost(JsonObject(mapOf("confirm" to JsonPrimitive(true))).toString()),
            ),
            allowEmpty = true,
        )
    }

    /**
     * Per-job live stream (SSE). The server closes it on a terminal state or after
     * 45 minutes; the client also caps the read at [GerinAgentContract.MAX_JOB_STREAM_MS].
     * A 404 means the job does not belong to this link's main conversation.
     */
    fun jobStream(accessToken: String, jobId: String): Flow<AgentJobStreamEvent> = flow {
        val path = GerinAgentContract.CHANNEL_BASE_PATH + "/jobs/${encodedJobId(jobId)}/stream"
        val builder = Request.Builder()
            .url(baseUrl + path)
            .header("Accept", "text/event-stream")
            .header("Cache-Control", "no-store")
            .header("Authorization", "Bearer $accessToken")
        val call = streamClient.newCall(builder.build())
        currentCoroutineContext()[Job]?.invokeOnCompletion { call.cancel() }
        withTimeoutOrNull(GerinAgentContract.MAX_JOB_STREAM_MS) {
            call.execute().use { response ->
                if (!response.isSuccessful) throw response.error(MAX_ERROR_BYTES)
                val body = response.body ?: throw AgentContractException("Empty job stream response")
                val parser = AgentJobStreamSseParser()
                body.charStream().buffered().use { reader ->
                    while (true) {
                        val line = reader.readSseLine() ?: break
                        parser.feed(line)?.let { emit(it) }
                    }
                }
            }
        }
    }.flowOn(Dispatchers.IO)

    /** SSE is a flow so leaving the native screen cancels the call and closes the socket. */
    fun stream(
        accessToken: String,
        linkId: String,
        after: Long? = null,
        lastEventId: String? = null,
    ): Flow<AgentChannelEvent> = flow {
        val path = buildString {
            append(GerinAgentContract.CHANNEL_BASE_PATH).append("/stream")
            if (after != null) append("?after=").append(after)
        }
        val builder = Request.Builder()
            .url(baseUrl + path)
            .header("Accept", "text/event-stream")
            .header("Cache-Control", "no-store")
            .header("Authorization", "Bearer $accessToken")
        if (after == null && lastEventId != null) builder.header("Last-Event-ID", lastEventId)
        val call = streamClient.newCall(builder.build())
        currentCoroutineContext()[Job]?.invokeOnCompletion { call.cancel() }
        call.execute().use { response ->
            if (!response.isSuccessful) throw response.error(MAX_ERROR_BYTES)
            val body = response.body ?: throw AgentContractException("Empty SSE response")
            val parser = AgentSseParser(linkId)
            body.charStream().buffered().use { reader ->
                while (true) {
                    val line = reader.readSseLine() ?: break
                    parser.feed(line)?.let { emit(it) }
                }
            }
        }
    }.flowOn(Dispatchers.IO)

    /** Reads one SSE line without allowing an unbounded server line into memory. */
    private fun BufferedReader.readSseLine(): String? {
        val line = StringBuilder()
        var sawAny = false
        while (true) {
            val value = read()
            if (value == -1) return if (sawAny) line.toString() else null
            sawAny = true
            when (value) {
                '\n'.code -> return line.toString()
                '\r'.code -> {
                    mark(1)
                    val next = read()
                    if (next != '\n'.code && next != -1) reset()
                    return line.toString()
                }
                else -> {
                    if (line.length >= MAX_SSE_LINE_CHARS) {
                        throw AgentContractException("SSE line is too long")
                    }
                    line.append(value.toChar())
                }
            }
        }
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

    private fun jsonPost(body: String) = body.toRequestBody("application/json; charset=utf-8".toMediaType())

    private fun encodedJobId(jobId: String): String {
        require(isValidAgentJobId(jobId)) { "Invalid job id" }
        return URLEncoder.encode(jobId, StandardCharsets.UTF_8.name()).replace("+", "%20")
    }

    private fun formPost(body: FormBody) = body

    private suspend fun executeJson(request: Request, allowEmpty: Boolean = false): JsonResponse =
        executeCall(request) { response ->
            val max = if (response.isSuccessful) MAX_JSON_BYTES else MAX_ERROR_BYTES
            val body = readLimited(response.body?.source(), max)
            if (!response.isSuccessful) throw response.error(body)
            if (body.isBlank() && !allowEmpty) throw AgentContractException("Empty API response")
            JsonResponse(response.code, body, response.headers)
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
            oldestSeq = parsed?.oldestSeq,
            latestSeq = parsed?.latestSeq,
        )
    }

    private data class JsonResponse(val code: Int, val body: String, val headers: Headers)
}
