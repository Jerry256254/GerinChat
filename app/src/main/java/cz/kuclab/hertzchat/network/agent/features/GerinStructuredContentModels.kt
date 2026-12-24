package cz.kuclab.hertzchat.network.agent.features

import cz.kuclab.hertzchat.network.agent.GerinAgentContract
import java.net.URI

/**
 * Live contract constants for structured agent message content (Durry
 * channel-v1 `spaces`/`content` payload). The server renders GFM through
 * remark-gfm/rehype-raw/rehype-sanitize; the native client renders the RAW
 * markdown block text with the shared MarkdownText renderer and never fetches
 * remote markdown images. Sanitized HTML is carried for web parity but is not
 * rendered natively (see GerinStructuredContentJson).
 */
object GerinStructuredContentContract {
    /** The only content format the native renderer accepts. */
    const val FORMAT_GFM = "github-flavored-markdown"

    /** Widget protocol version; anything else fails closed. */
    const val WIDGET_VERSION = 1

    /** Maximum serialized size of one widget JSON object (server limit: 16000). */
    const val MAX_WIDGET_JSON_CHARS = 16_000

    /** Server widget limits. */
    const val MAX_CARD_FACTS = 6
    const val MAX_TASK_ITEMS = 12
    const val MAX_BAR_CHART_POINTS = 12
    const val MAX_PROS_CONS_ITEMS = 8

    /**
     * Card fact field limits from Durry's live web rules (still active):
     * each fact label is at most 80 chars and each value at most 300 chars.
     * These are deliberately NOT the shared text-field default - the label is
     * stricter and the value is more lenient than [MAX_TEXT_FIELD_CHARS].
     */
    const val MAX_CARD_FACT_LABEL_CHARS = 80
    const val MAX_CARD_FACT_VALUE_CHARS = 300

    /** Local rendering bounds (defense in depth on top of the server limits). */
    const val MAX_BLOCKS = 50
    const val MAX_SPACES = 20
    const val MAX_MARKDOWN_CHARS = 100_000
    const val MAX_HTML_CHARS = 200_000
    const val MAX_TEXT_FIELD_CHARS = 240
    const val MAX_TITLE_CHARS = 100
    const val MAX_DESCRIPTION_CHARS = 500
    const val MAX_TASK_LABEL_CHARS = 200
    const val MAX_TASK_NOTE_CHARS = 300
    const val MAX_PROS_CONS_ITEM_CHARS = 200
    const val MAX_CHART_LABEL_CHARS = 80
    const val MAX_CHART_UNIT_CHARS = 30
    const val MAX_CHART_VALUE = 1_000_000_000.0

    val WIDGET_TYPES = setOf("card", "tasks", "bar-chart", "proscons")
}

/** One Space attachment of an agent message: spaces:[{id,name,url,public}]. */
data class AgentSpaceAttachment(
    val id: String,
    val name: String,
    val url: String,
    val isPublic: Boolean,
) {
    /**
     * The public flag is honored end to end: only public spaces with a
     * canonical URL may leave the app through an external Intent.
     */
    val canOpen: Boolean
        get() = isPublic && isCanonicalSpaceUrl(id, url)
}

/** One fact row of a card widget. */
data class AgentWidgetFact(
    val label: String,
    val value: String,
)

/** One task row of a tasks widget. */
data class AgentWidgetTask(
    val label: String,
    val done: Boolean,
    val note: String? = null,
)

/** One point of a bar-chart widget; values are finite and non-negative. */
data class AgentWidgetPoint(
    val label: String,
    val value: Double,
)

/** Validated widget payloads. Unknown versions/types never reach this model. */
sealed interface AgentWidget {
    val title: String

    data class Card(
        override val title: String,
        val description: String?,
        val facts: List<AgentWidgetFact>,
    ) : AgentWidget

    data class Tasks(
        override val title: String,
        val items: List<AgentWidgetTask>,
    ) : AgentWidget

    data class BarChart(
        override val title: String,
        val unit: String?,
        val points: List<AgentWidgetPoint>,
    ) : AgentWidget

