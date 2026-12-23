package cz.kuclab.hertzchat.ui.common

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import cz.kuclab.hertzchat.ui.theme.HertzDimensions
import cz.kuclab.hertzchat.ui.theme.HertzShapes
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Renders the subset of Markdown that actually turns up in chat: bold, italic,
 * strikethrough, inline code, fenced code blocks, headings, bullet and numbered lists,
 * block quotes, horizontal rules, clickable HTTPS links and bare-URL autolinks,
 * GFM task markers, and tables as a real grid.
 *
 * Applied to everyone's messages, not just the assistant's - people type `*takhle*`
 * expecting it to work, the same as in WhatsApp. The inline rules are deliberately
 * strict about word boundaries so ordinary text containing punctuation survives
 * untouched: `2 * 3 * 4`, `snake_case_name` and `5*3` all render exactly as typed.
 */
@Composable
fun MarkdownText(text: String, color: Color, modifier: Modifier = Modifier) {
    // Block splitting is linear even for a 100k-character answer. Only a bounded
    // prefix receives inline regex formatting; tables everywhere still become
    // real native grids instead of suddenly turning back into raw Markdown.
    val blocks = remember(text, color) {
        renderMarkdownBlocks(text, color.copy(alpha = 0.45f))
    }
    Column(modifier = modifier) {
        blocks.forEach { block ->
            when (block) {
                is RenderedMarkdownBlock.Prose -> MarkdownProseText(block.content, color)
                is RenderedMarkdownBlock.Table -> MarkdownTable(block, color)
            }
        }
    }
}

private sealed interface RenderedMarkdownBlock {
    data class Prose(val content: AnnotatedString) : RenderedMarkdownBlock
    data class Table(
        val rows: List<List<String>>,
        val alignments: List<MarkdownColumnAlignment>,
        val formatInline: Boolean,
    ) : RenderedMarkdownBlock
}

private fun renderMarkdownBlocks(source: String, ruleColor: Color): List<RenderedMarkdownBlock> {
    var inlineBudget = MARKDOWN_INLINE_BUDGET
    return parseMarkdownBlocks(source).map { block ->
        when (block) {
            is MarkdownBlock.Prose -> {
                val raw = block.lines.joinToString("\n")
                val formatInline = raw.length <= inlineBudget
                if (formatInline) inlineBudget -= raw.length
                RenderedMarkdownBlock.Prose(
                    if (formatInline) buildMarkdown(block.lines, ruleColor) else AnnotatedString(raw),
                )
            }
            is MarkdownBlock.Table -> {
                val chars = block.rows.sumOf { row -> row.sumOf { cell -> cell.length } }
                val formatInline = chars <= inlineBudget
                if (formatInline) inlineBudget -= chars
                RenderedMarkdownBlock.Table(
                    rows = block.rows,
                    alignments = block.alignments,
                    formatInline = formatInline,
                )
            }
        }
    }
}

@Composable
private fun MarkdownProseText(content: AnnotatedString, color: Color) {
    val context = LocalContext.current
    val layoutResult = remember(content) { mutableStateOf<TextLayoutResult?>(null) }
    val hasLinks = content.getStringAnnotations(MARKDOWN_URL_TAG, 0, content.length).isNotEmpty()
    val linkModifier = if (!hasLinks) {
        Modifier
    } else {
        Modifier.pointerInput(content) {
            detectTapGestures { offset ->
                val layout = layoutResult.value ?: return@detectTapGestures
                val position = layout.getOffsetForPosition(offset)
                if (position < 0 || position >= content.length) return@detectTapGestures
                val link = content.getStringAnnotations(
                    MARKDOWN_URL_TAG,
                    position,
                    position,
                ).firstOrNull() ?: return@detectTapGestures
                runCatching {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link.item)))
                }
            }
        }
    }
    Text(
        text = content,
        color = color,
        style = LocalTextStyle.current,
        modifier = linkModifier,
        onTextLayout = { layoutResult.value = it },
    )
}

private const val MARKDOWN_INLINE_BUDGET = 8_192
private const val MARKDOWN_URL_TAG = "GerinMarkdownUrl"
private val TableCharWidth = 7.dp
private val TableMinCellWidth = 80.dp
private val TableMaxCellWidth = 240.dp

private val InlinePattern = Regex(
    """\*\*\*(.+?)\*\*\*""" +   // 1 bold + italic
        """|___(.+?)___""" +    // 2 bold + italic
        """|\*\*(.+?)\*\*""" +  // 3 bold
        """|__(.+?)__""" +      // 4 bold
        """|~~(.+?)~~""" +      // 5 strikethrough
        """|(?<![\w*])\*(?!\s)(.+?)(?<!\s)\*(?![\w*])""" + // 6 italic
        """|(?<![\w_])_(?!\s)(.+?)(?<!\s)_(?![\w_])""" +   // 7 italic
        """|`(.+?)`""" +        // 8 inline code
        """|!?\[(.*?)]\((\S*?)\)""", // 9 link label, 10 url
    RegexOption.DOT_MATCHES_ALL,
)

