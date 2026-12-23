package cz.kuclab.hertzchat.network.agent.features

import cz.kuclab.hertzchat.network.agent.AgentContractException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * JSON boundary for the file preview metadata endpoint. Unknown fields are
 * ignored; required fields are never guessed. The metadata must prove its
 * identity: it is only accepted for the exact file id that was requested and
 * its download path must be that file's canonical channel-v1 row - arbitrary
 * URLs are never followed with a Bearer token.
 */
object GerinPreviewJson {
    private val json = Json { ignoreUnknownKeys = true }

    /**
     * Parses {pages:[...],type,name,download,pageCount} (optionally wrapped in
     * {"data": ...}) for [expectedFileId]. Throws [AgentContractException] on
     * any identity, page-count or shape violation.
     */
    fun parsePreviewMeta(body: String, expectedFileId: String): AgentFilePreviewMeta {
        if (!isValidAgentFileId(expectedFileId)) {
            throw AgentContractException("Invalid file id")
        }
        val root = objectBody(body).let { it.obj("data") ?: it }

        val type = root.string("type")?.lowercase()
            ?: throw AgentContractException("Preview type is missing")
        if (type !in GerinPreviewContract.SUPPORTED_TYPES) {
            throw AgentContractException("Unsupported preview type")
        }

        val name = root.string("name") ?: throw AgentContractException("Preview name is missing")
        if (name.length > 160 || name.any { it.isISOControl() }) {
            throw AgentContractException("Invalid preview name")
        }

        val pageCount = root.long("pageCount")
            ?: throw AgentContractException("pageCount is missing")
        if (pageCount !in 1L..GerinPreviewContract.MAX_PAGES.toLong()) {
            throw AgentContractException("Invalid preview page count")
        }

        val pagesArray = root["pages"] as? JsonArray
            ?: throw AgentContractException("pages is missing")
        if (pagesArray.size.toLong() != pageCount) {
            throw AgentContractException("pages does not match pageCount")
        }
        val pages = mutableListOf<String>()
        val seenNumbers = mutableSetOf<Int>()
        for (entry in pagesArray) {
            val pageName = (entry as? JsonPrimitive)?.let { primitive ->
                if (primitive is JsonNull || !primitive.isString) null else primitive.content
            } ?: throw AgentContractException("Invalid preview page entry")
            val number = previewPageNumber(pageName)
                ?: throw AgentContractException("Invalid preview page name")
            if (number > pageCount || !seenNumbers.add(number)) {
                throw AgentContractException("Preview pages are inconsistent")
            }
            pages += pageName
        }

        // Metadata identity: the download path must be the canonical row of the
        // SAME file id. Anything else (absolute URL, other host, other id,
        // query strings) is a contract violation and is never fetched.
        val download = root.string("download")
            ?: throw AgentContractException("download is missing")
        if (download != GerinPreviewContract.canonicalDownloadPath(expectedFileId)) {
            throw AgentContractException("Preview download path does not match the file")
        }

        return AgentFilePreviewMeta(
            fileId = expectedFileId,
            name = name,
            type = type,
            pageCount = pageCount.toInt(),
            pages = pages,
            downloadPath = download,
        )
    }

    private fun objectBody(body: String): JsonObject {
        if (body.length > GerinPreviewContract.MAX_METADATA_BYTES) {
            throw AgentContractException("Preview metadata is too large")
        }
        val element = runCatching { json.parseToJsonElement(body) }.getOrElse {
            throw AgentContractException("Malformed JSON body")
        }
        return element as? JsonObject ?: throw AgentContractException("Expected a JSON object")
    }

    private fun JsonObject.obj(key: String): JsonObject? = this[key] as? JsonObject

    private fun JsonObject.string(key: String): String? {
        val element = this[key] as? JsonPrimitive ?: return null
        if (element is JsonNull || !element.isString) return null
        return element.content.takeIf { it.isNotBlank() }
    }

    private fun JsonObject.long(key: String): Long? {
        val element = this[key] as? JsonPrimitive ?: return null
        // Quoted numbers are a type violation, not a value to coerce.
        if (element is JsonNull || element.isString) return null
        return runCatching { element.content.toLong() }.getOrNull()
    }
}
