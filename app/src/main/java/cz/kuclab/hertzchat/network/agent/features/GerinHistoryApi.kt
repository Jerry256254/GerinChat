package cz.kuclab.hertzchat.network.agent.features

import cz.kuclab.hertzchat.network.agent.AgentContractException
import cz.kuclab.hertzchat.network.agent.GerinAgentContract
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import javax.inject.Inject
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Standalone channel-v1 history backfill and message-deletion client.
 * Bearer tokens stay in headers; redirects are disabled. History rows never
 * carry event seq values and deletion final state arrives via the
 * message.deleted broadcast, not via a locally invented event.
 */
class GerinHistoryApi internal constructor(
    baseUrl: String,
    private val client: OkHttpClient,
) {
    private val baseUrl = baseUrl.trimEnd('/')

    @Inject constructor() : this(GerinAgentContract.BASE_URL, defaultFeatureHttpClient())

    init {
        require(this.baseUrl.startsWith("https://")) { "History API requires HTTPS" }
    }

    companion object {
        fun production(): GerinHistoryApi = GerinHistoryApi(
            GerinAgentContract.BASE_URL,
            defaultFeatureHttpClient(),
        )
    }

    /** GET /history with gerin.agent.read. Pages ascend; `before` walks to older pages. */
    suspend fun history(
        accessToken: String,
        limit: Int = GerinHistoryContract.DEFAULT_LIMIT,
        before: String? = null,
    ): AgentHistoryPage {
        require(limit in GerinHistoryContract.MIN_LIMIT..GerinHistoryContract.MAX_LIMIT) {
            "Invalid history limit"
        }
        require(before == null || isValidHistoryMessageId(before)) { "Invalid history before cursor" }
        val path = buildString {
            append(GerinHistoryContract.HISTORY_PATH)
            append("?limit=").append(limit)
            if (before != null) append("&before=").append(encode(before))
        }
        val response = executeFeatureJson(client, authorized(path, accessToken))
        if (response.code != 200) throw AgentContractException("History expected HTTP 200")
        return GerinHistoryJson.parseHistoryPage(response.body, expectedLimit = limit)
    }

    /**
     * DELETE /messages/<messageId> with gerin.agent.write; main conversation only.
     * E_MESSAGE_BUSY (409) and E_MESSAGE_NOT_FOUND (404) surface as
     * AgentApiException for [agentDeleteErrorAction]. The server emits the
     * message.deleted broadcast; no local event seq is invented here.
     */
    suspend fun deleteMessage(accessToken: String, messageId: String): AgentMessageDeleteResult {
        require(isValidHistoryMessageId(messageId)) { "Invalid message id" }
        val path = GerinHistoryContract.MESSAGES_PATH + "/" + encode(messageId)
        val request = authorized(path, accessToken).newBuilder().delete().build()
        val response = executeFeatureJson(client, request)
        if (response.code != 200) throw AgentContractException("Delete message expected HTTP 200")
        return GerinHistoryJson.parseDeleteResult(response.body, expectedMessageId = messageId)
    }

    private fun authorized(path: String, token: String): Request = Request.Builder()
        .url(baseUrl + path)
        .header("Accept", "application/json")
        .header("Cache-Control", "no-store")
        .header("Authorization", "Bearer $token")
        .get()
        .build()

    private fun encode(value: String): String =
        URLEncoder.encode(value, StandardCharsets.UTF_8.name()).replace("+", "%20")
}
