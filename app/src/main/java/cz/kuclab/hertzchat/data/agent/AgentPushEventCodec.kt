package cz.kuclab.hertzchat.data.agent

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive

private val PUSH_EVENT_ID = Regex("evt_[1-9][0-9]{0,18}")

fun isValidAgentPushEventId(value: String): Boolean = PUSH_EVENT_ID.matches(value)

/** Bounded most-recent-first dedupe metadata; never contains message content. */
object AgentPushEventCodec {
    const val MAX_EVENTS = 256
    private val json = Json { ignoreUnknownKeys = true }

    fun append(existing: List<String>, eventId: String): List<String> {
        require(isValidAgentPushEventId(eventId))
        return (existing.filterNot { it == eventId } + eventId).takeLast(MAX_EVENTS)
    }

    fun encode(events: List<String>): String {
        require(events.size <= MAX_EVENTS && events.all(::isValidAgentPushEventId))
        return JsonArray(events.map(::JsonPrimitive)).toString()
    }

    fun decode(value: String): List<String> {
        val array = try {
            json.parseToJsonElement(value) as? JsonArray
                ?: throw IllegalArgumentException("Expected push event array")
        } catch (error: Exception) {
            throw IllegalStateException("Damaged Gerin push dedupe metadata", error)
        }
        if (array.size > MAX_EVENTS) throw IllegalStateException("Too many Gerin push events")
        return array.map { element ->
            if (element is JsonNull || element !is JsonPrimitive || !element.isString) {
                throw IllegalStateException("Invalid Gerin push dedupe metadata")
            }
            element.content.also {
                if (!isValidAgentPushEventId(it)) {
                    throw IllegalStateException("Invalid Gerin push event id")
                }
            }
        }
    }
}
