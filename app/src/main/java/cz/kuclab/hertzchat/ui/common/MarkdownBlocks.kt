package cz.kuclab.hertzchat.ui.common

/** Linear Markdown block splitting; inline formatting is deliberately handled later. */
internal sealed interface MarkdownBlock {
    data class Prose(val lines: List<String>) : MarkdownBlock
    data class Table(
        val rows: List<List<String>>,
        val alignments: List<MarkdownColumnAlignment>,
    ) : MarkdownBlock
    data class Code(
        val language: String?,
        val code: String,
    ) : MarkdownBlock
    data class Image(
        val alt: String,
        val url: String,
    ) : MarkdownBlock
    data class Details(
        val summary: String,
        val body: String,
        val open: Boolean,
    ) : MarkdownBlock
}

internal enum class MarkdownColumnAlignment { DEFAULT, LEFT, CENTER, RIGHT }

private data class Fence(val marker: Char, val length: Int)
private data class BacktickRun(val start: Int, val endExclusive: Int, val length: Int)
private data class CodeSpan(val start: Int, val endExclusive: Int)

private val FencePattern = Regex("^ {0,3}(`{3,}|~{3,})(.*)$")
private val TableSeparatorCell = Regex("^:?-{1,}:?$")
private val ImageLinePattern = Regex("""^\s*!\[(.*?)]\((\S+)\)\s*$""")
private val DetailsOpenPattern = Regex("""^\s*<details(\s[^>]*)?>\s*$""", RegexOption.IGNORE_CASE)
private val DetailsClosePattern = Regex("""^\s*</details>\s*$""", RegexOption.IGNORE_CASE)
private val SummaryPattern = Regex(
    """<summary>(.*?)</summary>""",
    setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
)
private val HtmlTagPattern = Regex("""<[^>]+>""")

/** Splits prose and GFM-shaped tables without interpreting pipes inside code spans. */
internal fun parseMarkdownBlocks(source: String): List<MarkdownBlock> {
    val lines = source.lines()
    val blocks = mutableListOf<MarkdownBlock>()
    val prose = mutableListOf<String>()

    fun flushProse() {
        if (prose.isEmpty()) return
        blocks += MarkdownBlock.Prose(prose.toList())
        prose.clear()
    }

    var index = 0
    while (index < lines.size) {
        val line = lines[index]
        val image = ImageLinePattern.matchEntire(line)
        if (image != null) {
            flushProse()
            blocks += MarkdownBlock.Image(alt = image.groupValues[1], url = image.groupValues[2])
            index += 1
            continue
        }
        if (DetailsOpenPattern.matches(line)) {
            val open = line.contains("open", ignoreCase = true)
            val body = mutableListOf<String>()
            var cursor = index + 1
            var closed = false
            while (cursor < lines.size) {
                if (DetailsClosePattern.matches(lines[cursor])) {
                    closed = true
                    break
                }
                body += lines[cursor]
                cursor += 1
            }
            val rawBody = body.joinToString("\n")
            val summaryMatch = SummaryPattern.find(rawBody)
            val summary = summaryMatch?.groupValues?.get(1)
                ?.let { HtmlTagPattern.replace(it, "") }
                ?.trim()
                .orEmpty()
                .ifBlank { "Details" }
            val inner = if (summaryMatch != null) {
                rawBody.removeRange(summaryMatch.range).trim()
            } else {
                rawBody.trim()
            }
            flushProse()
            blocks += MarkdownBlock.Details(summary = summary, body = inner, open = open)
            index = if (closed) cursor + 1 else lines.size
            continue
        }
        val delimiter = FencePattern.find(line)
        if (delimiter != null) {
            val marker = delimiter.groupValues[1]
            val open = Fence(marker[0], marker.length)
            val language = delimiter.groupValues[2].trim().takeIf { it.isNotEmpty() }
            val code = mutableListOf<String>()
            var cursor = index + 1
            var closed = false
            while (cursor < lines.size) {
                val close = FencePattern.find(lines[cursor])
                if (close != null &&
                    close.groupValues[1][0] == open.marker &&
                    close.groupValues[1].length >= open.length &&
                    close.groupValues[2].isBlank()
                ) {
                    closed = true
                    break
                }
                code += lines[cursor]
                cursor += 1
            }
            flushProse()
            blocks += MarkdownBlock.Code(language = language, code = code.joinToString("\n"))
            index = if (closed) cursor + 1 else lines.size
            continue
        }
        val next = lines.getOrNull(index + 1)
        if (next != null) {
            val header = splitMarkdownTableRow(line)
            val separator = splitMarkdownTableRow(next)
            if (isMarkdownTable(line, next, header, separator)) {
                flushProse()
                val rows = mutableListOf(header)
                var rowIndex = index + 2
                while (rowIndex < lines.size) {
                    val rowLine = lines[rowIndex]
                    if (FencePattern.containsMatchIn(rowLine)) break
                    if (rowLine.isBlank() || !containsTablePipe(rowLine)) break
                    rows += splitMarkdownTableRow(rowLine)
                    rowIndex += 1
                }
                blocks += MarkdownBlock.Table(
                    rows = normalizeMarkdownTable(rows),
                    alignments = separator.map(::markdownColumnAlignment),
                )
                index = rowIndex
                continue
            }
        }

        prose += line
        index += 1
    }
    flushProse()
    return blocks
}

