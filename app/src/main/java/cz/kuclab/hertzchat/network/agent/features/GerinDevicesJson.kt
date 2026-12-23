package cz.kuclab.hertzchat.network.agent.features

import cz.kuclab.hertzchat.network.agent.AgentContractException
import java.time.Instant
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** Strict JSON boundary for connected-device metadata; tokens are never accepted here. */
object GerinDevicesJson {
    private val json = Json { ignoreUnknownKeys = true }

    fun parseList(body: String): List<AgentDeviceLink> {
        val root = objectBody(body)
        val array = root["links"] as? JsonArray
            ?: throw AgentContractException("Links array is missing")
        if (array.size > GerinDevicesContract.MAX_LINKS) {
            throw AgentContractException("Too many device links")
        }
        val links = array.map { element ->
            val obj = element as? JsonObject
                ?: throw AgentContractException("Invalid device link")
            parseLink(obj)
        }
        if (links.map { it.linkId }.distinct().size != links.size) {
            throw AgentContractException("Duplicate device link id")
        }
        if (links.count { it.current } > 1) {
            throw AgentContractException("Multiple current device links")
        }
        return links
    }

    fun parseRevoke(body: String, expectedLinkId: String): AgentDeviceRevokeResult {
        val root = objectBody(body)
        if (requiredBool(root, "revoked") != true) {
            throw AgentContractException("Device revoke was not confirmed")
        }
        val linkId = requiredString(root, "linkId")
        if (linkId != expectedLinkId) throw AgentContractException("Device revoke id mismatch")
        return AgentDeviceRevokeResult(
            linkId = linkId,
            alreadyRevoked = requiredBool(root, "alreadyRevoked"),
        )
    }

    private fun parseLink(root: JsonObject): AgentDeviceLink {
        val linkId = requiredString(root, "linkId")
        if (!isValidDeviceLinkId(linkId)) throw AgentContractException("Invalid device link id")
        val deviceName = requiredString(root, "deviceName")
        val appVersion = requiredString(root, "appVersion")
        if (deviceName.isBlank() || deviceName.length > 160 || deviceName.any { it.isISOControl() } ||
            appVersion.isBlank() || appVersion.length > 80 || appVersion.any { it.isISOControl() }
        ) {
            throw AgentContractException("Invalid device metadata")
        }
        val scopeArray = root["scopes"] as? JsonArray
            ?: throw AgentContractException("Device scopes are missing")
        if (scopeArray.size > 32) throw AgentContractException("Too many device scopes")
        val scopes = scopeArray.mapTo(linkedSetOf()) { element ->
            val primitive = element as? JsonPrimitive
                ?: throw AgentContractException("Invalid device scope")
            if (!primitive.isString) throw AgentContractException("Invalid device scope")
            val scope = primitive.content
            if (scope.isBlank() || scope.length > 128 || scope.any { it.isISOControl() }) {
                throw AgentContractException("Invalid device scope")
            }
            scope
        }
        if (scopes.size != scopeArray.size) throw AgentContractException("Duplicate device scope")
        return AgentDeviceLink(
            linkId = linkId,
            deviceName = deviceName,
            appVersion = appVersion,
            scopes = scopes,
            createdAtEpochMs = requiredTimestamp(root, "createdAt"),
            lastSeenAtEpochMs = requiredTimestamp(root, "lastSeenAt"),
            revokedAtEpochMs = optionalTimestamp(root, "revokedAt"),
            current = requiredBool(root, "current"),
        )
    }

    private fun requiredTimestamp(root: JsonObject, key: String): Long {
        val value = requiredString(root, key)
        return parseTimestamp(value, key)
    }

    private fun optionalTimestamp(root: JsonObject, key: String): Long? {
        val element = root[key] ?: throw AgentContractException("$key is missing")
        if (element == JsonNull) return null
        val primitive = element as? JsonPrimitive
            ?: throw AgentContractException("$key must be a string or null")
        if (!primitive.isString) throw AgentContractException("$key must be a string or null")
        return parseTimestamp(primitive.content, key)
    }

    private fun parseTimestamp(value: String, key: String): Long {
        val epoch = runCatching { Instant.parse(value).toEpochMilli() }.getOrElse {
            throw AgentContractException("Invalid $key timestamp")
        }
        if (epoch < 0L) throw AgentContractException("Invalid $key timestamp")
        return epoch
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
