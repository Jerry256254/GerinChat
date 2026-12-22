package cz.kuclab.hertzchat.network.agent.features

import cz.kuclab.hertzchat.network.agent.AgentApiException
import cz.kuclab.hertzchat.network.agent.AgentContractException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GerinGalleryApiTest {
    private fun api(
        status: Int = 200,
        body: String = galleryPageJson("g-1", "g-2", total = 5),
    ): Pair<GerinGalleryApi, FakeFeatureTransport> {
        val transport = FakeFeatureTransport { status to body }
        return GerinGalleryApi("https://unit.test", transport.client) to transport
    }

    @Test
    fun `gallery never sends an authorization header`() = runBlocking {
        val (api, transport) = api()
        val page = api.gallery(q = "cats", limit = 60, offset = 0)
        val captured = transport.requests.single()
        assertEquals("GET", captured.method)
        assertEquals("/app/api/agent/channel/v1/gallery", captured.path)
        assertNull("gallery must stay public", captured.authorization)
        assertEquals(2, page.spaces.size)
        assertEquals(5, page.total)
        assertTrue(page.hasMore)
        assertEquals("g-1", page.spaces[0].id)
    }

    @Test
    fun `gallery encodes the query parameter`() = runBlocking {
        val (api, transport) = api()
        api.gallery(q = "a b&c=d?")
        val query = transport.requests.single().query.orEmpty()
        assertTrue("query was: $query", query.contains("q=a%20b%26c%3Dd%3F"))
        assertTrue(query.contains("limit=60"))
        assertTrue(query.contains("offset=0"))
    }

    @Test
    fun `gallery omits a blank query and defaults to limit 60`() = runBlocking {
        val (api, transport) = api()
        api.gallery(q = "   ")
        val query = transport.requests.single().query.orEmpty()
        assertTrue("query was: $query", !query.contains("q="))
        assertTrue(query.contains("limit=60"))
    }

    @Test
    fun `gallery rejects out-of-range pagination before transport`() = runBlocking {
        val (api, transport) = api()
        try {
            api.gallery(limit = 101)
            throw AssertionError("accepted limit above max")
        } catch (expected: IllegalArgumentException) {
            // expected
        }
        try {
            api.gallery(offset = -5)
            throw AssertionError("accepted negative offset")
        } catch (expected: IllegalArgumentException) {
            // expected
        }
        assertTrue(transport.requests.isEmpty())
    }

    @Test
    fun `gallery paginates with limit and offset`() = runBlocking {
        val (api, transport) = api(body = galleryPageJson("g-3", total = 5, offset = 60))
        val page = api.gallery(limit = 60, offset = 60)
        assertEquals("limit=60&offset=60", transport.requests.single().query)
        assertEquals(60, page.offset)
        assertTrue(!page.hasMore)
    }

    @Test
    fun `gallery http errors keep their server code for the repository fallback`() = runBlocking {
        val (api, _) = api(status = 500, body = """{"error":{"code":"E_GALLERY_UNAVAILABLE"}}""")
        try {
            api.gallery()
            throw AssertionError("accepted gallery failure")
        } catch (expected: AgentApiException) {
            assertEquals(500, expected.httpStatus)
            assertEquals("E_GALLERY_UNAVAILABLE", expected.code)
        }
    }

    @Test
    fun `gallery rejects non heygerin urls inside entries`() = runBlocking {
        val bad = galleryPageJson("g-1").replace("https://heygerin.com/g/g-1.png", "https://evil.com/x.png")
        val (api, _) = api(body = bad)
        try {
            api.gallery()
            throw AssertionError("accepted bad gallery image url")
        } catch (expected: AgentContractException) {
            // expected
        }
    }

    @Test
    fun `gallery rejects malformed pagination metadata`() = runBlocking {
        val (api, _) = api(body = """{"total":5,"spaces":[],"limit":60}""")
        try {
            api.gallery()
            throw AssertionError("accepted missing offset")
        } catch (expected: AgentContractException) {
            assertEquals("offset is missing", expected.message)
        }
    }
}
