package cz.kuclab.hertzchat.network.agent.features

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * Fail-closed JSON boundary for structured agent message content.
 *
 * Every parse function is total: malformed input never throws, it degrades -
 * invalid spaces are dropped one by one, unknown/malformed blocks are dropped,
 * and content with no renderable block at all parses to null so the caller
 * falls back to the raw message text. Message rendering must never crash on
 * a hostile or buggy payload.
 *
 * Rendering contract for the caller:
 * - markdown blocks render their RAW [AgentContentBlock.Markdown.text] with the
 *   shared MarkdownText renderer (remote images stay alt-text-only there);
 * - the sanitized [AgentContentBlock.Markdown.html] is NOT rendered natively;
 * - widget blocks render through the native dark-glass widget composables.
 */
object GerinStructuredContentJson {
    private val json = Json { ignoreUnknownKeys = true }

    /** Parses spaces:[{id,name,url,public}]; invalid entries are dropped. Never throws. */
    fun parseSpaces(element: JsonElement?): List<AgentSpaceAttachment> {
        val array = element as? JsonArray ?: return emptyList()
        val spaces = mutableListOf<AgentSpaceAttachment>()
        for (entry in array) {
            if (spaces.size >= GerinStructuredContentContract.MAX_SPACES) break
            val obj = entry as? JsonObject ?: continue
            val space = parseSpace(obj) ?: continue
            if (spaces.none { it.id == space.id }) spaces += space
        }
        return spaces
    }

    /** Parses one space object; null when any required field is malformed. */
    private fun parseSpace(obj: JsonObject): AgentSpaceAttachment? {
        val id = obj.string("id") ?: return null
        if (!isValidStructuredSpaceId(id)) return null
        val name = validWidgetText(obj.string("name"), GerinStructuredContentContract.MAX_TITLE_CHARS)
            ?: return null
        // The public flag is required and must be a real boolean; a missing or
        // malformed flag fails closed instead of assuming public.
        val isPublic = obj.bool("public") ?: return null
        val url = obj.string("url") ?: return null
        if (!isCanonicalSpaceUrl(id, url)) return null
        return AgentSpaceAttachment(id = id, name = name, url = url, isPublic = isPublic)
    }

    /**
     * Parses content:{format,blocks}. Returns null when the format is not
     * github-flavored-markdown, the blocks array is missing/malformed, or no
     * block survived validation - the caller then renders the raw message text.
     * Never throws.
     */
    fun parseContent(element: JsonElement?): AgentStructuredContent? {
        val obj = element as? JsonObject ?: return null
        val format = obj.string("format") ?: return null
        if (format != GerinStructuredContentContract.FORMAT_GFM) return null
        val array = obj["blocks"] as? JsonArray ?: return null
        val blocks = mutableListOf<AgentContentBlock>()
        for (entry in array) {
            if (blocks.size >= GerinStructuredContentContract.MAX_BLOCKS) break
            val block = parseBlock(entry) ?: continue
            blocks += block
        }
        if (blocks.isEmpty()) return null
        return AgentStructuredContent(format = format, blocks = blocks)
    }

    /** Parses one block; unknown types and malformed payloads fail closed to null. */
    private fun parseBlock(element: JsonElement): AgentContentBlock? {
        val obj = element as? JsonObject ?: return null
        return when (obj.string("type")) {
            "markdown" -> parseMarkdownBlock(obj)
            "widget" -> parseWidgetBlock(obj)
            else -> null
        }
    }

    private fun parseMarkdownBlock(obj: JsonObject): AgentContentBlock.Markdown? {
        val text = obj.string("text") ?: return null
        if (text.isBlank() || text.length > GerinStructuredContentContract.MAX_MARKDOWN_CHARS) return null
        // Sanitized HTML is optional metadata for web parity; a malformed or
        // oversized html field degrades to absent, never invalidates the raw text.
        val html = obj.string("html")?.takeIf {
            it.length <= GerinStructuredContentContract.MAX_HTML_CHARS
        }
        return AgentContentBlock.Markdown(text = text, html = html)
    }

