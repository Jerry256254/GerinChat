package cz.kuclab.hertzchat.network.agent

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonPrimitive

/**
 * Ephemeral live event from GET /app/api/agent/channel/v1/jobs/<jobId>/stream.
 * Job-stream state is never persisted; the final message and seq stay on the
 * main channel events/stream.
 */
sealed interface AgentJobStreamEvent

data class AgentJobStateEvent(val jobId: String, val state: String) : AgentJobStreamEvent {
    val terminal: Boolean
        get() = state in GerinAgentContract.TERMINAL_JOB_STATES
}

/** Typing carries a 25 s lease enforced by the repository policy. */
data class AgentJobTypingEvent(val typing: Boolean) : AgentJobStreamEvent

data class AgentJobStepEvent(val text: String) : AgentJobStreamEvent

/** Activity map always contains all fourteen known codes; unknown codes are dropped. */
data class AgentJobActivityEvent(val tools: Map<String, Boolean>) : AgentJobStreamEvent

/**
 * One ephemeral partial ASSISTANT answer text, rendered in a draft bubble while
 * the job streams. Never persisted and never a user-composer suggestion.
 */
data class AgentJobDraft(val id: String, val text: String)

/** Ephemeral partial assistant drafts for the current job; non-persisted. */
data class AgentJobDraftsEvent(val drafts: List<AgentJobDraft>) : AgentJobStreamEvent

const val MAX_JOB_DRAFTS = 5
/** Per-draft text limit matches the agent.message text contract (12000 chars). */
const val MAX_JOB_DRAFT_CHARS = 12_000
/** Total draft memory is bounded by count x per-draft cap. */
const val MAX_JOB_DRAFT_TOTAL_CHARS = MAX_JOB_DRAFTS * MAX_JOB_DRAFT_CHARS
const val MAX_JOB_DRAFT_ID_CHARS = 128
/** Live rule: job step text is truncated to 60 chars, like the progress label. */
const val MAX_JOB_STEP_CHARS = 60
/** Structural abuse guard before per-draft sanitizing runs. */
private const val MAX_JOB_DRAFTS_RAW = 100
private val KNOWN_JOB_STREAM_EVENT_TYPES = setOf("state", "typing", "step", "activity", "drafts")

fun emptyActivityTools(): Map<String, Boolean> =
    GerinAgentContract.ACTIVITY_TOOL_CODES.associateWith { false }

/** Keeps only the fourteen known activity codes; unknown codes never reach the UI. */
fun sanitizeActivityTools(incoming: Map<String, Boolean>): Map<String, Boolean> {
    val sanitized = emptyActivityTools().toMutableMap()
    incoming.forEach { (code, active) ->
        if (code in GerinAgentContract.ACTIVITY_TOOL_CODES) sanitized[code] = active
    }
    return sanitized
}

/**
 * Drafts are ephemeral partial assistant answer text: JSON-looking tool payloads
 * (text beginning with { or [) and oversized or blank entries are dropped, the
 * count is capped, and total text memory stays bounded.
 */
fun sanitizeJobDrafts(drafts: List<AgentJobDraft>): List<AgentJobDraft> {
    val result = mutableListOf<AgentJobDraft>()
    var totalChars = 0
    for (draft in drafts) {
        if (result.size >= MAX_JOB_DRAFTS) break
        if (draft.id.isBlank() || draft.id.length > MAX_JOB_DRAFT_ID_CHARS) continue
        if (draft.text.isBlank() || draft.text.length > MAX_JOB_DRAFT_CHARS) continue
        val first = draft.text.trimStart().firstOrNull()
        if (first == '{' || first == '[') continue
        if (totalChars + draft.text.length > MAX_JOB_DRAFT_TOTAL_CHARS) continue
        result += draft
        totalChars += draft.text.length
    }
    return result
}

/** Live rule: step text is truncated to 60 chars without splitting a surrogate pair. */
fun truncateJobStep(text: String): String {
    if (text.length <= MAX_JOB_STEP_CHARS) return text
    var end = MAX_JOB_STEP_CHARS
    if (text[end - 1].isHighSurrogate() && text[end].isLowSurrogate()) end -= 1
    return text.substring(0, end)
}

/**
 * SSE framing parser for the per-job live stream. Heartbeat comments (": heartbeat")
 * and the retry hint are framing, not content. Unknown event types are ignored
 * BEFORE their data is parsed, so a malformed future event cannot break the
 * stream. Known event types are validated fail-closed; over-size caps follow the
 * live rules (step truncates to 60 chars, drafts drop excessive entries) so one
 * oversized ephemeral payload cannot spin a reconnect loop.
 */
