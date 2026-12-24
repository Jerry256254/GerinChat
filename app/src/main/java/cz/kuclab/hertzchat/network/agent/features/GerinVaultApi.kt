package cz.kuclab.hertzchat.network.agent.features

import cz.kuclab.hertzchat.network.agent.AgentApiException
import cz.kuclab.hertzchat.network.agent.AgentContractException
import cz.kuclab.hertzchat.network.agent.GerinAgentContract
import cz.kuclab.hertzchat.network.agent.GerinAgentJson
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.MediaType.Companion.toMediaType
import okio.Buffer

private const val MAX_JSON_BYTES = 8L * 1024L * 1024L
private const val MAX_ERROR_BYTES = 64L * 1024L

/**
 * Small vault channel-v1 client. The Bearer token and X-Gerin-Vault-Token are
 * headers only, never query parameters. Passwords and TOTP values exist only
 * transiently in request bodies and are never logged.
 */
class GerinVaultApi internal constructor(
    baseUrl: String,
    private val client: OkHttpClient,
) {
    private val baseUrl = baseUrl.trimEnd('/')

    init {
        require(this.baseUrl.startsWith("https://")) { "Vault API requires HTTPS" }
    }

    companion object {
        fun production(): GerinVaultApi = GerinVaultApi(
            GerinAgentContract.BASE_URL + GerinAgentContract.CHANNEL_BASE_PATH,
            defaultClient(),
        )

        private fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15L, TimeUnit.SECONDS)
            .readTimeout(30L, TimeUnit.SECONDS)
            .writeTimeout(30L, TimeUnit.SECONDS)
            .callTimeout(0L, TimeUnit.MILLISECONDS)
            // Vault responses are never redirects. Following one could forward
            // a Bearer or vault token to a different origin.
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
    }

    /** POST /vault/unlock. TOTP (or a server-side backup code) is sent only when provided. */
    suspend fun unlock(accessToken: String, password: String, totp: String?): VaultUnlockResult {
        require(password.isNotEmpty()) { "Vault password must not be empty" }
        val fields = mutableMapOf<String, JsonElement>("password" to JsonPrimitive(password))
        if (totp != null) fields["totp"] = JsonPrimitive(totp)
        val request = request(GerinVaultContract.UNLOCK_PATH)
            .header("Authorization", "Bearer $accessToken")
            .post(jsonPost(JsonObject(fields).toString()))
            .build()
        val response = executeJson(request)
        if (response.code != 200) throw AgentContractException("Vault unlock expected HTTP 200")
        return GerinVaultJson.parseUnlock(response.body)
    }

    /** GET /vault. Metadata only; the parser rejects any password field. */
    suspend fun list(accessToken: String, vaultToken: String? = null): List<VaultCredentialMetadata> {
        val request = request(GerinVaultContract.VAULT_PATH)
            .header("Authorization", "Bearer $accessToken")
            .vaultHeader(vaultToken)
            .get()
            .build()
        return GerinVaultJson.parseCredentials(executeJson(request).body)
    }

    /** POST /vault -> 201 {id}. The new password exists only in this request body. */
    suspend fun save(
        accessToken: String,
        vaultToken: String? = null,
        origin: String,
        label: String,
        username: String,
        password: String,
    ): String {
        require(isValidVaultOrigin(origin)) { "Invalid vault origin" }
        require(password.isNotEmpty()) { "Vault password must not be empty" }
        val body = JsonObject(
            mapOf(
                "origin" to JsonPrimitive(origin),
                "label" to JsonPrimitive(label),
                "username" to JsonPrimitive(username),
                "password" to JsonPrimitive(password),
            ),
        ).toString()
        val request = request(GerinVaultContract.VAULT_PATH)
            .header("Authorization", "Bearer $accessToken")
            .vaultHeader(vaultToken)
            .post(jsonPost(body))
            .build()
        val response = executeJson(request)
        if (response.code != 201) throw AgentContractException("Vault save expected HTTP 201")
        return GerinVaultJson.parseCreatedId(response.body)
    }

    /** DELETE /vault/<id> -> 200 {deleted:true}. Idempotent on the server. */
    suspend fun delete(accessToken: String, vaultToken: String? = null, credentialId: String) {
        val path = GerinVaultContract.VAULT_PATH + "/" + encodedCredentialId(credentialId)
        val request = request(path)
            .header("Authorization", "Bearer $accessToken")
            .vaultHeader(vaultToken)
            .delete()
            .build()
        GerinVaultJson.parseDeleted(executeJson(request).body)
    }

    /** POST /vault/<id>/revoke -> 200 {revoked:true}. Disables automatic login without deleting. */
    suspend fun revoke(accessToken: String, vaultToken: String? = null, credentialId: String) {
        val path = GerinVaultContract.VAULT_PATH + "/" + encodedCredentialId(credentialId) +
            GerinVaultContract.REVOKE_SUFFIX
        // Same empty-body POST convention as the channel-v1 stop endpoint.
        val empty = "".toRequestBody("application/json; charset=utf-8".toMediaType())
        val request = request(path)
            .header("Authorization", "Bearer $accessToken")
            .vaultHeader(vaultToken)
            .post(empty)
            .build()
        GerinVaultJson.parseRevoked(executeJson(request).body)
    }

    private fun Request.Builder.vaultHeader(token: String?): Request.Builder =
        if (token.isNullOrEmpty()) this else header(GerinVaultContract.TOKEN_HEADER, token)

    private fun request(path: String): Request.Builder = Request.Builder()
        .url(baseUrl + path)
        .header("Accept", "application/json")
        .header("Cache-Control", "no-store")

    private fun jsonPost(body: String): RequestBody =
        body.toRequestBody("application/json; charset=utf-8".toMediaType())

    private fun encodedCredentialId(credentialId: String): String {
        require(isValidVaultCredentialId(credentialId)) { "Invalid vault credential id" }
        return URLEncoder.encode(credentialId, StandardCharsets.UTF_8.name()).replace("+", "%20")
    }

    private suspend fun executeJson(request: Request): JsonResponse = executeCall(request) { response ->
        val max = if (response.isSuccessful) MAX_JSON_BYTES else MAX_ERROR_BYTES
        val body = readLimited(response.body?.source(), max)
        if (!response.isSuccessful) throw response.error(body)
        if (body.isBlank()) throw AgentContractException("Empty vault API response")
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
        if (total > maxBytes) throw AgentContractException("Vault API response is too large")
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
