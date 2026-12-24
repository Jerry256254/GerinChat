package cz.kuclab.hertzchat.data.agent

import cz.kuclab.hertzchat.network.agent.isValidAgentJobId
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive

/** Small fail-closed codec for the encrypted per-link terminal-job tombstones. */
object AgentTerminatedJobCodec {
    private const val MAX_JOBS = 256
    private val json = Json { ignoreUnknownKeys = true }

    fun encode(jobIds: Set<String>): String {
        require(jobIds.size <= MAX_JOBS && jobIds.all(::isValidAgentJobId)) {
            "Invalid terminated job metadata"
        }
        return JsonArray(jobIds.sorted().map(::JsonPrimitive)).toString()
    }

    fun decode(value: String): Set<String> {
        val array = try {
            json.parseToJsonElement(value) as? JsonArray
                ?: throw IllegalArgumentException("Expected terminated job array")
        } catch (error: Exception) {
            throw IllegalStateException("Damaged terminated Gerin job metadata", error)
        }
        if (array.size > MAX_JOBS) throw IllegalStateException("Too many terminated Gerin jobs")
        return array.map { element ->
            if (element is JsonNull || element !is JsonPrimitive || !element.isString) {
                throw IllegalStateException("Invalid terminated Gerin job metadata")
            }
            val jobId = element.content
            if (!isValidAgentJobId(jobId)) {
                throw IllegalStateException("Invalid terminated Gerin job id")
            }
            jobId
        }.toCollection(linkedSetOf())
    }
}