private val CodeSpan = SpanStyle(fontFamily = FontFamily.Monospace, fontSize = 13.sp)
private val BoldSpan = SpanStyle(fontWeight = FontWeight.Bold)
private val ItalicSpan = SpanStyle(fontStyle = FontStyle.Italic)
private val BoldItalicSpan = SpanStyle(fontWeight = FontWeight.Bold, fontStyle = FontStyle.Italic)
private val StrikeSpan = SpanStyle(textDecoration = TextDecoration.LineThrough)
private val LinkSpan = SpanStyle(textDecoration = TextDecoration.Underline)
private val QuoteSpan = SpanStyle(fontStyle = FontStyle.Italic)

private val HeadingPattern = Regex("""^\s{0,3}(#{1,6})\s+(.*)$""")
private val BulletPattern = Regex("""^(\s*)[-*+]\s+(.*)$""")
private val NumberedPattern = Regex("""^(\s*)(\d+)[.)]\s+(.*)$""")
private val QuotePattern = Regex("""^\s*>+\s?(.*)$""")
// Written out per character rather than with a backreference: a backreference inside a
// character class is a compile error in Java's regex engine, which would have blown up
// at class-init the first time any message was rendered.
private val RulePattern = Regex("""^\s*(?:-{3,}|\*{3,}|_{3,})\s*$""")
private val FenceLinePattern = Regex("""^ {0,3}(`{3,}|~{3,})(.*)$""")

/** Headings shrink toward body size as they get deeper; a chat bubble can't carry six real levels. */
private fun headingSize(level: Int): TextUnit = when (level) {
    1 -> 20.sp
    2 -> 18.sp
    3 -> 17.sp
    else -> 16.sp
}

@Composable
private fun MarkdownTable(table: RenderedMarkdownBlock.Table, color: Color) {
    val columnCount = table.rows.firstOrNull()?.size ?: return
    if (columnCount == 0) return
    val columnWidths = remember(table.rows) {
        List(columnCount) { column ->
            val chars = table.rows.maxOf { row -> row.getOrNull(column)?.length ?: 0 }
            (TableCharWidth * chars + HertzDimensions.GridXXLarge)
                .coerceIn(TableMinCellWidth, TableMaxCellWidth)
        }
    }
    val dividerColor = color.copy(alpha = 0.18f)
    val tableWidth = remember(columnWidths) {
        columnWidths.fold(HertzDimensions.NoSpace) { width, cell -> width + cell } +
            HertzDimensions.Hairline * (columnCount - 1)
    }

    GlassSurface(
        modifier = Modifier.padding(vertical = HertzDimensions.Grid),
        shape = HertzShapes.Small,
        fill = color.copy(alpha = 0.08f),
        shadowElevation = HertzDimensions.NoElevation,
    ) {
        Box(modifier = Modifier.horizontalScroll(rememberScrollState())) {
            Column(modifier = Modifier.padding(HertzDimensions.GridMedium)) {
                table.rows.forEachIndexed { rowIndex, row ->
                    Row(
                        modifier = Modifier
                            .height(IntrinsicSize.Min)
                            .background(
                                if (rowIndex == 0) color.copy(alpha = 0.08f) else Color.Transparent,
                            ),
                    ) {
                        for (column in 0 until columnCount) {
                            if (column > 0) {
                                Box(
                                    Modifier
                                        .width(HertzDimensions.Hairline)
                                        .fillMaxHeight()
                                        .background(dividerColor),
                                )
                            }
                            val cell = row.getOrNull(column).orEmpty()
                            val content = remember(cell, table.formatInline) {
                                buildAnnotatedString {
                                    if (table.formatInline) appendInline(cell) else append(cell)
                                }
                            }
                            Text(
                                text = content,
                                color = color,
                                style = LocalTextStyle.current,
                                textAlign = when (table.alignments.getOrElse(column) {
                                    MarkdownColumnAlignment.DEFAULT
                                }) {
                                    MarkdownColumnAlignment.DEFAULT -> TextAlign.Start
                                    MarkdownColumnAlignment.LEFT -> TextAlign.Left
                                    MarkdownColumnAlignment.CENTER -> TextAlign.Center
                                    MarkdownColumnAlignment.RIGHT -> TextAlign.Right
                                },
                                fontWeight = if (rowIndex == 0) FontWeight.Bold else FontWeight.Normal,
                                modifier = Modifier
                                    .width(columnWidths[column])
                                    .padding(HertzDimensions.GridMedium),
                            )
                        }
                    }
                    if (rowIndex < table.rows.lastIndex) {
                        Box(
                            Modifier
                                .width(tableWidth)
                                .height(HertzDimensions.Hairline)
                                .background(dividerColor),
                        )
                    }
                }
            }
        }
    }
}

