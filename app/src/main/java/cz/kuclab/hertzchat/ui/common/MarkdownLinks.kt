package cz.kuclab.hertzchat.ui.common

import java.net.URI

internal data class MdLinkRange(
    val start: Int,
    val end: Int,
    val label: String,
    val url: String,
)

internal data class MdTaskLine(
    val indent: String,
    val checked: Boolean,
    val rest: String,
)

/** Only validated HTTPS destinations may leave the app through LinkAnnotation.Url. */
internal fun httpsUrlOrNull(url: String): String? {
    if (url.isBlank() || url.length > 2_048 || url.any { it.isWhitespace() }) return null
    val uri = runCatching { URI(url) }.getOrNull() ?: return null
    if (uri.scheme?.lowercase() != "https") return null
    if (uri.rawUserInfo != null) return null
    if (uri.host.isNullOrBlank()) return null
    if (uri.port < -1 || uri.port == 0 || uri.port > 65_535) return null
    return url
}

private val BareHttpsUrlPattern = Regex("<((?:https://)[^\\s<>]+)>|(https://[^\\s<>]+)")
private val TrailingUrlJunk = charArrayOf('.', ',', ';', ':', '!', '?')

/** Finds GFM-style bare and angle-bracket HTTPS links in one plain-text segment. */
internal fun findBareHttpsUrls(text: String): List<MdLinkRange> =
    BareHttpsUrlPattern.findAll(text).mapNotNull { match ->
        val bracketed = match.groupValues[1].isNotEmpty()
        val raw = if (bracketed) match.groupValues[1] else match.groupValues[2]
        val url = if (bracketed) raw else raw.trimBareUrlEnding()
        httpsUrlOrNull(url)?.let { valid ->
            MdLinkRange(
                start = match.range.first,
                end = if (bracketed) match.range.last + 1 else match.range.first + valid.length,
                label = valid,
                url = valid,
            )
        }
    }.toList()

private fun String.trimBareUrlEnding(): String {
    var result = trimEnd(*TrailingUrlJunk)
    while (result.endsWith(")") && result.count { it == '(' } < result.count { it == ')' }) {
        result = result.dropLast(1).trimEnd(*TrailingUrlJunk)
    }
    return result
}

private val TaskLinePattern = Regex("^(\\s*)[-*+]\\s+\\[([ xX])]\\s+(.*)$")

/** GFM task-list marker; ordinary bullets and ordered lists keep their old rendering. */
internal fun parseTaskLine(line: String): MdTaskLine? {
    val match = TaskLinePattern.find(line) ?: return null
    return MdTaskLine(
        indent = match.groupValues[1],
        checked = match.groupValues[2].equals("x", ignoreCase = true),
        rest = match.groupValues[3],
    )
}
