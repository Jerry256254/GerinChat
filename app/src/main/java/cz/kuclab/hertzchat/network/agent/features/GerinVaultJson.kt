package cz.kuclab.hertzchat.network.agent.features

import cz.kuclab.hertzchat.network.agent.AgentContractException
import cz.kuclab.hertzchat.network.agent.parseAgentTimestamp
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonPrimitive

/** JSON boundary for the vault channel-v1. Unknown fields are ignored; security fields are not guessed. */
object GerinVaultJson {
    private val json = Json { ignoreUnknownKeys = true }

    fun parseUnlock(body: String): VaultUnlockResult {
        val root = objectBody(body)
        rejectPasswordFields(root)
        val source = root.obj("data") ?: root
        val token = source.string("vaultToken", "vault_token")
            ?: throw AgentContractException("vaultToken is missing")
        val expiresIn = source.long("expiresIn", "expires_in")
            ?: throw AgentContractException("expiresIn is missing")
        if (token.isBlank() || expiresIn <= 0L) {
            throw AgentContractException("Invalid vault unlock response")
        }
        val expiresAt = source.string("expiresAt", "expires_at")?.let { parseAgentTimestamp(it) }
        return VaultUnlockResult(
            vaultToken = token,
            expiresInSeconds = expiresIn,
            expiresAtEpochMs = expiresAt,
        )
    }

    fun parseCredentials(body: String): List<VaultCredentialMetadata> {
        val root = objectBody(body)
        // Metadata only: a password-shaped field anywhere in the payload is a
        // contract violation, not something to silently drop.
        rejectPasswordFields(root)
        val source = root.obj("data") ?: root
        val array = source["credentials"] as? JsonArray
            ?: throw AgentContractException("credentials is missing")
        return array.map { element ->
            val obj = element as? JsonObject
                ?: throw AgentContractException("Invalid vault credential")
            val id = obj.string("id")
                ?: throw AgentContractException("Credential id is missing")
            if (!isValidVaultCredentialId(id)) {
                throw AgentContractException("Invalid vault credential id")
            }
            val origin = obj.string("origin")
                ?: throw AgentContractException("Credential origin is missing")
            if (!isValidVaultOrigin(origin)) {
                throw AgentContractException("Invalid vault credential origin")
            }
            val always = obj.bool("always")
                ?: throw AgentContractException("Credential always flag is missing")
            val paused = obj.bool("automaticPaused", "automatic_paused")
                ?: throw AgentContractException("Credential automaticPaused flag is missing")
            VaultCredentialMetadata(
                id = id,
                origin = origin,
                label = obj.string("label"),
                username = obj.string("username"),
                always = always,
                automaticPaused = paused,
            )
        }
    }

    fun parseCreatedId(body: String): String {
        val root = objectBody(body)
        rejectPasswordFields(root)
        val source = root.obj("data") ?: root
        val id = source.string("id")
            ?: throw AgentContractException("Created credential id is missing")
        if (!isValidVaultCredentialId(id)) {
            throw AgentContractException("Invalid created credential id")
        }
        return id
    }

    fun parseDeleted(body: String) {
        val root = objectBody(body)
        rejectPasswordFields(root)
        val source = root.obj("data") ?: root
        if (source.bool("deleted") != true) {
            throw AgentContractException("Vault delete was not confirmed")
        }
    }

    fun parseRevoked(body: String) {
        val root = objectBody(body)
        rejectPasswordFields(root)
        val source = root.obj("data") ?: root
        if (source.bool("revoked") != true) {
            throw AgentContractException("Vault revoke was not confirmed")
        }
    }

    /** Recursive: no password-shaped key may hide at any depth of a metadata payload. */
    private fun rejectPasswordFields(element: JsonElement) {
        when (element) {
            is JsonObject -> {
                if (element.keys.any { it.contains("password", ignoreCase = true) }) {
                    throw AgentContractException("Vault metadata must never contain password fields")
                }
                element.values.forEach { rejectPasswordFields(it) }
            }
            is JsonArray -> element.forEach { rejectPasswordFields(it) }
            else -> Unit
        }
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