private fun buildMarkdown(sourceLines: List<String>, ruleColor: Color): AnnotatedString = buildAnnotatedString {
    var fenceMarker: Char? = null
    var firstLine = true

    sourceLines.forEach { line ->
        val delimiter = FenceLinePattern.find(line)
        if (delimiter != null) {
            val marker = delimiter.groupValues[1][0]
            if (fenceMarker == null) {
                fenceMarker = marker
                return@forEach // the fence markers themselves are never shown
            }
            if (fenceMarker == marker && delimiter.groupValues[2].isBlank()) {
                fenceMarker = null
                return@forEach
            }
        }
        if (!firstLine) append('\n')
        firstLine = false

        if (fenceMarker != null) {
            withStyle(CodeSpan) { append(line) }
            return@forEach
        }

        if (RulePattern.matches(line)) {
            withStyle(SpanStyle(color = ruleColor)) { append("────────") }
            return@forEach
        }

        HeadingPattern.find(line)?.let { heading ->
            val level = heading.groupValues[1].length
            withStyle(SpanStyle(fontWeight = FontWeight.Bold, fontSize = headingSize(level))) {
                appendInline(heading.groupValues[2])
            }
            return@forEach
        }

        QuotePattern.find(line)?.let { quote ->
            withStyle(QuoteSpan) {
                append("│  ")
                appendInline(quote.groupValues[1])
            }
            return@forEach
        }

        parseTaskLine(line)?.let { task ->
            append(task.indent)
            append(if (task.checked) "☑  " else "☐  ")
            appendInline(task.rest)
            return@forEach
        }

        BulletPattern.find(line)?.let { bullet ->
            append(bullet.groupValues[1])
            append("•  ")
            appendInline(bullet.groupValues[2])
            return@forEach
        }

        NumberedPattern.find(line)?.let { numbered ->
            append(numbered.groupValues[1])
            append(numbered.groupValues[2])
            append(".  ")
            appendInline(numbered.groupValues[3])
            return@forEach
        }

        appendInline(line)
    }
}

/** Applies the inline span rules to one line's worth of text. */
internal fun AnnotatedString.Builder.appendInline(line: String) {
    var index = 0
    InlinePattern.findAll(line).forEach { match ->
        if (match.range.first > index) {
            appendPlainWithLinks(line.substring(index, match.range.first))
        }
        val g = match.groupValues
        when {
            g[1].isNotEmpty() -> withStyle(BoldItalicSpan) { append(g[1]) }
            g[2].isNotEmpty() -> withStyle(BoldItalicSpan) { append(g[2]) }
            g[3].isNotEmpty() -> withStyle(BoldSpan) { append(g[3]) }
            g[4].isNotEmpty() -> withStyle(BoldSpan) { append(g[4]) }
            g[5].isNotEmpty() -> withStyle(StrikeSpan) { append(g[5]) }
            g[6].isNotEmpty() -> withStyle(ItalicSpan) { append(g[6]) }
            g[7].isNotEmpty() -> withStyle(ItalicSpan) { append(g[7]) }
            g[8].isNotEmpty() -> withStyle(CodeSpan) { append(g[8]) }
            g[9].isNotEmpty() -> emitMdLink(
                label = g[9],
                url = g[10],
                isImage = match.value.startsWith("!"),
            )
            g[10].isNotEmpty() -> emitMdLink(
                label = g[10],
                url = g[10],
                isImage = match.value.startsWith("!"),
            )
        }
        index = match.range.last + 1
    }
    if (index < line.length) appendPlainWithLinks(line.substring(index))
}

private fun AnnotatedString.Builder.emitMdLink(label: String, url: String, isImage: Boolean) {
    // Remote Markdown images stay alt-text-only; no unexpected network fetch or IP leak.
    if (isImage) {
        withStyle(LinkSpan) { append(label) }
        return
    }
    val target = httpsUrlOrNull(url)
    if (target == null) {
        append(label)
        return
    }
    val start = length
    withStyle(LinkSpan) { append(label) }
    if (length > start) addStringAnnotation(MARKDOWN_URL_TAG, target, start, length)
}

/** Bare links are emitted only in plain segments, never inside code or other inline spans. */
private fun AnnotatedString.Builder.appendPlainWithLinks(segment: String) {
    var index = 0
    findBareHttpsUrls(segment).forEach { link ->
        if (link.start > index) append(segment.substring(index, link.start))
        emitMdLink(link.label, link.url, isImage = false)
        index = link.end
    }
    if (index < segment.length) append(segment.substring(index))
}
