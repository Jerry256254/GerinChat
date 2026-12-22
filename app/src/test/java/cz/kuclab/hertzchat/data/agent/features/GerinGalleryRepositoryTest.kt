package cz.kuclab.hertzchat.data.agent.features

import cz.kuclab.hertzchat.network.agent.features.CapturedFeatureRequest
import cz.kuclab.hertzchat.network.agent.features.FakeFeatureTransport
import cz.kuclab.hertzchat.network.agent.features.GerinGalleryApi
import cz.kuclab.hertzchat.network.agent.features.galleryPageJson
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GerinGalleryRepositoryTest {
    private fun repository(
        handler: (CapturedFeatureRequest) -> Pair<Int, String>,
    ): Pair<GerinGalleryRepository, FakeFeatureTransport> {
        val transport = FakeFeatureTransport(handler)
        return GerinGalleryRepository(GerinGalleryApi("https://unit.test", transport.client)) to transport
    }

    @Test
    fun `search sets the query and loads the first page`() = runBlocking {
        val (repo, transport) = repository { _ ->
            200 to galleryPageJson("g-1", "g-2", total = 4, limit = 2)
        }
        repo.search("  cats  ")
        assertEquals("cats", repo.query.value)
        assertEquals(2, repo.spaces.value.size)
        assertEquals(4, repo.pagination.value.total)
        assertTrue(repo.pagination.value.hasMore)
        val captured = transport.requests.single()
        assertNull("gallery must stay public", captured.authorization)
        assertTrue(captured.query.orEmpty().contains("q=cats"))
        assertTrue(captured.query.orEmpty().contains("limit=60"))
    }

    @Test
    fun `loadMore appends the next page`() = runBlocking {
        val responses = mutableListOf(
            200 to galleryPageJson("g-1", "g-2", total = 3, limit = 2, offset = 0),
            200 to galleryPageJson("g-3", total = 3, limit = 2, offset = 2),
        )
        val (repo, transport) = repository { responses.removeAt(0) }
        repo.load()
        repo.loadMore()
        assertEquals(listOf("g-1", "g-2", "g-3"), repo.spaces.value.map { it.id })
        assertEquals(false, repo.pagination.value.hasMore)
        repo.loadMore()
        assertEquals(2, transport.requests.size)
        assertTrue(transport.requests[1].query.orEmpty().contains("offset=2"))
    }

    @Test
    fun `errors fall back to an empty page`() = runBlocking {
        val (repo, _) = repository { _ ->
            500 to """{"error":{"code":"E_GALLERY_UNAVAILABLE"}}"""
        }
        repo.load()
        assertTrue(repo.spaces.value.isEmpty())
        assertEquals(0, repo.pagination.value.total)
        assertEquals(false, repo.pagination.value.hasMore)
        assertEquals("E_GALLERY_UNAVAILABLE", repo.errorCode.value)
        assertEquals(false, repo.busy.value)
    }

    @Test
    fun `malformed responses also fall back to empty`() = runBlocking {
        val (repo, _) = repository { _ -> 200 to "not json" }
        repo.load()
        assertTrue(repo.spaces.value.isEmpty())
        assertEquals(0, repo.pagination.value.total)
        assertEquals("CONTRACT_OR_NETWORK_ERROR", repo.errorCode.value)
    }

    @Test
    fun `reset clears query list and pagination`() = runBlocking {
        val (repo, transport) = repository { _ -> 200 to galleryPageJson("g-1", total = 1) }
        repo.search("cats")
        repo.reset()
        assertEquals("", repo.query.value)
        assertTrue(repo.spaces.value.isEmpty())
        assertNull(repo.errorCode.value)
        assertEquals(0, repo.pagination.value.total)
        assertEquals(1, transport.requests.size)
    }

    @Test
    fun `setQuery alone performs no request`() = runBlocking {
        val (repo, transport) = repository { _ -> 200 to galleryPageJson("g-1") }
        repo.setQuery("dogs")
        assertEquals("dogs", repo.query.value)
        assertTrue(transport.requests.isEmpty())
    }
}