    private fun parseWidgetBlock(obj: JsonObject): AgentContentBlock.Widget? {
        val widgetElement = obj["widget"] as? JsonObject ?: return null
        // Server limit: one widget JSON object may not exceed 16000 chars.
        if (widgetElement.toString().length > GerinStructuredContentContract.MAX_WIDGET_JSON_CHARS) {
            return null
        }
        val widget = parseWidgetElement(widgetElement) ?: return null
        return AgentContentBlock.Widget(widget)
    }

    /** Public widget parse used by Markdown fences and structured payloads. */
    fun parseWidgetElement(element: JsonElement?): AgentWidget? {
        val obj = element as? JsonObject ?: return null
        if (obj.toString().length > GerinStructuredContentContract.MAX_WIDGET_JSON_CHARS) return null
        return parseWidget(obj)
    }

    /** Parses and validates one widget; any limit violation drops the whole widget. */
    private fun parseWidget(obj: JsonObject): AgentWidget? {
        val version = obj.int("version") ?: return null
        if (version != GerinStructuredContentContract.WIDGET_VERSION) return null
        val title = requiredWidgetTitle(obj.string("title")) ?: return null
        return when (obj.string("type")) {
            "card" -> parseCardWidget(obj, title)
            "tasks" -> parseTasksWidget(obj, title)
            "bar-chart" -> parseBarChartWidget(obj, title)
            "proscons" -> parseProsConsWidget(obj, title)
            else -> null
        }
    }

    private fun parseCardWidget(obj: JsonObject, title: String): AgentWidget.Card? {
        val descriptionKey = when {
            obj.containsKey("description") -> "description"
            obj.containsKey("subtitle") -> "subtitle"
            else -> null
        }
        val (descriptionOk, description) = optionalContractText(
            present = descriptionKey != null,
            value = descriptionKey?.let { obj.string(it) },
            maxChars = GerinStructuredContentContract.MAX_DESCRIPTION_CHARS,
        )
        if (!descriptionOk) return null
        val facts = obj.array("facts") ?: return null
        if (facts.isEmpty() || facts.size > GerinStructuredContentContract.MAX_CARD_FACTS) return null
        val parsed = mutableListOf<AgentWidgetFact>()
        for (entry in facts) {
            val factObj = entry as? JsonObject ?: return null
            val label = validCardFactLabel(factObj.string("label")) ?: return null
            val value = validCardFactValue(factObj.string("value")) ?: return null
            parsed += AgentWidgetFact(label, value)
        }
        return AgentWidget.Card(title = title, description = description, facts = parsed)
    }

    private fun parseTasksWidget(obj: JsonObject, title: String): AgentWidget.Tasks? {
        if (obj.containsKey("description")) return null
        val items = obj.array("items") ?: return null
        if (items.isEmpty() || items.size > GerinStructuredContentContract.MAX_TASK_ITEMS) return null
        val parsed = mutableListOf<AgentWidgetTask>()
        for (entry in items) {
            val itemObj = entry as? JsonObject ?: return null
            val label = validWidgetText(
                itemObj.string("label") ?: itemObj.string("text"),
                GerinStructuredContentContract.MAX_TASK_LABEL_CHARS,
            ) ?: return null
            val done = itemObj.bool("done") ?: return null
            val (noteOk, note) = optionalContractText(
                present = itemObj.containsKey("note"),
                value = itemObj.string("note"),
                maxChars = GerinStructuredContentContract.MAX_TASK_NOTE_CHARS,
            )
            if (!noteOk) return null
            parsed += AgentWidgetTask(label, done, note)
        }
        return AgentWidget.Tasks(title = title, items = parsed)
    }