    data class ProsCons(
        override val title: String,
        val description: String?,
        val pros: List<String>,
        val cons: List<String>,
        val verdict: String?,
    ) : AgentWidget
}

/** One validated content block. Malformed blocks are dropped by the parser. */
sealed interface AgentContentBlock {
    /**
     * Raw markdown is the native rendering source. [html] is the server's
     * sanitized HTML, kept for web parity/logging only: the native renderer
     * deliberately does not render arbitrary HTML.
     */
    data class Markdown(
        val text: String,
        val html: String?,
    ) : AgentContentBlock

    data class Widget(
        val widget: AgentWidget,
    ) : AgentContentBlock
}

/** Validated structured content of one agent message. */
data class AgentStructuredContent(
    val format: String,
    val blocks: List<AgentContentBlock>,
)

private val SPACE_ID_REGEX = Regex("[A-Za-z0-9._-]{1,128}")

/** Space ids travel in URL paths; anything outside this set is rejected. */
fun isValidStructuredSpaceId(value: String): Boolean =
    SPACE_ID_REGEX.matches(value) && value != "." && value != ".."

/** The single canonical external URL of a Space. */
fun canonicalSpaceUrl(spaceId: String): String =
    "${GerinAgentContract.BASE_URL}/app/spaces/$spaceId"

/**
 * Only the canonical HTTPS https://heygerin.com/app/spaces/<id> URL of the
 * SAME space id may be surfaced as an external action. No subdomains, userinfo,
 * ports, queries, fragments or lookalike paths - anything else fails closed.
 */
fun isCanonicalSpaceUrl(spaceId: String, value: String?): Boolean {
    if (value == null || !isValidStructuredSpaceId(spaceId)) return false
    if (value.length > 2_048 || value.any { it.isWhitespace() || it.isISOControl() }) return false
    val uri = runCatching { URI(value) }.getOrNull() ?: return false
    if (uri.scheme?.lowercase() != "https") return false
    if (uri.rawUserInfo != null) return false
    if (uri.host?.lowercase() != "heygerin.com") return false
    if (uri.port != -1 && uri.port != 443) return false
    if (uri.rawQuery != null || uri.rawFragment != null) return false
    val expectedPath = "/app/spaces/$spaceId"
    val path = uri.rawPath ?: return false
    if (path != expectedPath && path != "$expectedPath/") return false
    return true
}

/** Bounded, control-character-free single-line text field; null when invalid. */
fun validWidgetText(value: String?, maxChars: Int = GerinStructuredContentContract.MAX_TEXT_FIELD_CHARS): String? {
    if (value == null) return null
    if (value.isBlank() || value.length > maxChars) return null
    if (value.any { it.isISOControl() }) return null
    return value.trim()
}

/** Required widget title: blank, oversized or control characters fail closed. */
fun requiredWidgetTitle(value: String?): String? =
    validWidgetText(value, GerinStructuredContentContract.MAX_TITLE_CHARS)

/**
 * Optional contract field. A missing field is absent; an empty string invalidates
 * the whole widget, matching the live web parser.
 */
fun optionalContractText(present: Boolean, value: String?, maxChars: Int): Pair<Boolean, String?> {
    if (!present) return true to null
    val parsed = validWidgetText(value, maxChars) ?: return false to null
    return true to parsed
}

/**
 * Dedicated card-fact validators implementing Durry's live web rules:
 * label <= [GerinStructuredContentContract.MAX_CARD_FACT_LABEL_CHARS] (80),
 * value <= [GerinStructuredContentContract.MAX_CARD_FACT_VALUE_CHARS] (300).
 * Both reject blank and control-character input; null means invalid.
 */
fun validCardFactLabel(value: String?): String? =
    validWidgetText(value, GerinStructuredContentContract.MAX_CARD_FACT_LABEL_CHARS)

fun validCardFactValue(value: String?): String? =
    validWidgetText(value, GerinStructuredContentContract.MAX_CARD_FACT_VALUE_CHARS)
