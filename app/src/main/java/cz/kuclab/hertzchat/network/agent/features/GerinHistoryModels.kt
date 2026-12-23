package cz.kuclab.hertzchat.network.agent.features

import cz.kuclab.hertzchat.network.agent.AgentApiException
import cz.kuclab.hertzchat.network.agent.AgentAttachment
import cz.kuclab.hertzchat.network.agent.GerinAgentContract
import cz.kuclab.hertzchat.network.agent.isValidAgentAttachmentId
import cz.kuclab.hertzchat.network.agent.isValidAgentLinkId
import kotlinx.serialization.json.JsonElement

/** Live channel-v1 history backfill and message-deletion contract. */
object GerinHistoryContract {
    const val HISTORY_PATH = GerinAgentContract.CHANNEL_BASE_PATH + "/history"
    const val MESSAGES_PATH = GerinAgentContract.CHANNEL_BASE_PATH + "/messages"
    const val SCOPE_READ = "gerin.agent.read"
    const val SCOPE_WRITE = "gerin.agent.write"
    const val DEFAULT_LIMIT = 100
    const val MIN_LIMIT = 1
    const val MAX_LIMIT = 200
    const val MAX_PAGES = 50
    const val ERROR_INVALID_REQUEST = "E_INVALID_REQUEST"
    const val ERROR_MESSAGE_BUSY = "E_MESSAGE_BUSY"
    const val ERROR_MESSAGE_NOT_FOUND = "E_MESSAGE_NOT_FOUND"
    /** Strict bound for one raw structured field (tools/content/spaces), UTF-8 bytes. */
    const val MAX_RAW_FIELD_BYTES = 64 * 1024

    val ROLES = setOf("user", "assistant")
    val ORIGINS = setOf("agent", "app", "web")
    /** User messages are only ever accepted from the app channel; web-origin user messages stay private. */
    val USER_ORIGINS = setOf("app")
    const val ROLE_USER = "user"
    const val ROLE_ASSISTANT = "assistant"
}

/**
 * One message returned by GET /history.
 *
 * History rows carry no server seq. Backfill deliberately maps them to the
 * documented LOCAL negative sentinel (AGENT_HISTORY_SENTINEL_SEQ in
 * GerinHistoryBackfill.kt); real channel events (seq>0) replace the sentinel
 * through the normal revision policy. A seq field inside the history payload
 * itself is a contract mismatch and is rejected at the JSON boundary.
 *
 * tools/content/spaces are raw structured JSON payloads preserved unchanged
 * (missing/JSON null maps to Kotlin null). This layer enforces strict size
 * bounds for present values; the parent parses tools with the tools module and
 * content/spaces with GerinStructuredContentJson.
 */
data class AgentHistoryMessage(
    val messageId: String,
    val role: String,
    val origin: String,
    val text: String,
    val createdAtEpochMs: Long,
    val final: Boolean,
    val attachments: List<AgentAttachment>,
    /** App-origin user messages only. */
    val appLinkId: String? = null,
    val clientMessageId: String? = null,
    /** Raw structured payload; app-origin user messages only. */
    val tools: JsonElement? = null,
    /** Raw structured payloads; assistant messages only. */
    val content: JsonElement? = null,
    val spaces: JsonElement? = null,
    val replyToOrigin: String? = null,
) {
    val fromMe: Boolean
        get() = role == GerinHistoryContract.ROLE_USER
}

/** One GET /history page. Messages are ascending by createdAt/messageId. */
data class AgentHistoryPage(
    val messages: List<AgentHistoryMessage>,
    val nextBefore: String?,
    val hasMore: Boolean,
    val limit: Int,
)

/** Confirmation returned by DELETE /messages/<messageId>. */
data class AgentMessageDeleteResult(
    val deleted: Boolean,
    val messageId: String,
    val origin: String,
)

enum class AgentDeleteErrorAction { MESSAGE_BUSY, MESSAGE_NOT_FOUND, FAIL }

/** Maps DELETE /messages failures to UI actions; anything unknown stays a generic failure. */
fun agentDeleteErrorAction(error: AgentApiException): AgentDeleteErrorAction = when {
    error.httpStatus == 409 && error.code == GerinHistoryContract.ERROR_MESSAGE_BUSY ->
        AgentDeleteErrorAction.MESSAGE_BUSY
    error.httpStatus == 404 && error.code == GerinHistoryContract.ERROR_MESSAGE_NOT_FOUND ->
        AgentDeleteErrorAction.MESSAGE_NOT_FOUND
    else -> AgentDeleteErrorAction.FAIL
}

fun isValidHistoryMessageId(value: String): Boolean = isValidAgentAttachmentId(value)

fun isValidHistoryClientMessageId(value: String): Boolean =
    value.isNotBlank() && value.length <= 128 && value.none { it.isISOControl() }

fun isValidHistoryAppLinkId(value: String): Boolean = isValidAgentLinkId(value)