    private fun parseBarChartWidget(obj: JsonObject, title: String): AgentWidget.BarChart? {
        if (obj.containsKey("description")) return null
        val (unitOk, unit) = optionalContractText(
            present = obj.containsKey("unit"),
            value = obj.string("unit"),
            maxChars = GerinStructuredContentContract.MAX_CHART_UNIT_CHARS,
        )
        if (!unitOk) return null
        val points = obj.array("points") ?: return null
        if (points.isEmpty() || points.size > GerinStructuredContentContract.MAX_BAR_CHART_POINTS) return null
        val parsed = mutableListOf<AgentWidgetPoint>()
        for (entry in points) {
            val pointObj = entry as? JsonObject ?: return null
            val label = validWidgetText(
                pointObj.string("label"),
                GerinStructuredContentContract.MAX_CHART_LABEL_CHARS,
            ) ?: return null
            val value = pointObj.double("value") ?: return null
            if (!value.isFinite() || value < 0.0 || value > GerinStructuredContentContract.MAX_CHART_VALUE) {
                return null
            }
            parsed += AgentWidgetPoint(label, value)
        }
        return AgentWidget.BarChart(title = title, unit = unit, points = parsed)
    }

    private fun parseProsConsWidget(obj: JsonObject, title: String): AgentWidget.ProsCons? {
        val (descriptionOk, description) = optionalContractText(
            present = obj.containsKey("description"),
            value = obj.string("description"),
            maxChars = GerinStructuredContentContract.MAX_DESCRIPTION_CHARS,
        )
        if (!descriptionOk) return null
        val (verdictOk, verdict) = optionalContractText(
            present = obj.containsKey("verdict"),
            value = obj.string("verdict"),
            maxChars = GerinStructuredContentContract.MAX_DESCRIPTION_CHARS,
        )
        if (!verdictOk) return null
        val pros = parseStringList(
            obj.array("pros"),
            GerinStructuredContentContract.MAX_PROS_CONS_ITEMS,
            GerinStructuredContentContract.MAX_PROS_CONS_ITEM_CHARS,
        ) ?: return null
        val cons = parseStringList(
            obj.array("cons"),
            GerinStructuredContentContract.MAX_PROS_CONS_ITEMS,
            GerinStructuredContentContract.MAX_PROS_CONS_ITEM_CHARS,
        ) ?: return null
        if (pros.isEmpty() || cons.isEmpty()) return null
        return AgentWidget.ProsCons(
            title = title,
            description = description,
            pros = pros,
            cons = cons,
            verdict = verdict,
        )
    }

    /** Parses a bounded array of non-blank single-line strings; null when malformed. */
    private fun parseStringList(array: List<JsonElement>?, maxItems: Int, maxChars: Int): List<String>? {
        if (array == null || array.size > maxItems) return null
        val parsed = mutableListOf<String>()
        for (entry in array) {
            val text = validWidgetText((entry as? JsonPrimitive)?.contentOrNull, maxChars) ?: return null
            parsed += text
        }
        return parsed
    }

    // --- Minimal typed accessors; wrong-typed or null fields read as absent. ---
    // Booleans and numbers must be real JSON literals: a quoted "true" or "1"
    // is a type violation and fails closed instead of being coerced.

    private fun JsonObject.string(key: String): String? {
        val element = this[key] as? JsonPrimitive ?: return null
        if (element is JsonNull) return null
        if (!element.isString) return null
        val value = element.content
        return value.takeIf { it.isNotBlank() }
    }

    private fun JsonObject.bool(key: String): Boolean? {
        val element = this[key] as? JsonPrimitive ?: return null
        if (element is JsonNull || element.isString) return null
        return element.content.toBooleanStrictOrNull()
    }

    private fun JsonObject.int(key: String): Int? {
        val element = this[key] as? JsonPrimitive ?: return null
        if (element is JsonNull || element.isString) return null
        return element.content.toIntOrNull()
    }

    private fun JsonObject.double(key: String): Double? {
        val element = this[key] as? JsonPrimitive ?: return null
        if (element is JsonNull || element.isString) return null
        return element.content.toDoubleOrNull()
    }

    private fun JsonObject.array(key: String): List<JsonElement>? =
        this[key] as? JsonArray

    private val JsonPrimitive.contentOrNull: String?
        get() = if (this is JsonNull || !isString) null else content

    /** Parses a raw JSON string into an element; null when malformed. Never throws. */
    fun parseElement(body: String): JsonElement? =
        runCatching { json.parseToJsonElement(body) }.getOrNull()
}