class AgentJobStreamSseParser {
    private val json = Json { ignoreUnknownKeys = true }
    private var eventType: String? = null
    private val data = StringBuilder()

    /** Last retry: hint from the server (retry: 2000); null when never sent. */
    var retryMillis: Long? = null
        private set

    fun feed(line: String): AgentJobStreamEvent? {
        if (line.isEmpty()) return finishBlock()
        if (line.startsWith(":")) return null // heartbeat comment
        val colon = line.indexOf(':')
        val field = if (colon >= 0) line.substring(0, colon) else line
        val value = if (colon >= 0) line.substring(colon + 1).removePrefix(" ") else ""
        when (field) {
            "event" -> eventType = value
            "data" -> {
                if (data.isNotEmpty()) data.append('\n')
                data.append(value)
            }
            "retry" -> value.toLongOrNull()?.let { retryMillis = it }
            // id and unknown extension fields carry no job-stream content.
        }
        return null
    }

    private fun finishBlock(): AgentJobStreamEvent? {
        val rawData = data.toString()
        val type = eventType
        eventType = null
        data.clear()
        if (rawData.isBlank()) return null
        if (type.isNullOrBlank()) throw AgentContractException("Job stream event type is missing")
        // Unknown (future) event types are ignored before their data is parsed.
        if (type !in KNOWN_JOB_STREAM_EVENT_TYPES) return null
        val root = try {
            json.parseToJsonElement(rawData) as? JsonObject
                ?: throw AgentContractException("Job stream event is not an object")
        } catch (error: AgentContractException) {
            throw error
        } catch (error: Exception) {
            throw AgentContractException("Malformed job stream event")
        }
        return when (type) {
            "state" -> {
                val jobId = root.string("jobId")
                    ?: throw AgentContractException("Job stream state jobId is missing")
                if (!isValidAgentJobId(jobId)) throw AgentContractException("Invalid job stream job id")
                val state = root.string("state")
                    ?: throw AgentContractException("Job stream state is missing")
                if (state !in GerinAgentContract.JOB_STATES) {
                    throw AgentContractException("Invalid job stream state")
                }
                AgentJobStateEvent(jobId, state)
            }
            "typing" -> AgentJobTypingEvent(
                root.bool("typing") ?: throw AgentContractException("Job stream typing flag is missing"),
            )
            "step" -> {
                val text = root.string("text")
                    ?: throw AgentContractException("Job stream step text is missing")
                AgentJobStepEvent(truncateJobStep(text))
            }
            "activity" -> {
                val toolsObject = root["tools"] as? JsonObject
                    ?: throw AgentContractException("Job stream activity tools are missing")
                val incoming = mutableMapOf<String, Boolean>()
                toolsObject.forEach { (code, element) ->
                    if (code !in GerinAgentContract.ACTIVITY_TOOL_CODES) return@forEach
                    val primitive = element as? JsonPrimitive
                        ?: throw AgentContractException("Invalid activity flag")
                    if (primitive is JsonNull || primitive.isString) {
                        throw AgentContractException("Invalid activity flag")
                    }
                    val active = runCatching { primitive.jsonPrimitive.content.toBooleanStrict() }.getOrNull()
                        ?: throw AgentContractException("Invalid activity flag")
                    incoming[code] = active
                }
                AgentJobActivityEvent(sanitizeActivityTools(incoming))
            }
            "drafts" -> {
                val array = root["drafts"] as? JsonArray
                    ?: throw AgentContractException("Job stream drafts are missing")
                if (array.size > MAX_JOB_DRAFTS_RAW) {
                    throw AgentContractException("Too many job stream drafts")
                }
                val drafts = array.map { element ->
                    val obj = element as? JsonObject
                        ?: throw AgentContractException("Invalid job stream draft")
                    AgentJobDraft(
                        id = obj.string("id") ?: throw AgentContractException("Draft id is missing"),
                        text = obj.string("text") ?: throw AgentContractException("Draft text is missing"),
                    )
                }
                AgentJobDraftsEvent(sanitizeJobDrafts(drafts))
            }
            else -> null // Unreachable: unknown types returned above before parsing.
        }
    }

    private fun JsonObject.string(key: String): String? {
        val primitive = this[key] as? JsonPrimitive ?: return null
        if (primitive == JsonNull) return null
        return runCatching { primitive.jsonPrimitive.content }.getOrNull()
            ?.takeIf { it.isNotBlank() }
    }

    private fun JsonObject.bool(key: String): Boolean? =
        (this[key] as? JsonPrimitive)?.let {
            if (it is JsonNull || it.isString) {
                null
            } else {
                runCatching { it.jsonPrimitive.content.toBooleanStrict() }.getOrNull()
            }
        }
}
