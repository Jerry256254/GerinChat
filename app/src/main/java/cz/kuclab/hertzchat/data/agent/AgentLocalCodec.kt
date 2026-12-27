package cz.kuclab.hertzchat.data.agent

import cz.kuclab.hertzchat.data.db.AgentMessageEntity
import cz.kuclab.hertzchat.network.agent.AgentAttachment
import cz.kuclab.hertzchat.network.agent.AgentContractException
import cz.kuclab.hertzchat.network.agent.AgentDeliveryState
import cz.kuclab.hertzchat.network.agent.AgentMessage
import cz.kuclab.hertzchat.network.agent.AgentOutgoingAttachment
import cz.kuclab.hertzchat.network.agent.features.isValidSha256Hex
import cz.kuclab.hertzchat.network.agent.normalizeAgentMimeType
import cz.kuclab.hertzchat.network.agent.resolveAgentAttachmentMimeType
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** Version-tolerant local JSON for attachment metadata and retryable outbox rows. */
object AgentLocalCodec {
    private val json = Json { ignoreUnknownKeys = true }

    fun encodeAttachments(attachments: List<AgentAttachment>): String = JsonArray(
        attachments.map { item ->
            JsonObject(
                buildMap {
                    put("attachmentId", JsonPrimitive(item.attachmentId))
                    put("fileName", JsonPrimitive(item.fileName))
                    put("mimeType", JsonPrimitive(item.mimeType))
                    put("sizeBytes", JsonPrimitive(item.sizeBytes))
                    if (item.localPath != null) put("localPath", JsonPrimitive(item.localPath))
                    if (item.checksum != null) put("checksum", JsonPrimitive(item.checksum))
                },
            )
        },
    ).toString()

    fun decodeAttachments(value: String): List<AgentAttachment> = runCatching {
        val array = json.parseToJsonElement(value) as? JsonArray
            ?: throw AgentContractException("Expected a local attachment array")
        array.map { element ->
            val obj = element as? JsonObject ?: throw AgentContractException("Invalid local attachment")
            val id = obj.string("attachmentId") ?: throw AgentContractException("Local attachment id is missing")
            AgentAttachment(
                attachmentId = id,
                fileName = obj.string("fileName") ?: "attachment",
                mimeType = obj.string("mimeType") ?: "application/octet-stream",
                sizeBytes = obj.long("sizeBytes") ?: 0L,
                localPath = obj.string("localPath"),
                checksum = obj.string("checksum")?.let { value ->
                    if (!isValidSha256Hex(value)) {
                        throw AgentContractException("Invalid local attachment checksum")
                    }
                    value.lowercase()
                },
            )
        }
    }.getOrElse { throw AgentContractException("Invalid local attachment metadata") }

    /** Keep canonical metadata with an unambiguous one-to-one local file mapping. */
    fun mergeReceiptAttachments(
        receipt: List<AgentAttachment>,
        local: List<AgentAttachment>,
    ): List<AgentAttachment> {
        if (receipt.size != local.size) throw AgentContractException("Receipt attachment count mismatch")
        if (receipt.map { it.attachmentId }.distinct().size != receipt.size ||
            local.map { it.attachmentId }.distinct().size != local.size
        ) {
            throw AgentContractException("Duplicate attachment id")
        }
        val assignments = arrayOfNulls<Int>(receipt.size)
        val usedLocal = mutableSetOf<Int>()
        // Reserve exact id matches first so an earlier fallback cannot steal one.
        receipt.forEachIndexed { index, remote ->
            val exact = local.indexOfFirst { it.attachmentId == remote.attachmentId }
            if (exact >= 0) {
                assignments[index] = exact
                usedLocal += exact
            }
        }
        receipt.forEachIndexed { index, remote ->
            if (assignments[index] != null) return@forEachIndexed
            val candidates = local.indices.filter { candidate ->
                candidate !in usedLocal && receiptMetadataMatches(remote, local[candidate])
            }
            if (candidates.size != 1) throw AgentContractException("Ambiguous attachment mapping")
            assignments[index] = candidates.single()
            usedLocal += candidates.single()
        }
        return receipt.mapIndexed { index, remote ->
            val localMatch = local[assignments[index]!!]
            if (!receiptMetadataMatches(remote, localMatch)) {
                throw AgentContractException("Receipt attachment metadata mismatch")
            }
            val canonicalName = remote.fileName.takeIf { it.isNotBlank() && it != "attachment" }
                ?: localMatch.fileName
            val canonicalSize = remote.sizeBytes.takeIf { it > 0L } ?: localMatch.sizeBytes
            remote.copy(
                fileName = canonicalName,
                mimeType = resolvedReceiptMime(remote, localMatch, canonicalName),
                sizeBytes = canonicalSize,
                localPath = localMatch.localPath,
                checksum = localMatch.checksum,
            )
        }
    }

