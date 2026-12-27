package cz.kuclab.hertzchat.network.agent.account

import cz.kuclab.hertzchat.network.agent.AgentContractException
import cz.kuclab.hertzchat.network.agent.parseAgentTimestamp
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

data class AccountTodoItem(
    val id: String,
    val text: String,
    val status: String,
    val createdAtEpochMs: Long? = null,
    val due: String? = null,
    val note: String? = null,
    val doneAtEpochMs: Long? = null,
) {
    val done: Boolean get() = status == "done"
}

data class AccountTodoList(
    val id: String,
    val items: List<AccountTodoItem>,
) {
    val openCount: Int get() = items.count { !it.done }
    val doneCount: Int get() = items.count { it.done }
}

data class AccountTodos(
    val user: AccountTodoList,
    val agent: AccountTodoList,
)

/** Read-only parser for GET /account/todos. Unknown fields are ignored. */
object GerinTodosJson {
    private val json = Json { ignoreUnknownKeys = true }
    private const val MAX_ITEMS = 500
    private const val MAX_ID = 128
    private const val MAX_TEXT = 4_000
    private const val MAX_NOTE = 4_000
    private const val MAX_DUE = 64

    fun parseTodos(body: String): AccountTodos {
        val root = objectBody(body)
        val collected = linkedMapOf<String, MutableList<AccountTodoItem>>()
        collected["user"] = mutableListOf()
        collected["agent"] = mutableListOf()

        when {
            root["lists"] is JsonArray -> parseListArray(root["lists"] as JsonArray, collected)
            root["todos"] is JsonArray -> parseItems(root["todos"] as JsonArray, defaultList = null, collected)
            root["user"] != null || root["agent"] != null -> {
                parseNamedList(root, "user", collected)
                parseNamedList(root, "agent", collected)
            }
            else -> throw AgentContractException("Todo lists are missing")
        }

        return AccountTodos(
            user = AccountTodoList("user", collected.getValue("user")),
            agent = AccountTodoList("agent", collected.getValue("agent")),
        )
    }

    private fun parseListArray(
        array: JsonArray,
        collected: MutableMap<String, MutableList<AccountTodoItem>>,
    ) {
        if (array.size > 16) throw AgentContractException("Too many todo lists")
        array.forEach { element ->
            val obj = element as? JsonObject ?: throw AgentContractException("Invalid todo list")
            val id = normalizeListId(obj.string("id", "listId", "list_id", "owner") ?: return@forEach)
                ?: return@forEach
            val items = obj["items"] as? JsonArray
                ?: obj["todos"] as? JsonArray
                ?: JsonArray(emptyList())
            parseItems(items, id, collected)
        }
    }

    private fun parseNamedList(
        root: JsonObject,
        key: String,
        collected: MutableMap<String, MutableList<AccountTodoItem>>,
    ) {
        val element = root[key] ?: return
        if (element is JsonNull) return
        when (element) {
            is JsonArray -> parseItems(element, key, collected)
            is JsonObject -> {
                val items = element["items"] as? JsonArray
                    ?: element["todos"] as? JsonArray
                    ?: JsonArray(emptyList())
                parseItems(items, key, collected)
            }
            else -> throw AgentContractException("Invalid $key todo list")
        }
    }

    private fun parseItems(
        array: JsonArray,
        defaultList: String?,
        collected: MutableMap<String, MutableList<AccountTodoItem>>,
    ) {
        if (array.size > MAX_ITEMS) throw AgentContractException("Too many todo items")
        array.forEach { element ->
            val obj = element as? JsonObject ?: throw AgentContractException("Invalid todo item")
            val listId = normalizeListId(
                obj.string("listId", "list_id", "list", "owner") ?: defaultList.orEmpty(),
            ) ?: return@forEach
            val item = parseItem(obj)
            val bucket = collected.getOrPut(listId) { mutableListOf() }
            if (bucket.any { it.id == item.id }) throw AgentContractException("Duplicate todo id")
            bucket += item
            if (bucket.size > MAX_ITEMS) throw AgentContractException("Too many todo items")
        }
    }

    private fun parseItem(obj: JsonObject): AccountTodoItem {
        val id = obj.requiredString("id", MAX_ID)
        val text = obj.requiredString("text", MAX_TEXT, allowBlank = true)
        val statusRaw = obj.string("status")?.lowercase()
        val doneFlag = obj.bool("done")
        val status = when {
            statusRaw == "done" || statusRaw == "complete" || statusRaw == "completed" -> "done"
            statusRaw == "open" || statusRaw == "todo" || statusRaw == "pending" -> "open"
            doneFlag == true -> "done"
            doneFlag == false -> "open"
            statusRaw == null -> "open"
            else -> throw AgentContractException("Invalid todo status")
        }
        val due = obj.string("due", "dueAt", "due_at")?.takeIf { it.length <= MAX_DUE }
        val note = obj.string("note", "notes")?.takeIf { it.length <= MAX_NOTE }
        return AccountTodoItem(
            id = id,
            text = text,
            status = status,
            createdAtEpochMs = obj.timestamp("createdAt", "created_at"),
            due = due,
            note = note,
            doneAtEpochMs = obj.timestamp("doneAt", "done_at"),
        )
    }

    private fun normalizeListId(value: String): String? = when (value.lowercase()) {
        "user", "your", "yours" -> "user"
        "agent", "gerin" -> "agent"
        else -> null
    }

    private fun objectBody(body: String): JsonObject {
        val element = runCatching { json.parseToJsonElement(body) }.getOrElse {
            throw AgentContractException("Malformed JSON")
        }
        return when (element) {
            is JsonObject -> element
            is JsonArray -> JsonObject(mapOf("lists" to element))
            else -> throw AgentContractException("Expected a JSON object")
        }
    }

    private fun JsonObject.string(vararg keys: String): String? {
        keys.forEach { key ->
            val primitive = this[key] as? JsonPrimitive ?: return@forEach
            if (primitive == JsonNull) return@forEach
            val value = runCatching { primitive.content }.getOrNull()?.trim() ?: return@forEach
            if (value.isNotEmpty()) return value
        }
        return null
    }

    private fun JsonObject.bool(key: String): Boolean? {
        val primitive = this[key] as? JsonPrimitive ?: return null
        return when (primitive.content.lowercase()) {
            "true", "1" -> true
            "false", "0" -> false
            else -> null
        }
    }

    private fun JsonObject.requiredString(key: String, max: Int, allowBlank: Boolean = false): String {
        val primitive = this[key] as? JsonPrimitive
            ?: throw AgentContractException("$key is missing")
        val value = primitive.content
        if ((!allowBlank && value.isBlank()) || value.length > max || value.any { it == '\u0000' }) {
            throw AgentContractException("Invalid $key")
        }
        return value
    }

    private fun JsonObject.timestamp(vararg keys: String): Long? {
        keys.forEach { key ->
            val primitive = this[key] as? JsonPrimitive ?: return@forEach
            if (primitive == JsonNull) return@forEach
            val raw = primitive.content
            if (raw.isBlank()) return@forEach
            return runCatching { parseAgentTimestamp(raw) }.getOrNull()
                ?: throw AgentContractException("Invalid $key")
        }
        return null
    }
}
