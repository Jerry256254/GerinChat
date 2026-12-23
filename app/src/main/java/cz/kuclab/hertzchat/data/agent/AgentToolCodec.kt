package cz.kuclab.hertzchat.data.agent

import cz.kuclab.hertzchat.network.agent.AgentContractException
import cz.kuclab.hertzchat.network.agent.AgentTool
import cz.kuclab.hertzchat.network.agent.isValidAgentToolSelection
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonPrimitive

/**
 * Local JSON codec for structured composer tools stored in Room toolsJson
 * columns. Tools never hide inside attachment JSON. Decoding is fail-closed:
 * malformed or invalid selections throw instead of being guessed.
 */
object AgentToolCodec {
    private val json = Json { ignoreUnknownKeys = true }

    fun encode(tools: List<AgentTool>): String {
        if (!isValidAgentToolSelection(tools)) throw AgentContractException("Invalid local tool selection")
        return JsonArray(
            tools.map { tool ->
                JsonObject(
                    buildMap {
                        put("type", JsonPrimitive(tool.type))
                        put("name", JsonPrimitive(tool.name))
                        if (tool.id != null) put("id", JsonPrimitive(tool.id))
                    },
                )
            },
        ).toString()
    }

    fun decode(value: String): List<AgentTool> = runCatching {
        val array = json.parseToJsonElement(value) as? JsonArray
            ?: throw AgentContractException("Expected a local tool array")
        val tools = array.map { element ->
            val obj = element as? JsonObject ?: throw AgentContractException("Invalid local tool")
            AgentTool(
                type = obj.string("type") ?: throw AgentContractException("Local tool type is missing"),
                name = obj.string("name") ?: throw AgentContractException("Local tool name is missing"),
                id = obj.string("id"),
            )
        }
        if (!isValidAgentToolSelection(tools)) throw AgentContractException("Invalid local tool selection")
        tools
    }.getOrElse { throw AgentContractException("Invalid local tool metadata") }

    private fun JsonObject.string(key: String): String? {
        val primitive = this[key] as? JsonPrimitive ?: return null
        if (primitive == JsonNull) return null
        return runCatching { primitive.jsonPrimitive.content }.getOrNull()
            ?.takeIf { it.isNotBlank() }
    }
}
