package cz.kuclab.hertzchat.network.agent.features

/**
 * Display-side cleanup and widget extraction for Gerin Markdown.
 *
 * The web renderer is the contract source of truth: `gerin-widget` fences become
 * cards, invalid widgets stay ordinary code, incomplete drafts are hidden, and
 * internal markers never appear in the bubble.
 */
private val GERIN_CONTEXT = Regex(
    """\[gerin-context][\s\S]*?\[/gerin-context]""",
    RegexOption.IGNORE_CASE,
)
private val INTERNAL_ERROR_CODE = Regex("""\bE_[A-Z0-9_]{2,64}\b""")
private val WIDGET_FENCE = Regex(
    """^```(?:gerin-widget[^\S\r\n]*\r?\n|[^\S\r\n]*\r?\ngerin-widget[^\S\r\n]*\r?\n)([\s\S]*?)^```[^\S\r\n]*$""",
    setOf(RegexOption.MULTILINE),
)
private val INCOMPLETE_WIDGET_FENCE = Regex(
    """```(?:gerin-widget\b|[^\n]*\n[ \t]*gerin-widget\b)[\s\S]*$""",
)

/** Removes internal markers and incomplete widget drafts from visible text. */
fun sanitizeGerinDisplayText(source: String): String {
    var text = GERIN_CONTEXT.replace(source, "")
    text = INTERNAL_ERROR_CODE.replace(text, "")
    val incomplete = INCOMPLETE_WIDGET_FENCE.find(text)
    if (incomplete != null && WIDGET_FENCE.find(text, incomplete.range.first) == null) {
        text = text.substring(0, incomplete.range.first)
    }
    return text.trimEnd()
}

/**
 * Builds structured content from raw Markdown when the server omitted `content`.
 * Returns null when the text has no widget fence, so the caller can keep the
 * ordinary Markdown path.
 */
fun gerinContentFromMarkdown(source: String): AgentStructuredContent? {
    val text = sanitizeGerinDisplayText(source)
    if (!text.contains("gerin-widget")) return null
    val blocks = mutableListOf<AgentContentBlock>()
    var cursor = 0
    var foundWidget = false
    WIDGET_FENCE.findAll(text).forEach { match ->
        if (match.range.first > cursor) {
            val prose = text.substring(cursor, match.range.first).trim('\n')
            if (prose.isNotBlank()) blocks += AgentContentBlock.Markdown(prose, html = null)
        }
        val rawJson = match.groupValues[1].trim()
        val widget = if (rawJson.length <= GerinStructuredContentContract.MAX_WIDGET_JSON_CHARS) {
            GerinStructuredContentJson.parseElement(rawJson)?.let {
                GerinStructuredContentJson.parseWidgetElement(it)
            }
        } else {
            null
        }
        if (widget != null) {
            blocks += AgentContentBlock.Widget(widget)
            foundWidget = true
        } else {
            blocks += AgentContentBlock.Markdown(match.value, html = null)
        }
        cursor = match.range.last + 1
    }
    if (!foundWidget) return null
    if (cursor < text.length) {
        val tail = text.substring(cursor).trim('\n')
        if (tail.isNotBlank()) blocks += AgentContentBlock.Markdown(tail, html = null)
    }
    if (blocks.isEmpty()) return null
    return AgentStructuredContent(
        format = GerinStructuredContentContract.FORMAT_GFM,
        blocks = blocks.take(GerinStructuredContentContract.MAX_BLOCKS),
    )
}
