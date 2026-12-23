package cz.kuclab.hertzchat.network.agent.features

import cz.kuclab.hertzchat.network.agent.AgentAttachment
import cz.kuclab.hertzchat.network.agent.AgentContractException
import cz.kuclab.hertzchat.network.agent.isValidAgentAttachmentId
import cz.kuclab.hertzchat.network.agent.parseAgentTimestamp
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * Strict JSON boundary for channel-v1 history backfill and message deletion.
 * History payloads carry no server seq: a seq field on a history message is a
 * contract mismatch and is rejected. Backfill later maps rows to the documented
 * LOCAL negative sentinel (see GerinHistoryBackfill.kt); no nonzero server seq is
 * ever read from or invented for history payloads. The negative value is only
 * a local storage marker and is distinct from optimistic outgoing seq=0 rows.
 */
object GerinHistoryJson {
    private val json = Json { ignoreUnknownKeys = true }

    fun parseHistoryPage(body: String, expectedLimit: Int? = null): AgentHistoryPage {
        val root = objectBody(body)
        val limit = requiredInt(root, "limit")
        if (limit !in GerinHistoryContract.MIN_LIMIT..GerinHistoryContract.MAX_LIMIT) {
            throw AgentContractException("Invalid history limit")
        }
        if (expectedLimit != null && limit != expectedLimit) {
            throw AgentContractException("History limit mismatch")
        }
        val hasMore = requiredBool(root, "hasMore")
        val array = root["messages"] as? JsonArray
            ?: throw AgentContractException("History messages are missing")
        if (array.size > GerinHistoryContract.MAX_LIMIT) {
            throw AgentContractException("Too many history messages")
        }
        if (limit < array.size) throw AgentContractException("History page exceeds its limit")
        val messages = array.map { element ->
            val obj = element as? JsonObject
                ?: throw AgentContractException("Invalid history message")
            parseMessage(obj)
        }
        if (messages.map { it.messageId }.distinct().size != messages.size) {
            throw AgentContractException("Duplicate history message id")
        }
        // Contract: messages ascend by createdAt/id. Any deviation is flagged,
        // never reordered silently into a different sync position.
        messages.zipWithNext().forEach { (previous, current) ->
            if (current.createdAtEpochMs < previous.createdAtEpochMs ||
                (current.createdAtEpochMs == previous.createdAtEpochMs &&
                    current.messageId <= previous.messageId)
            ) {
                throw AgentContractException("History messages are not ascending by createdAt/id")
            }
        }
        val nextBefore = optionalNullableString(root, "nextBefore")
        if (nextBefore != null && !isValidHistoryMessageId(nextBefore)) {
            throw AgentContractException("Invalid history nextBefore cursor")
        }
        // Pagination identity: nextBefore is the first returned messageId of
        // this page and the `before` cursor for the older page.
        val firstId = messages.firstOrNull()?.messageId
        if (nextBefore != null && nextBefore != firstId) {
            throw AgentContractException("History nextBefore is not the first returned messageId")
        }
        if (hasMore && (firstId == null || nextBefore == null)) {
            throw AgentContractException("History hasMore without a nextBefore cursor")
        }
        return AgentHistoryPage(
            messages = messages,
            nextBefore = nextBefore,
            hasMore = hasMore,
            limit = limit,
        )
    }

    fun parseDeleteResult(body: String, expectedMessageId: String): AgentMessageDeleteResult {
        val root = objectBody(body)
        if (requiredBool(root, "deleted") != true) {
            throw AgentContractException("Message delete was not confirmed")
        }
        val messageId = requiredString(root, "messageId")
        if (!isValidHistoryMessageId(messageId)) {
            throw AgentContractException("Invalid delete message id")
        }
        if (messageId != expectedMessageId) {
            throw AgentContractException("Delete response messageId mismatch")
        }
        val origin = requiredString(root, "origin")
        if (origin !in GerinHistoryContract.ORIGINS) {
            throw AgentContractException("Invalid delete origin")
        }
        return AgentMessageDeleteResult(deleted = true, messageId = messageId, origin = origin)
    }

    private fun parseMessage(root: JsonObject): AgentHistoryMessage {
        // History payloads must never carry server event seq values. Backfill
        // assigns the documented LOCAL seq=-1 sentinel itself; a payload seq
        // would invite inventing sync positions the event log never sent.
        if (root.containsKey("seq")) {
            throw AgentContractException("History message must not carry an event seq")
        }
        val messageId = requiredString(root, "messageId")
        if (!isValidHistoryMessageId(messageId)) {
            throw AgentContractException("Invalid history message id")
        }
        val role = requiredString(root, "role")
        if (role !in GerinHistoryContract.ROLES) throw AgentContractException("Invalid history role")
        val origin = requiredString(root, "origin")
        if (origin !in GerinHistoryContract.ORIGINS) {
            throw AgentContractException("Invalid history origin")
        }
        if (role == GerinHistoryContract.ROLE_USER && origin !in GerinHistoryContract.USER_ORIGINS) {
            // Web-origin user messages are excluded by the contract and are
            // never accepted into native history, even if the server leaks one.
            throw AgentContractException("User history message from a non-app origin")
        }
        val text = requiredString(root, "text", allowBlank = true)
        val createdAt = parseTimestamp(requiredString(root, "createdAt"))
        if (requiredBool(root, "final") != true) {
            throw AgentContractException("History message is not final")
        }
        val attachments = parseAttachments(root)
        return if (role == GerinHistoryContract.ROLE_USER) {
            val appLinkId = requiredString(root, "appLinkId")
            if (!isValidHistoryAppLinkId(appLinkId)) {
                throw AgentContractException("Invalid history appLinkId")
            }
            val clientMessageId = requiredString(root, "clientMessageId")
            if (!isValidHistoryClientMessageId(clientMessageId)) {
                throw AgentContractException("Invalid history clientMessageId")
            }
            AgentHistoryMessage(
                messageId = messageId,
                role = role,
                origin = origin,
                text = text,
                createdAtEpochMs = createdAt,
                final = true,
                attachments = attachments,
                appLinkId = appLinkId,
                clientMessageId = clientMessageId,
                tools = optionalRawField(root, "tools"),
            )
        } else {
            val replyToOrigin = optionalNullableStringIfPresent(root, "replyToOrigin")
            if (replyToOrigin != null && replyToOrigin !in GerinHistoryContract.ORIGINS) {
                throw AgentContractException("Invalid history replyToOrigin")
            }
            AgentHistoryMessage(
                messageId = messageId,
                role = role,
                origin = origin,
                text = text,
                createdAtEpochMs = createdAt,
                final = true,
                attachments = attachments,
                content = optionalRawField(root, "content"),
                spaces = optionalRawField(root, "spaces"),
                replyToOrigin = replyToOrigin,
            )
        }
    }

