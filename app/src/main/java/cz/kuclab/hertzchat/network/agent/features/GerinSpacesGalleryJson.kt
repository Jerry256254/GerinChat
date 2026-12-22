package cz.kuclab.hertzchat.network.agent.features

import cz.kuclab.hertzchat.network.agent.AgentContractException
import cz.kuclab.hertzchat.network.agent.parseAgentTimestamp
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonPrimitive

/**
 * JSON boundary for the spaces + gallery contract. Unknown fields are ignored;
 * required identity, pagination and URL fields are never guessed. Any space or
 * gallery URL that is not an HTTPS heygerin public URL rejects the whole
 * response instead of reaching the UI.
 */
object GerinSpacesGalleryJson {
    private val json = Json { ignoreUnknownKeys = true }

    /** GET /spaces -> {spaces:[...],total,limit,offset,hasMore}. */
    fun parseSpacePage(body: String): AgentSpacePage {
        val root = objectBody(body).let { it.obj("data") ?: it }
        val array = root["spaces"] as? JsonArray
            ?: throw AgentContractException("spaces is missing")
        val spaces = array.map { element ->
            val obj = element as? JsonObject
                ?: throw AgentContractException("Invalid space entry")
            parseSpace(obj)
        }
        val total = root.int("total") ?: throw AgentContractException("total is missing")
        val limit = root.int("limit") ?: throw AgentContractException("limit is missing")
        val offset = root.int("offset") ?: throw AgentContractException("offset is missing")
        val hasMore = root.bool("hasMore") ?: throw AgentContractException("hasMore is missing")
        if (total < 0 || limit <= 0 || offset < 0) {
            throw AgentContractException("Invalid space pagination metadata")
        }
        return AgentSpacePage(
            spaces = spaces,
            total = total,
            limit = limit,
            offset = offset,
            hasMore = hasMore,
        )
    }

    /** POST/GET/PATCH space responses wrap the resource as {space:{...}}. */
    fun parseSpaceWrapper(body: String): AgentSpace {
        val root = objectBody(body).let { it.obj("data") ?: it }
        val space = root.obj("space") ?: throw AgentContractException("space is missing")
        return parseSpace(space)
    }

    /** DELETE /spaces/<id> -> {deleted:true}; anything else is a contract failure. */
    fun parseDeleteResponse(body: String) {
        val root = objectBody(body).let { it.obj("data") ?: it }
        val deleted = root.bool("deleted") ?: throw AgentContractException("deleted is missing")
        if (!deleted) throw AgentContractException("Space was not deleted")
    }

    /** GET /gallery -> {total,spaces:[...],limit,offset}. Public and anonymous. */
    fun parseGalleryPage(body: String): AgentGalleryPage {
        val root = objectBody(body).let { it.obj("data") ?: it }
        val array = root["spaces"] as? JsonArray
            ?: throw AgentContractException("spaces is missing")
        val spaces = array.map { element ->
            val obj = element as? JsonObject
                ?: throw AgentContractException("Invalid gallery entry")
            parseGallerySpace(obj)
        }
        val total = root.int("total") ?: throw AgentContractException("total is missing")
        val limit = root.int("limit") ?: throw AgentContractException("limit is missing")
        val offset = root.int("offset") ?: throw AgentContractException("offset is missing")
        if (total < 0 || limit <= 0 || offset < 0) {
            throw AgentContractException("Invalid gallery pagination metadata")
        }
        return AgentGalleryPage(
            total = total,
            spaces = spaces,
            limit = limit,
            offset = offset,
        )
    }

    private fun parseSpace(source: JsonObject): AgentSpace {
        val id = source.string("id", "spaceId") ?: throw AgentContractException("Space id is missing")
        if (!isValidAgentSpaceId(id)) throw AgentContractException("Invalid space id")
        val created = source.timestamp("createdAt", "createdAtEpochMs") ?: 0L
        val updated = source.timestamp("updatedAt", "updatedAtEpochMs") ?: created
        return AgentSpace(
            id = id,
            name = source.string("name") ?: "",
            isPublic = source.bool("public") ?: true,
            createdAtEpochMs = created,
            updatedAtEpochMs = updated,
            url = source.validatedPublicUrl("url"),
            title = source.string("title"),
            description = source.string("description"),
            imageUrl = source.validatedPublicUrl("image", "imageUrl"),
        )
    }

    private fun parseGallerySpace(source: JsonObject): AgentGallerySpace {
        val id = source.string("id", "spaceId") ?: throw AgentContractException("Gallery space id is missing")
        if (!isValidAgentSpaceId(id)) throw AgentContractException("Invalid gallery space id")
        val created = source.timestamp("createdAt", "createdAtEpochMs") ?: 0L
        val updated = source.timestamp("updatedAt", "updatedAtEpochMs") ?: created
        return AgentGallerySpace(
            id = id,
            name = source.string("name") ?: "",
            title = source.string("title"),
            description = source.string("description"),
            imageUrl = source.validatedPublicUrl("image", "imageUrl"),
            url = source.validatedPublicUrl("url"),
            createdAtEpochMs = created,
            updatedAtEpochMs = updated,
        )
    }

    /** ISO-8601 or epoch value; null only when both forms are absent. */
    private fun JsonObject.timestamp(isoKey: String, epochKey: String): Long? {
        val iso = string(isoKey)
        val value = if (iso != null) {
            parseAgentTimestamp(iso)
        } else {
            long(epochKey) ?: return null
        }
        if (value < 0L) throw AgentContractException("Invalid space timestamp")
        return value
    }

    /** Returns the URL only when it is an HTTPS heygerin public URL; null when absent. */
    private fun JsonObject.validatedPublicUrl(vararg keys: String): String? {
        val value = string(*keys) ?: return null
        if (!isValidHeygerinPublicUrl(value)) {
            throw AgentContractException("Space URL is not an HTTPS heygerin public URL")
        }
        return value
    }

    private fun objectBody(body: String): JsonObject {
        val element = runCatching { json.parseToJsonElement(body) }.getOrElse {
            throw AgentContractException("Malformed JSON")
        }
        return element as? JsonObject ?: throw AgentContractException("Expected a JSON object")
    }

    private fun JsonObject.obj(vararg keys: String): JsonObject? {
        keys.forEach { key -> (this[key] as? JsonObject)?.let { return it } }
        return null
    }

    private fun JsonObject.string(vararg keys: String): String? {
        keys.forEach { key ->
            val element = this[key] as? JsonPrimitive ?: return@forEach
            // JsonNull is a JsonPrimitive whose content is the literal "null"; treat it as absent.
            if (element is JsonNull) return@forEach
            val value = runCatching { element.jsonPrimitive.content }.getOrNull() ?: return@forEach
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

    private fun JsonObject.int(vararg keys: String): Int? {
        val value = long(*keys) ?: return null
        if (value > Int.MAX_VALUE.toLong()) throw AgentContractException("Invalid ${keys.first()}")
        return value.toInt()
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
