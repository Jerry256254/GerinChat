package cz.kuclab.hertzchat.network.agent.account

import cz.kuclab.hertzchat.network.agent.AgentContractException
import java.util.Base64
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

data class AccountBrowserStatus(
    val active: Boolean,
    val url: String? = null,
    val session: String? = null,
    val lastUsed: String? = null,
    val pendingLogin: Boolean = false,
    val status: String? = null,
)

data class AccountBrowserTab(
    val index: Int,
    val title: String? = null,
    val url: String? = null,
)

data class AccountBrowserTabs(
    val tabs: List<AccountBrowserTab>,
    val activeIndex: Int,
)

object GerinBrowserJson {
    private val json = Json { ignoreUnknownKeys = true }
    private const val MAX_TABS = 32
    private const val MAX_TEXT = 2_048

    fun parseStatus(body: String): AccountBrowserStatus {
        val root = objectBody(body)
        return AccountBrowserStatus(
            active = root.bool("active") ?: false,
            url = root.string("url")?.take(MAX_TEXT),
            session = root.string("session")?.take(128),
            lastUsed = root.string("lastUsed", "last_used")?.take(64),
            pendingLogin = root.bool("pendingLogin", "pending_login") ?: false,
            status = root.string("status")?.take(128),
        )
    }

    fun parseTabs(body: String): AccountBrowserTabs {
        val root = objectBody(body)
        val array = root["tabs"] as? JsonArray ?: JsonArray(emptyList())
        if (array.size > MAX_TABS) throw AgentContractException("Too many browser tabs")
        val tabs = array.mapIndexed { index, element ->
            val obj = element as? JsonObject
            val primitiveUrl = (element as? JsonPrimitive)?.takeIf { it.isString }?.content?.trim()
            AccountBrowserTab(
                index = obj?.int("index") ?: index,
                title = obj?.string("title", "name")?.take(MAX_TEXT),
                url = (obj?.string("url") ?: primitiveUrl)?.take(MAX_TEXT),
            )
        }
        val active = root.int("activeIndex", "active_index") ?: 0
        return AccountBrowserTabs(tabs = tabs, activeIndex = active.coerceAtLeast(0))
    }

    fun parseJpegFromJson(body: String): ByteArray? {
        val root = objectBody(body)
        val encoded = root.string("imageBase64", "image_base64", "jpeg") ?: return null
        return runCatching { Base64.getDecoder().decode(encoded) }.getOrNull()
            ?.takeIf { it.isNotEmpty() }
    }

    fun inputBody(
        type: String,
        session: String,
        x: Double? = null,
        y: Double? = null,
        text: String? = null,
        key: String? = null,
        dy: Int? = null,
    ): String = JsonObject(
        buildMap {
            put("type", JsonPrimitive(type))
            put("session", JsonPrimitive(session))
            if (x != null) put("x", JsonPrimitive(x))
            if (y != null) put("y", JsonPrimitive(y))
            if (text != null) put("text", JsonPrimitive(text))
            if (key != null) put("key", JsonPrimitive(key))
            if (dy != null) put("dy", JsonPrimitive(dy))
        },
    ).toString()

    fun handoverBody(request: String, action: String): String = JsonObject(
        mapOf(
            "request" to JsonPrimitive(request),
            "action" to JsonPrimitive(action),
        ),
    ).toString()

    fun tabBody(action: String, index: Int, session: String): String = JsonObject(
        mapOf(
            "action" to JsonPrimitive(action),
            "index" to JsonPrimitive(index),
            "session" to JsonPrimitive(session),
        ),
    ).toString()

    private fun objectBody(body: String): JsonObject {
        val element = runCatching { json.parseToJsonElement(body) }.getOrElse {
            throw AgentContractException("Malformed JSON")
        }
        return element as? JsonObject ?: throw AgentContractException("Expected a JSON object")
    }

    private fun JsonObject.string(vararg keys: String): String? {
        keys.forEach { key ->
            val primitive = this[key] as? JsonPrimitive ?: return@forEach
            if (primitive == JsonNull) return@forEach
            val value = runCatching { primitive.content }.getOrNull()?.trim().orEmpty()
            if (value.isNotEmpty()) return value
        }
        return null
    }

    private fun JsonObject.bool(vararg keys: String): Boolean? {
        keys.forEach { key ->
            val primitive = this[key] as? JsonPrimitive ?: return@forEach
            return when (primitive.content.lowercase()) {
                "true", "1" -> true
                "false", "0" -> false
                else -> null
            }
        }
        return null
    }

    private fun JsonObject.int(vararg keys: String): Int? {
        keys.forEach { key ->
            val primitive = this[key] as? JsonPrimitive ?: return@forEach
            primitive.content.toIntOrNull()?.let { return it }
        }
        return null
    }
}
