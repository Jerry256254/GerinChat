package cz.kuclab.hertzchat.network.agent

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * Browser takeover attached to an agent message or returned by
 * GET /account/browser/handover. Invalid payloads are ignored so a chat
 * message still renders; a missing takeover simply hides the card.
 */
data class AgentHandover(
    val id: String,
    val reason: String? = null,
    val url: String? = null,
    val session: String,
)

object GerinHandoverJson {
    private val json = Json { ignoreUnknownKeys = true }
    private const val MAX_ID_CHARS = 128
    private const val MAX_TEXT_CHARS = 2_000
    private const val MAX_URL_CHARS = 2_048
    const val DEFAULT_SESSION = "main"

    fun parseFromMessage(source: JsonObject): AgentHandover? {
        val handover = source["handover"]
        val nested = handover as? JsonObject
        val flagged = when (handover) {
            null, JsonNull -> false
            is JsonPrimitive -> {
                val content = handover.content
                content.equals("true", ignoreCase = true) ||
                    content == "1" ||
                    (handover.isString && content.isNotBlank() && !content.equals("false", ignoreCase = true) && content != "0")
            }
            is JsonObject -> true
            else -> false
        }
        val siblingPresent = listOf(
            "handoverReason", "handover_reason", "handoverUrl", "handover_url",
            "handoverSession", "handover_session", "handoverId", "handover_id",
            "handoverRequest", "handover_request",
        ).any { source.containsKey(it) }
        if (!flagged && nested == null && !siblingPresent) return null
        if (handover is JsonPrimitive && handover.content.equals("false", ignoreCase = true)) return null
        if (handover is JsonPrimitive && handover.content == "0") return null

        val id = nested?.handoverId()
            ?: source.string("handoverId", "handover_id", "handoverRequest", "handover_request", "request")
            ?: (handover as? JsonPrimitive)?.takeIf { it.isString }?.content?.takeIf {
                it.isNotBlank() && !it.equals("true", ignoreCase = true) && !it.equals("false", ignoreCase = true)
            }
        val session = nested?.string("session", "handoverSession", "handover_session")
            ?: source.string("handoverSession", "handover_session", "session")
            ?: DEFAULT_SESSION
        val reason = nested?.string("reason", "handoverReason", "handover_reason")
            ?: source.string("handoverReason", "handover_reason")
        val url = nested?.string("url", "handoverUrl", "handover_url")
            ?: source.string("handoverUrl", "handover_url")
        if (!isValidHandoverSession(session)) return null
        if (id != null && !isValidHandoverId(id)) return null
        if (reason != null && !isSafeHandoverText(reason, MAX_TEXT_CHARS)) return null
        if (url != null && !isSafeHandoverText(url, MAX_URL_CHARS)) return null
        return AgentHandover(
            id = id.orEmpty(),
            reason = reason,
            url = url,
            session = session,
        )
    }

    fun parseHandoverResponse(body: String): AgentHandover? {
        val element = runCatching { json.parseToJsonElement(body) }.getOrNull() ?: return null
        val root = element as? JsonObject ?: return null
        val handover = root["handover"]
        if (handover == null || handover is JsonNull) {
            return if (root.containsKey("handover")) null else parseFromMessage(root)
        }
        if (handover is JsonObject) {
            // Nested handover fields win over wrapper fields such as a top-level id.
            return parseFromMessage(JsonObject(root + handover + mapOf("handover" to handover)))
        }
        if (handover is JsonPrimitive && handover.isString && handover.content.isBlank()) return null
        return parseFromMessage(root)
    }

    fun encode(handover: AgentHandover): String = JsonObject(
        buildMap {
            put("id", JsonPrimitive(handover.id))
            put("session", JsonPrimitive(handover.session))
            handover.reason?.let { put("reason", JsonPrimitive(it)) }
            handover.url?.let { put("url", JsonPrimitive(it)) }
        },
    ).toString()

    fun decode(value: String?): AgentHandover? {
        if (value.isNullOrBlank()) return null
        val obj = runCatching { json.parseToJsonElement(value) as? JsonObject }.getOrNull() ?: return null
        return parseFromMessage(JsonObject(obj + mapOf("handover" to obj)))
    }

    fun isValidHandoverId(value: String): Boolean =
        value.isNotBlank() && value.length <= MAX_ID_CHARS && value.none { it.isISOControl() }

    fun isValidHandoverSession(value: String): Boolean =
        value.isNotBlank() && value.length <= MAX_ID_CHARS && value.none { it.isISOControl() } &&
            value.all { it.isLetterOrDigit() || it == '-' || it == '_' || it == '.' }

    private fun JsonObject.handoverId(): String? =
        string("id", "request", "handoverId", "handover_id")

    private fun JsonObject.string(vararg keys: String): String? {
        keys.forEach { key ->
            val primitive = this[key] as? JsonPrimitive ?: return@forEach
            if (primitive == JsonNull) return@forEach
            val value = runCatching { primitive.content }.getOrNull()?.trim().orEmpty()
            if (value.isNotEmpty()) return value
        }
        return null
    }

    private fun isSafeHandoverText(value: String, max: Int): Boolean =
        value.length <= max && value.none { it == '\u0000' }
}
