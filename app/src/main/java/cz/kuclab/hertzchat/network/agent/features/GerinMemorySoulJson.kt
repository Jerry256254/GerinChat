package cz.kuclab.hertzchat.network.agent.features

import cz.kuclab.hertzchat.network.agent.AgentContractException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** JSON boundary for channel-v1 memory/soul documents. Required fields are never guessed. */
object GerinMemorySoulJson {
    private val json = Json { ignoreUnknownKeys = true }

    fun parseMemory(body: String): AgentMemoryDocument {
        val root = objectBody(body)
        val array = root["entries"] as? JsonArray
            ?: throw AgentContractException("Memory entries are missing")
        val entries = array.map { element ->
            val primitive = element as? JsonPrimitive
                ?: throw AgentContractException("Invalid memory entry")
            // JsonNull is a JsonPrimitive too; isString rejects it and any non-string.
            if (!primitive.isString) throw AgentContractException("Memory entry must be a string")
            primitive.content
        }
        return AgentMemoryDocument(
            entries = entries,
            version = requiredVersion(root),
            ready = requiredBool(root, "ready"),
        )
    }

    fun parseSoul(body: String): AgentSoulDocument {
        val root = objectBody(body)
        return AgentSoulDocument(
            text = requiredString(root, "text"),
            version = requiredVersion(root),
            ready = requiredBool(root, "ready"),
        )
    }

    /**
     * PUT /memory body: the entire list plus the version the edit is based on.
     * The live contract requires both fields; the version is never optional.
     */
    fun memoryPutBody(entries: List<String>, version: String): String =
        JsonObject(
            mapOf(
                "entries" to JsonArray(entries.map { JsonPrimitive(it) }),
                "version" to JsonPrimitive(version),
            ),
        ).toString()

    private fun requiredVersion(root: JsonObject): String {
        val value = requiredString(root, "version")
        if (!isValidMemorySoulVersion(value)) throw AgentContractException("Invalid document version")
        return value
    }

    private fun requiredString(root: JsonObject, key: String): String {
        val primitive = root[key] as? JsonPrimitive
            ?: throw AgentContractException("$key is missing")
        if (!primitive.isString) throw AgentContractException("$key must be a string")
        return primitive.content
    }

    private fun requiredBool(root: JsonObject, key: String): Boolean {
        val primitive = root[key] as? JsonPrimitive
            ?: throw AgentContractException("$key is missing")
        return runCatching { primitive.content.toBooleanStrict() }.getOrElse {
            throw AgentContractException("$key must be a boolean")
        }
    }

    private fun objectBody(body: String): JsonObject {
        val element = runCatching { json.parseToJsonElement(body) }.getOrElse {
            throw AgentContractException("Malformed JSON")
        }
        return element as? JsonObject ?: throw AgentContractException("Expected a JSON object")
    }
}
