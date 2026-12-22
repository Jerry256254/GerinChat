package cz.kuclab.hertzchat.network.agent.features

import cz.kuclab.hertzchat.network.agent.AgentContractException
import cz.kuclab.hertzchat.network.agent.parseAgentTimestamp
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonPrimitive

/** JSON boundary for the tenant Files API. Unknown fields are ignored; required fields are not guessed. */
object GerinFilesJson {
    private val json = Json { ignoreUnknownKeys = true }

    /** List200: {files:[...],total,limit,offset,hasMore,usedBytes,quotaBytes}. */
    fun parseList(body: String): AgentFilePage {
        val root = objectBody(body).let { it.obj("data") ?: it }
        val array = root["files"] as? JsonArray ?: throw AgentContractException("files is missing")
        val files = array.map { element ->
            val obj = element as? JsonObject ?: throw AgentContractException("Invalid file entry")
            parseFile(obj)
        }
        val total = root.long("total") ?: throw AgentContractException("total is missing")
        val limit = root.long("limit") ?: throw AgentContractException("limit is missing")
        val offset = root.long("offset") ?: throw AgentContractException("offset is missing")
        val hasMore = root.bool("hasMore") ?: throw AgentContractException("hasMore is missing")
        val usedBytes = root.long("usedBytes") ?: throw AgentContractException("usedBytes is missing")
        val quotaBytes = root.long("quotaBytes") ?: throw AgentContractException("quotaBytes is missing")
        if (total < 0L || total > Int.MAX_VALUE.toLong() ||
            limit !in 1L..GerinFilesContract.MAX_LIMIT.toLong() ||
            offset < 0L || offset > Int.MAX_VALUE.toLong() ||
            usedBytes < 0L || quotaBytes <= 0L ||
            files.size.toLong() > limit
        ) {
            throw AgentContractException("Invalid files page metadata")
        }
        return AgentFilePage(
            files = files,
            total = total.toInt(),
            limit = limit.toInt(),
            offset = offset.toInt(),
            hasMore = hasMore,
            usedBytes = usedBytes,
            quotaBytes = quotaBytes,
        )
    }

    /** Upload201 and meta200 both wrap the file object as {"file": {...}}. */
    fun parseFileWrapper(body: String): AgentFileMeta {
        val root = objectBody(body).let { it.obj("data") ?: it }
        val file = root.obj("file") ?: throw AgentContractException("file is missing")
        return parseFile(file)
    }

    /** Delete200 must confirm {"deleted": true}; anything else is a contract violation. */
    fun parseDelete(body: String) {
        val root = objectBody(body).let { it.obj("data") ?: it }
        val deleted = root.bool("deleted") ?: throw AgentContractException("deleted is missing")
        if (!deleted) throw AgentContractException("Delete was not confirmed")
    }

    /** One file object: {id,filename,mime,sizeBytes,checksum,createdAt}. */
    fun parseFile(obj: JsonObject): AgentFileMeta {
        val id = obj.string("id") ?: throw AgentContractException("File id is missing")
        if (!isValidAgentFileId(id)) throw AgentContractException("Invalid file id")
        val filename = obj.string("filename") ?: throw AgentContractException("filename is missing")
        val mime = obj.string("mime") ?: "application/octet-stream"
        val sizeBytes = obj.long("sizeBytes") ?: throw AgentContractException("sizeBytes is missing")
        if (sizeBytes < 0L) throw AgentContractException("Invalid file size")
        val checksumValue = obj.string("checksum")
        val checksum = if (checksumValue == null) {
            null
        } else {
            // Checksums are validated as sha256 hex whenever the server sends one.
            if (!isValidSha256Hex(checksumValue)) throw AgentContractException("Invalid file checksum")
            checksumValue.lowercase()
        }
        val createdAt = obj.string("createdAt") ?: throw AgentContractException("createdAt is missing")
        val createdAtEpochMs = parseAgentTimestamp(createdAt)
        if (createdAtEpochMs < 0L) throw AgentContractException("Invalid file timestamp")
        return AgentFileMeta(
            id = id,
            filename = filename,
            mime = mime,
            sizeBytes = sizeBytes,
            checksum = checksum,
            createdAtEpochMs = createdAtEpochMs,
        )
    }

    private fun objectBody(body: String): JsonObject {
        val element = runCatching { json.parseToJsonElement(body) }.getOrElse {
            throw AgentContractException("Malformed JSON body")
        }
        return element as? JsonObject ?: throw AgentContractException("Expected a JSON object")
    }

    private fun JsonObject.obj(key: String): JsonObject? = this[key] as? JsonObject

    private fun JsonObject.string(vararg keys: String): String? {
        keys.forEach { key ->
            val element = this[key] as? JsonPrimitive ?: return@forEach
            // JsonNull is a JsonPrimitive whose content is the literal "null"; treat it as absent.
            if (element is JsonNull) return@forEach
            val value = element.content
            if (value.isNotBlank()) return value
        }
        return null
    }

    private fun JsonObject.long(vararg keys: String): Long? {
        keys.forEach { key ->
            val value = (this[key] as? JsonPrimitive)?.let { primitive ->
                runCatching { primitive.jsonPrimitive.content.toLong() }.getOrNull()
            }
            if (value != null) return value
        }
        return null
    }

    private fun JsonObject.bool(vararg keys: String): Boolean? {
        keys.forEach { key ->
            val value = (this[key] as? JsonPrimitive)?.let { primitive ->
                runCatching { primitive.jsonPrimitive.content.toBooleanStrict() }.getOrNull()
            }
            if (value != null) return value
        }
        return null
    }
}