private fun isMarkdownTable(
    headerLine: String,
    separatorLine: String,
    header: List<String>,
    separator: List<String>,
): Boolean = header.isNotEmpty() && header.size == separator.size &&
    containsTablePipe(headerLine) && containsTablePipe(separatorLine) &&
    separator.all { it.trim().matches(TableSeparatorCell) }

private fun markdownColumnAlignment(cell: String): MarkdownColumnAlignment {
    val value = cell.trim()
    val left = value.startsWith(':')
    val right = value.endsWith(':')
    return when {
        left && right -> MarkdownColumnAlignment.CENTER
        left -> MarkdownColumnAlignment.LEFT
        right -> MarkdownColumnAlignment.RIGHT
        else -> MarkdownColumnAlignment.DEFAULT
    }
}

private fun containsTablePipe(line: String): Boolean {
    val spans = codeSpanRanges(line)
    var spanIndex = 0
    var index = 0
    while (index < line.length) {
        while (spanIndex < spans.size && index >= spans[spanIndex].endExclusive) spanIndex += 1
        val inCode = spanIndex < spans.size && index >= spans[spanIndex].start
        if (line[index] == '\\') {
            val start = index
            while (index < line.length && line[index] == '\\') index += 1
            val slashes = index - start
            if (index < line.length && line[index] == '|' && slashes % 2 == 1) index += 1
            continue
        }
        if (line[index] == '|' && !inCode) return true
        index += 1
    }
    return false
}

/**
 * Splits one table row, honoring escaped pipes and matched backtick code spans.
 * One optional outer pipe at either edge is structural, not a cell.
 */
internal fun splitMarkdownTableRow(line: String): List<String> {
    val cells = mutableListOf<String>()
    val current = StringBuilder()
    val spans = codeSpanRanges(line)
    var spanIndex = 0
    var index = 0
    while (index < line.length) {
        while (spanIndex < spans.size && index >= spans[spanIndex].endExclusive) spanIndex += 1
        val inCode = spanIndex < spans.size && index >= spans[spanIndex].start
        val char = line[index]
        if (char == '\\') {
            val start = index
            while (index < line.length && line[index] == '\\') index += 1
            val slashes = index - start
            if (!inCode && index < line.length && line[index] == '|') {
                current.append("\\".repeat(slashes / 2))
                if (slashes % 2 == 1) {
                    current.append('|')
                    index += 1
                }
            } else {
                current.append("\\".repeat(slashes))
            }
            continue
        }
        if (char == '|' && !inCode) {
            cells += current.toString().trim()
            current.clear()
        } else {
            current.append(char)
        }
        index += 1
    }
    cells += current.toString().trim()

    val trimmed = line.trim()
    if (trimmed.startsWith('|') && cells.firstOrNull()?.isEmpty() == true) {
        cells.removeAt(0)
    }
    if (trimmed.endsWith('|') && !isEscaped(trimmed, trimmed.lastIndex) &&
        cells.lastOrNull()?.isEmpty() == true && cells.isNotEmpty()
    ) {
        cells.removeAt(cells.lastIndex)
    }
    return cells
}

private fun isEscaped(value: String, index: Int): Boolean {
    var slashes = 0
    var cursor = index - 1
    while (cursor >= 0 && value[cursor] == '\\') {
        slashes += 1
        cursor -= 1
    }
    return slashes % 2 == 1
}

/** Matches each backtick run with the next equal-length run; unmatched runs stay literal. */
private fun codeSpanRanges(line: String): List<CodeSpan> {
    val runs = mutableListOf<BacktickRun>()
    var index = 0
    while (index < line.length) {
        if (line[index] == '\\') {
            val start = index
            while (index < line.length && line[index] == '\\') index += 1
            val slashes = index - start
            if (index < line.length && line[index] == '`' && slashes % 2 == 1) index += 1
            continue
        }
        if (line[index] != '`') {
            index += 1
            continue
        }
        val start = index
        while (index < line.length && line[index] == '`') index += 1
        runs += BacktickRun(start, index, index - start)
    }
    if (runs.size < 2) return emptyList()

    val nextSameLength = IntArray(runs.size) { -1 }
    val nextByLength = mutableMapOf<Int, Int>()
    for (runIndex in runs.indices.reversed()) {
        val length = runs[runIndex].length
        nextSameLength[runIndex] = nextByLength[length] ?: -1
        nextByLength[length] = runIndex
    }

    val spans = mutableListOf<CodeSpan>()
    var runIndex = 0
    while (runIndex < runs.size) {
        val closing = nextSameLength[runIndex]
        if (closing < 0) {
            runIndex += 1
            continue
        }
        spans += CodeSpan(runs[runIndex].start, runs[closing].endExclusive)
        runIndex = closing + 1
    }
    return spans
}

/** GFM pads short body rows with empty cells and ignores cells beyond the header. */
private fun normalizeMarkdownTable(rows: List<List<String>>): List<List<String>> {
    val columns = rows.first().size
    return rows.map { row -> List(columns) { column -> row.getOrNull(column).orEmpty() } }
}
