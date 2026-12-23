package cz.kuclab.hertzchat.network.agent.features

import java.net.URI

private const val SPACE_SCAN_MAX_CHARS = 4_096
private const val SPACE_CARD_MAX_ITEMS = 8

private val SPACE_MARKDOWN_LINK = Regex("\\[([^\\]\\n]{0,120})]\\((https?://[^\\s)]+)\\)")
private val SPACE_RAW_URL = Regex("https?://[^\\s<>()\\]]+")
private val SPACE_BARE_PATH = Regex(
    "(?<![A-Za-z0-9.-])/app/spaces/([A-Za-z0-9._-]{1,128})/?(?![A-Za-z0-9._/?#-])",
)
private val SPACE_ACTION_PATH = Regex("^/app/spaces/([A-Za-z0-9._-]{1,128})/?$")

internal data class GerinSpaceRef(val id: String, val label: String?)

/** A live, account-matched Space attachment rendered below an agent message. */
data class GerinSpaceCard(
    val id: String,
    val name: String,
    val url: String,
    val isPublic: Boolean,
)

/** Parses only bounded, validated Space references; arbitrary links never become cards. */
internal fun parseGerinSpaceRefs(text: String): List<GerinSpaceRef> {
    if (text.isBlank()) return emptyList()
    val scan = text.take(SPACE_SCAN_MAX_CHARS)
    val refs = linkedMapOf<String, GerinSpaceRef>()

    fun add(id: String, label: String?) {
        if (!isValidAgentSpaceId(id)) return
        if (id !in refs && refs.size >= SPACE_CARD_MAX_ITEMS) return
        refs.putIfAbsent(id, GerinSpaceRef(id, label?.trim()?.takeIf { it.isNotEmpty() }))
    }

    SPACE_MARKDOWN_LINK.findAll(scan).forEach { match ->
        val url = match.groupValues[2].trimSpaceUrlEnding()
        val id = spaceIdFromActionUrl(url) ?: return@forEach
        add(id, match.groupValues[1])
    }
    SPACE_RAW_URL.findAll(scan).forEach { match ->
        val id = spaceIdFromActionUrl(match.value.trimSpaceUrlEnding()) ?: return@forEach
        add(id, null)
    }
    SPACE_BARE_PATH.findAll(scan).forEach { match ->
        add(match.groupValues[1].trimEnd('.'), null)
    }
    return refs.values.toList()
}

/**
 * Resolves refs and exact Space-name mentions against the authenticated live list.
 * Unknown ids stay plain text, avoiding an account-membership oracle in chat.
 */
internal fun gerinSpaceCardsForMessage(
    text: String,
    spaces: List<AgentSpace>,
): List<GerinSpaceCard> {
    if (text.isBlank() || spaces.isEmpty()) return emptyList()
    val scan = text.take(SPACE_SCAN_MAX_CHARS)
    val eligible = spaces.filter {
        it.isPublic && isValidAgentSpaceId(it.id)
    }.distinctBy { it.id }
    if (eligible.isEmpty()) return emptyList()
    val byId = eligible.associateBy { it.id }
    val cards = linkedMapOf<String, GerinSpaceCard>()

    fun add(space: AgentSpace, label: String? = null) {
        if (space.id in cards || cards.size >= SPACE_CARD_MAX_ITEMS) return
        val name = space.name.trim().ifBlank {
            label?.trim().orEmpty()
        }.ifBlank { space.id }
        cards[space.id] = GerinSpaceCard(
            id = space.id,
            name = name,
            url = "${GerinSpacesGalleryContract.BASE_URL.trimEnd('/')}/app/spaces/${space.id}",
            isPublic = space.isPublic,
        )
    }

    parseGerinSpaceRefs(scan).forEach { ref -> byId[ref.id]?.let { add(it, ref.label) } }
    eligible.forEach { space ->
        if (space.id !in cards && space.name.isNotBlank() && scan.mentionsSpace(space.name.trim())) {
            add(space)
        }
    }
    return cards.values.toList()
}

private fun spaceIdFromActionUrl(value: String): String? {
    val action = heygerinSpaceActionUrlOrNull(value) ?: return null
    val path = runCatching { URI(action).rawPath }.getOrNull() ?: return null
    val id = SPACE_ACTION_PATH.matchEntire(path.orEmpty())?.groupValues?.get(1) ?: return null
    return id.takeIf(::isValidAgentSpaceId)
}

private fun String.trimSpaceUrlEnding(): String = trimEnd('.', ',', ';', ':', '!', '?', '\'', '"')

private fun String.mentionsSpace(name: String): Boolean {
    if (name.length < 3) return false
    val boundary = Regex(
        "(?<![\\p{L}\\p{N}_])${Regex.escape(name)}(?![\\p{L}\\p{N}_])",
        RegexOption.IGNORE_CASE,
    )
    return boundary.containsMatchIn(this)
}
