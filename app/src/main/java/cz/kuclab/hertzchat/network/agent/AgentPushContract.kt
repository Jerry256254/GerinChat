package cz.kuclab.hertzchat.network.agent

import java.net.URI
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.util.UUID

/** Opaque server wake-up. Message text is deliberately neither expected nor read. */
data class AgentPushPayload(
    val eventId: String,
    val seq: Long,
    val type: String,
    val messageId: String?,
    val commitAtEpochMs: Long,
)

object AgentPushContract {
    const val INSTANCE_PREFIX = "gerin_"
    const val MAX_ENDPOINT_CHARS = 2048
    const val UNIFIED_PUSH_ATTEMPT_TIMEOUT_MS = 2L * 60L * 1000L
    private const val MAX_PAYLOAD_BYTES = 4096
    private val EVENT_TYPES = setOf("agent.message", "agent.stopped", "agent.error", "message.deleted")
    private val json = Json { ignoreUnknownKeys = true }

    /** Legacy deterministic instance, accepted only to migrate existing registrations. */
    fun instanceForLink(linkId: String): String {
        require(isValidAgentLinkId(linkId)) { "Invalid agent link" }
        return INSTANCE_PREFIX + linkId
    }

    /** Random per-link routing identity; a forged broadcast must know this secret-like value. */
    fun newInstanceForLink(linkId: String): String {
        require(isValidAgentLinkId(linkId)) { "Invalid agent link" }
        return INSTANCE_PREFIX + linkId + "_" + UUID.randomUUID().toString().replace("-", "")
    }

    fun isValidInstanceForLink(instance: String, linkId: String): Boolean {
        if (!isValidAgentLinkId(linkId)) return false
        if (instance == instanceForLink(linkId)) return true // legacy migration
        val prefix = INSTANCE_PREFIX + linkId + "_"
        return instance.startsWith(prefix) &&
            instance.removePrefix(prefix).matches(Regex("[a-f0-9]{32}"))
    }

    /** A missing/old timestamp is retryable instead of stranding registration forever. */
    fun isUnifiedPushAttemptCurrent(attemptedAtEpochMs: Long, nowEpochMs: Long): Boolean =
        attemptedAtEpochMs > 0L &&
            nowEpochMs >= attemptedAtEpochMs &&
            nowEpochMs - attemptedAtEpochMs <= UNIFIED_PUSH_ATTEMPT_TIMEOUT_MS

    /** Returns the canonical endpoint string, or null for an unsafe target. */
    fun validatedEndpoint(value: String): String? {
        val endpoint = value.trim()
        if (endpoint.isEmpty() || endpoint.length > MAX_ENDPOINT_CHARS) return null
        return runCatching {
            val uri = URI(endpoint)
            if (!uri.scheme.equals("https", ignoreCase = true) ||
                uri.host.isNullOrBlank() ||
                uri.userInfo != null ||
                uri.fragment != null
            ) {
                null
            } else {
                endpoint
            }
        }.getOrNull()
    }

    fun validatedNtfyServer(value: String): String? =
        validatedEndpoint(value)
            ?.takeIf { URI(it).rawQuery == null }
            ?.trimEnd('/')
            ?.ifBlank { null }

    fun parsePayload(content: ByteArray): AgentPushPayload? {
        if (content.isEmpty() || content.size > MAX_PAYLOAD_BYTES) return null
        val body = runCatching {
            Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(content))
                .toString()
        }.getOrNull() ?: return null
        val root = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull() ?: return null
        val seq = root.long("seq") ?: return null
        val eventId = root.string("eventId") ?: return null
        val type = root.string("type") ?: return null
        val commitAt = root.long("commitAtEpochMs") ?: return null
        if (seq <= 0L || commitAt <= 0L || eventId != "evt_$seq" || type !in EVENT_TYPES) return null
        val messageElement = root["messageId"]
        val messageId = when (messageElement) {
            null, is JsonNull -> null
            is JsonPrimitive -> messageElement.content.takeIf {
                messageElement.isString && isValidAgentAttachmentId(it)
            }
            else -> null
        }
        if ((type == "agent.message" || type == "message.deleted") && messageId == null) return null
        if (messageElement != null && messageElement !is JsonNull && messageId == null) return null
        return AgentPushPayload(eventId, seq, type, messageId, commitAt)
    }

    private fun JsonObject.string(name: String): String? =
        (this[name] as? JsonPrimitive)?.takeIf { it.isString }?.content

    private fun JsonObject.long(name: String): Long? =
        (this[name] as? JsonPrimitive)?.longOrNull
}