    private fun receiptMetadataMatches(remote: AgentAttachment, local: AgentAttachment): Boolean {
        if (remote.sizeBytes < 0L || local.sizeBytes < 0L) return false
        val remoteSize = remote.sizeBytes.takeIf { it > 0L } ?: local.sizeBytes
        if (remoteSize != local.sizeBytes) return false
        val remoteName = remote.fileName.takeIf { it.isNotBlank() && it != "attachment" }
            ?: local.fileName
        return resolvedReceiptMime(remote, local, remoteName) ==
            resolveAgentAttachmentMimeType(local.fileName, local.mimeType)
    }

    /** Only octet-stream/missing metadata may inherit from the validated local upload. */
    private fun resolvedReceiptMime(
        remote: AgentAttachment,
        local: AgentAttachment,
        canonicalName: String,
    ): String {
        val declared = normalizeAgentMimeType(remote.mimeType)
        if (declared != "application/octet-stream") return declared
        val resolved = resolveAgentAttachmentMimeType(canonicalName, declared)
        return if (resolved == "application/octet-stream") {
            resolveAgentAttachmentMimeType(local.fileName, local.mimeType)
        } else {
            resolved
        }
    }

    fun encodeOutgoing(attachments: List<AgentOutgoingAttachment>): String = JsonArray(
        attachments.map { item ->
            JsonObject(
                buildMap {
                    put("clientUploadId", JsonPrimitive(item.clientUploadId))
                    put("path", JsonPrimitive(item.path))
                    put("fileName", JsonPrimitive(item.fileName))
                    put("mimeType", JsonPrimitive(item.mimeType))
                    put("sizeBytes", JsonPrimitive(item.sizeBytes))
                    if (item.attachmentId != null) put("attachmentId", JsonPrimitive(item.attachmentId))
                },
            )
        },
    ).toString()

    fun decodeOutgoing(value: String): List<AgentOutgoingAttachment> = runCatching {
        val array = json.parseToJsonElement(value) as? JsonArray
            ?: throw AgentContractException("Expected a local attachment array")
        array.map { element ->
            val obj = element as? JsonObject ?: throw AgentContractException("Invalid local outbox attachment")
            val clientUploadId = obj.string("clientUploadId") ?: throw AgentContractException("Local upload id is missing")
            val path = obj.string("path") ?: throw AgentContractException("Local upload path is missing")
            AgentOutgoingAttachment(
                clientUploadId = clientUploadId,
                path = path,
                fileName = obj.string("fileName") ?: "attachment",
                mimeType = obj.string("mimeType") ?: "application/octet-stream",
                sizeBytes = obj.long("sizeBytes") ?: 0L,
                attachmentId = obj.string("attachmentId"),
            )
        }
    }.getOrElse { throw AgentContractException("Invalid local outbox metadata") }

    fun AgentMessageEntity.toModel(): AgentMessage = AgentMessage(
        linkId = linkId,
        messageId = messageId,
        clientMessageId = clientMessageId,
        sourceLinkId = sourceLinkId,
        seq = seq,
        fromMe = fromMe,
        text = text,
        createdAtEpochMs = timestamp,
        revision = revision,
        replyToOrigin = replyToOrigin,
        deleted = deleted,
        archived = archived,
        deliveryState = runCatching { AgentDeliveryState.valueOf(deliveryState) }
            .getOrDefault(AgentDeliveryState.FAILED),
        attachments = decodeAttachments(attachmentsJson),
        tools = AgentToolCodec.decode(toolsJson),
        contentJson = contentJson,
        spacesJson = spacesJson,
        handoverJson = handoverJson,
        isFinal = isFinal,
    )

    fun AgentMessage.toEntity(): AgentMessageEntity = AgentMessageEntity(
        linkId = linkId,
        messageId = messageId,
        clientMessageId = clientMessageId,
        sourceLinkId = sourceLinkId,
        seq = seq,
        fromMe = fromMe,
        text = text,
        timestamp = createdAtEpochMs,
        revision = revision,
        replyToOrigin = replyToOrigin,
        deleted = deleted,
        archived = archived,
        deliveryState = deliveryState.name,
        attachmentsJson = encodeAttachments(attachments),
        toolsJson = AgentToolCodec.encode(tools),
        contentJson = contentJson,
        spacesJson = spacesJson,
        handoverJson = handoverJson,
        isFinal = isFinal,
    )

    private fun JsonObject.string(key: String): String? {
        val primitive = this[key] as? JsonPrimitive ?: return null
        if (primitive == JsonNull) return null
        return runCatching { primitive.jsonPrimitive.content }.getOrNull()
            ?.takeIf { it.isNotBlank() }
    }

    private fun JsonObject.long(key: String): Long? =
        (this[key] as? JsonPrimitive)?.let { runCatching { it.jsonPrimitive.content.toLong() }.getOrNull() }
}
