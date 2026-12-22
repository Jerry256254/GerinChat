package cz.kuclab.hertzchat.network.agent.features

import cz.kuclab.hertzchat.network.agent.AgentContractException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GerinSpacesGalleryJsonTest {
    @Test
    fun `space id validation accepts only safe path segments`() {
        assertTrue(isValidAgentSpaceId("space-1"))
        assertTrue(isValidAgentSpaceId("AbC_123.x-y"))
        assertFalse(isValidAgentSpaceId(""))
        assertFalse(isValidAgentSpaceId("."))
        assertFalse(isValidAgentSpaceId(".."))
        assertFalse(isValidAgentSpaceId("../x"))
        assertFalse(isValidAgentSpaceId("a b"))
        assertFalse(isValidAgentSpaceId("a/b"))
        assertFalse(isValidAgentSpaceId("x".repeat(129)))
        assertTrue(isValidAgentSpaceId("x".repeat(128)))
    }

    @Test
    fun `heygerin public url validation is strict`() {
        assertTrue(isValidHeygerinPublicUrl("https://heygerin.com/s/space-1"))
        assertTrue(isValidHeygerinPublicUrl("https://cdn.heygerin.com/img/cover.png"))
        assertTrue(isValidHeygerinPublicUrl("https://heygerin.com:443/s/space-1"))
        assertFalse(isValidHeygerinPublicUrl("http://heygerin.com/s/space-1"))
        assertFalse(isValidHeygerinPublicUrl("https://evil.com/s/space-1"))
        assertFalse(isValidHeygerinPublicUrl("https://heygerin.com.evil.com/s/space-1"))
        assertFalse(isValidHeygerinPublicUrl("https://evilheygerin.com/s/space-1"))
        assertFalse(isValidHeygerinPublicUrl("https://user:pass@heygerin.com/s/space-1"))
        assertFalse(isValidHeygerinPublicUrl("https://heygerin.com:8443/s/space-1"))
        assertFalse(isValidHeygerinPublicUrl("javascript:alert(1)"))
        assertFalse(isValidHeygerinPublicUrl(""))
        assertFalse(isValidHeygerinPublicUrl("https://"))
    }

    @Test
    fun `space page parsing requires complete pagination metadata`() {
        val page = GerinSpacesGalleryJson.parseSpacePage(spacePageJson("space-1", total = 3, hasMore = true))
        assertEquals(1, page.spaces.size)
        assertEquals(3, page.total)
        assertTrue(page.hasMore)
        assertEquals(50, page.limit)
        assertEquals(0, page.offset)

        val missing = listOf(
            """{"spaces":[],"limit":50,"offset":0,"hasMore":false}""",
            """{"spaces":[],"total":0,"offset":0,"hasMore":false}""",
            """{"spaces":[],"total":0,"limit":50,"hasMore":false}""",
            """{"spaces":[],"total":0,"limit":50,"offset":0}""",
            """{"total":0,"limit":50,"offset":0,"hasMore":false}""",
        )
        missing.forEach { body ->
            try {
                GerinSpacesGalleryJson.parseSpacePage(body)
                throw AssertionError("accepted incomplete page: $body")
            } catch (expected: AgentContractException) {
                // expected
            }
        }
    }

    @Test
    fun `space parsing validates ids timestamps and urls`() {
        val space = GerinSpacesGalleryJson.parseSpaceWrapper("""{"space":${spaceJson("space-1")}}""")
        assertEquals("space-1", space.id)
        assertEquals("Space space-1", space.name)
        assertTrue(space.isPublic)
        assertEquals("HTML title", space.title)
        assertEquals(1797976667988L, space.createdAtEpochMs)

        val badId = spacePageJson("space-1").replace("\"id\":\"space-1\"", "\"id\":\"../bad\"")
        try {
            GerinSpacesGalleryJson.parseSpacePage(badId)
            throw AssertionError("accepted bad space id")
        } catch (expected: AgentContractException) {
            assertEquals("Invalid space id", expected.message)
        }

        val badTimestamp = spacePageJson("space-1").replace("2026-12-22T21:57:47.988Z", "not-a-date")
        try {
            GerinSpacesGalleryJson.parseSpacePage(badTimestamp)
            throw AssertionError("accepted bad timestamp")
        } catch (expected: AgentContractException) {
            // expected
        }
    }

    @Test
    fun `json null optional space fields stay absent instead of becoming literal text`() {
        val space = GerinSpacesGalleryJson.parseSpaceWrapper(
            """{"space":{"id":"space-1","name":"Space","public":true,"createdAt":"2026-12-22T21:57:47.988Z","updatedAt":"2026-12-22T21:58:00.000Z","url":null,"title":null,"description":null,"image":null}}""",
        )
        assertNull(space.url)
        assertNull(space.title)
        assertNull(space.description)
        assertNull(space.imageUrl)
    }

    @Test
    fun `delete response requires deleted true`() {
        GerinSpacesGalleryJson.parseDeleteResponse("""{"deleted":true}""")
        listOf("""{"deleted":false}""", """{}""", """{"deleted":"yes"}""").forEach { body ->
            try {
                GerinSpacesGalleryJson.parseDeleteResponse(body)
                throw AssertionError("accepted invalid delete body: $body")
            } catch (expected: AgentContractException) {
                // expected
            }
        }
    }

    @Test
    fun `gallery page derives hasMore from total`() {
        val first = GerinSpacesGalleryJson.parseGalleryPage(galleryPageJson("g-1", "g-2", total = 5, limit = 2, offset = 0))
        assertTrue(first.hasMore)
        val last = GerinSpacesGalleryJson.parseGalleryPage(galleryPageJson("g-5", total = 5, limit = 2, offset = 4))
        assertFalse(last.hasMore)
        assertEquals("g-1", first.spaces.first().id)
    }

    @Test
    fun `malformed json is a contract exception`() {
        try {
            GerinSpacesGalleryJson.parseSpacePage("not json")
            throw AssertionError("accepted malformed json")
        } catch (expected: AgentContractException) {
            assertEquals("Malformed JSON", expected.message)
        }
    }
}