    /**
     * Optional raw structured payload. Missing/JSON null maps to Kotlin null;
     * every present value is preserved unchanged within a strict size bound.
     * Structured parsing belongs to the parent's tools/content modules.
     */
    private fun optionalRawField(root: JsonObject, key: String): JsonElement? {
        if (!root.containsKey(key)) return null
        val element = root[key] ?: return null
        if (element is JsonNull) return null
        val bytes = element.toString().toByteArray(Charsets.UTF_8).size
        if (bytes > GerinHistoryContract.MAX_RAW_FIELD_BYTES) {
            throw AgentContractException("$key exceeds the raw field size bound")
        }
        return element
    }

    private fun parseAttachments(root: JsonObject): List<AgentAttachment> {
        val array = root["attachments"] as? JsonArray
            ?: throw AgentContractException("History attachments are missing")
        if (array.size > 32) throw AgentContractException("Too many history attachments")
        return array.map { element ->
            val item = element as? JsonObject
                ?: throw AgentContractException("Invalid history attachment")
            val id = requiredString(item, "attachmentId")
            if (!isValidAgentAttachmentId(id)) {
                throw AgentContractException("Invalid history attachment id")
            }
            val sizeBytes = optionalLong(item, "size")
                ?: optionalLong(item, "sizeBytes")
                ?: optionalLong(item, "size_bytes")
                ?: 0L
            if (sizeBytes < 0L) throw AgentContractException("Invalid history attachment size")
            AgentAttachment(
                attachmentId = id,
                fileName = optionalString(item, "filename")
                    ?: optionalString(item, "fileName")
                    ?: optionalString(item, "name")
                    ?: "attachment",
                mimeType = optionalString(item, "mime")
                    ?: optionalString(item, "mimeType")
                    ?: optionalString(item, "contentType")
                    ?: "application/octet-stream",
                sizeBytes = sizeBytes,
            )
        }
    }

    private fun parseTimestamp(value: String): Long {
        val epoch = runCatching { parseAgentTimestamp(value) }.getOrElse {
            throw AgentContractException("Invalid history timestamp")
        }
        if (epoch < 0L) throw AgentContractException("Invalid history timestamp")
        return epoch
    }

    private fun objectBody(body: String): JsonObject {
        val element = runCatching { json.parseToJsonElement(body) }.getOrElse {
            throw AgentContractException("Malformed JSON")
        }
        return element as? JsonObject ?: throw AgentContractException("Expected a JSON object")
    }

    private fun requiredString(root: JsonObject, key: String, allowBlank: Boolean = false): String {
        val primitive = root[key] as? JsonPrimitive
            ?: throw AgentContractException("$key is missing")
        if (primitive == JsonNull || !primitive.isString) {
            throw AgentContractException("$key must be a string")
        }
        val value = primitive.content
        if (!allowBlank && value.isBlank()) throw AgentContractException("$key is blank")
        return value
    }

    private fun optionalString(root: JsonObject, key: String): String? {
        val primitive = root[key] as? JsonPrimitive ?: return null
        if (primitive == JsonNull || !primitive.isString) return null
        return primitive.content
    }

    private fun optionalNullableStringIfPresent(root: JsonObject, key: String): String? {
        if (!root.containsKey(key)) return null
        return optionalNullableString(root, key)
    }

    /** Required field which may explicitly be JSON null, but never omitted or malformed. */
    private fun optionalNullableString(root: JsonObject, key: String): String? {
        if (!root.containsKey(key)) throw AgentContractException("$key is missing")
        val element = root[key]
        if (element == JsonNull) return null
        val primitive = element as? JsonPrimitive
            ?: throw AgentContractException("$key must be a string or null")
        if (!primitive.isString) throw AgentContractException("$key must be a string or null")
        return primitive.content
    }

    private fun requiredBool(root: JsonObject, key: String): Boolean {
        val primitive = root[key] as? JsonPrimitive
            ?: throw AgentContractException("$key is missing")
        return runCatching { primitive.content.toBooleanStrict() }.getOrElse {
            throw AgentContractException("$key must be a boolean")
        }
    }

    private fun requiredInt(root: JsonObject, key: String): Int {
        val primitive = root[key] as? JsonPrimitive
            ?: throw AgentContractException("$key is missing")
        return runCatching { primitive.content.toInt() }.getOrElse {
            throw AgentContractException("$key must be an integer")
        }
    }

    private fun optionalLong(root: JsonObject, key: String): Long? {
        val primitive = root[key] as? JsonPrimitive ?: return null
        return runCatching { primitive.content.toLong() }.getOrNull()
    }
}
