package cz.kuclab.hertzchat.network.agent.features

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GerinSpaceLinkParserTest {
    @Test
    fun `markdown raw and bare refs deduplicate and resolve live metadata`() {
        val spaces = listOf(
            space("abc123", "Aircraft Register"),
            space("def456", "Flight Plans"),
        )
        val text = """
            See [Aircraft](https://heygerin.com/app/spaces/abc123), then /app/spaces/def456.
            Again https://heygerin.com/app/spaces/abc123.
        """.trimIndent()

        val cards = gerinSpaceCardsForMessage(text, spaces)

        assertEquals(listOf("abc123", "def456"), cards.map { it.id })
        assertEquals(listOf("Aircraft Register", "Flight Plans"), cards.map { it.name })
        assertEquals(
            "https://heygerin.com/app/spaces/abc123",
            cards.first().url,
        )
        assertTrue(cards.all { it.isPublic })
    }

    @Test
    fun `exact space names match case insensitively without substring false positives`() {
        val spaces = listOf(space("abc123", "Aircraft Register"))
        assertEquals(
            listOf("abc123"),
            gerinSpaceCardsForMessage("Working with aircraft register now", spaces).map { it.id },
        )
        assertTrue(gerinSpaceCardsForMessage("Aircraft Register2 is different", spaces).isEmpty())
        assertTrue(gerinSpaceCardsForMessage("MyAircraft Register", spaces).isEmpty())
    }

    @Test
    fun `unknown ids stay text and non public spaces never become cards`() {
        val publicSpace = space("abc123", "Known", isPublic = true)
        val privateSpace = space("def456", "Private", isPublic = false)
        assertTrue(
            gerinSpaceCardsForMessage("/app/spaces/unknown", listOf(publicSpace)).isEmpty(),
        )
        assertTrue(
            gerinSpaceCardsForMessage("/app/spaces/def456", listOf(privateSpace)).isEmpty(),
        )
    }

    @Test
    fun `host userinfo port query fragment and lookalike tricks are rejected`() {
        val space = space("abc123", "Known")
        val texts = listOf(
            "[x](https://evil.example/app/spaces/abc123)",
            "https://heygerin.com@evil.example/app/spaces/abc123",
            "https://heygerin.com.evil.example/app/spaces/abc123",
            "https://heygerin.com:8443/app/spaces/abc123",
            "https://heygerin.com/app/spaces/abc123?secret=1",
            "https://heygerin.com/app/spaces/abc123#fragment",
            "https://heygerin.com/app/other/abc123",
            "/app/spaces/abc123/extra",
            "/app/spaces/abc123?secret=1",
        )
        texts.forEach { text ->
            assertTrue("Unexpected card for $text", gerinSpaceCardsForMessage(text, listOf(space)).isEmpty())
        }
    }

    @Test
    fun `invalid and overlong ids are rejected without prefix matches`() {
        val overlong = "a".repeat(129)
        val texts = listOf(
            "/app/spaces/..",
            "/app/spaces/%20",
            "/app/spaces/$overlong",
            "[x](https://heygerin.com/app/spaces/$overlong)",
        )
        texts.forEach { text -> assertTrue(parseGerinSpaceRefs(text).isEmpty()) }
    }

    @Test
    fun `scan and card count are bounded for huge messages`() {
        val spaces = (1..12).map { space("id$it", "Space $it") }
        val valid = spaces.joinToString(" ") { "/app/spaces/${it.id}" }
        assertEquals(8, gerinSpaceCardsForMessage(valid, spaces).size)

        val beyondScan = "x".repeat(4_096) + "/app/spaces/id1"
        assertTrue(gerinSpaceCardsForMessage(beyondScan, spaces).isEmpty())
    }

    private fun space(id: String, name: String, isPublic: Boolean = true) = AgentSpace(
        id = id,
        name = name,
        isPublic = isPublic,
        createdAtEpochMs = 0L,
        updatedAtEpochMs = 0L,
        url = "https://heygerin.com/s/$id",
        title = null,
        description = null,
        imageUrl = null,
    )
}
