package cz.kuclab.hertzchat.data.agent.features

import cz.kuclab.hertzchat.data.agent.NotPairedException
import cz.kuclab.hertzchat.network.agent.AgentSession
import cz.kuclab.hertzchat.network.agent.features.CapturedFeatureRequest
import cz.kuclab.hertzchat.network.agent.features.FakeFeatureTransport
import cz.kuclab.hertzchat.network.agent.features.GerinSpacesApi
import cz.kuclab.hertzchat.network.agent.features.galleryPageJson
import cz.kuclab.hertzchat.network.agent.features.spaceJson
import cz.kuclab.hertzchat.network.agent.features.spacePageJson
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GerinSpacesRepositoryTest {
    private class FakeSessions(
        private val session: AgentSession?,
    ) : GerinFeatureSessionAccess {
        var calls = 0
        override suspend fun <T> withFreshSession(block: suspend (AgentSession) -> T): T {
            calls += 1
            return block(session ?: throw NotPairedException())
        }
    }

    private fun session(scopes: Set<String> = setOf("gerin.agent.read", "gerin.agent.write")) = AgentSession(
        accessToken = "access-token",
        refreshToken = "refresh-token",
        expiresAtEpochMs = Long.MAX_VALUE,
        linkId = "link-1",
        conversationId = "conversation-1",
        baselineSeq = 0L,
        scopes = scopes,
    )

    private fun repository(
        sessions: GerinFeatureSessionAccess,
        handler: (CapturedFeatureRequest) -> Pair<Int, String>,
    ): Pair<GerinSpacesRepository, FakeFeatureTransport> {
        val transport = FakeFeatureTransport(handler)
        return GerinSpacesRepository(sessions, GerinSpacesApi("https://unit.test", transport.client)) to transport
    }

    @Test
    fun `load fills list and pagination state`() = runBlocking {
        val (repo, transport) = repository(FakeSessions(session())) { _ ->
            200 to spacePageJson("space-1", "space-2", total = 5, hasMore = true)
        }
        repo.load()
        assertEquals(2, repo.spaces.value.size)
        assertEquals(5, repo.pagination.value.total)
        assertTrue(repo.pagination.value.hasMore)
        assertEquals(false, repo.busy.value)
        assertNull(repo.errorCode.value)
        assertEquals("Bearer access-token", transport.requests.single().authorization)
    }

    @Test
    fun `loadMore appends the next page and stops at the end`() = runBlocking {
        val responses = mutableListOf(
            200 to spacePageJson("space-1", "space-2", total = 3, limit = 2, offset = 0, hasMore = true),
            200 to spacePageJson("space-3", total = 3, limit = 2, offset = 2, hasMore = false),
        )
        val (repo, transport) = repository(FakeSessions(session())) { responses.removeAt(0) }
        repo.load()
        repo.loadMore()
        assertEquals(listOf("space-1", "space-2", "space-3"), repo.spaces.value.map { it.id })
        assertEquals(2, repo.pagination.value.offset)
        assertEquals(false, repo.pagination.value.hasMore)
        repo.loadMore()
        assertEquals(2, transport.requests.size)
        assertEquals("limit=2&offset=2", transport.requests[1].query)
    }

    @Test
    fun `reset clears all state without network`() = runBlocking {
        val (repo, transport) = repository(FakeSessions(session())) { _ ->
            200 to spacePageJson("space-1", total = 1)
        }
        repo.load()
        repo.reset()
        assertTrue(repo.spaces.value.isEmpty())
        assertNull(repo.detail.value)
        assertNull(repo.errorCode.value)
        assertEquals(0, repo.pagination.value.total)
        assertEquals(1, transport.requests.size)
    }

    @Test
    fun `create prepends the new space and increments total`() = runBlocking {
        val (repo, transport) = repository(FakeSessions(session())) { request ->
            if (request.method == "POST") {
                201 to """{"space":${spaceJson("space-9", name = "Fresh")}}"""
            } else {
                200 to spacePageJson("space-1", total = 1)
            }
        }
        repo.load()
        val created = repo.create("Fresh")
        assertEquals("space-9", created?.id)
        assertEquals(listOf("space-9", "space-1"), repo.spaces.value.map { it.id })
        assertEquals(2, repo.pagination.value.total)
        assertEquals("""{"name":"Fresh"}""", transport.requests.last().body)
    }

    @Test
    fun `rename updates list and detail and sends only the name`() = runBlocking {
        val (repo, transport) = repository(FakeSessions(session())) { request ->
            when (request.method) {
                "PATCH" -> 200 to """{"space":${spaceJson("space-1", name = "Renamed")}}"""
                "GET" -> if (request.path.endsWith("/spaces/space-1")) {
                    200 to """{"space":${spaceJson("space-1")}}"""
                } else {
                    200 to spacePageJson("space-1", total = 1)
                }
                else -> 200 to spacePageJson("space-1", total = 1)
            }
        }
        repo.load()
        repo.detail("space-1")
        val renamed = repo.rename("space-1", "Renamed")
        assertEquals("Renamed", renamed?.name)
        assertEquals("Renamed", repo.spaces.value.single().name)
        assertEquals("Renamed", repo.detail.value?.name)
        val patch = transport.requests.last()
        assertEquals("PATCH", patch.method)
        assertEquals("""{"name":"Renamed"}""", patch.body)
    }

    @Test
    fun `delete removes the space and clears a matching detail`() = runBlocking {
        val (repo, transport) = repository(FakeSessions(session())) { request ->
            when (request.method) {
                "DELETE" -> 200 to """{"deleted":true}"""
                "GET" -> if (request.path.endsWith("/spaces/space-1")) {
                    200 to """{"space":${spaceJson("space-1")}}"""
                } else {
                    200 to spacePageJson("space-1", "space-2", total = 2)
                }
                else -> 200 to spacePageJson("space-1", "space-2", total = 2)
            }
        }
        repo.load()
        repo.detail("space-1")
        assertTrue(repo.delete("space-1"))
        assertEquals(listOf("space-2"), repo.spaces.value.map { it.id })
        assertNull(repo.detail.value)
        assertEquals(1, repo.pagination.value.total)
        assertEquals("DELETE", transport.requests.last().method)
    }

    @Test
    fun `moderation errors surface their code and clear busy`() = runBlocking {
        val (repo, _) = repository(FakeSessions(session())) { _ ->
            403 to """{"error":{"code":"E_SPACE_REJECTED"}}"""
        }
        val created = repo.create("Rejected name")
        assertNull(created)
        assertEquals("E_SPACE_REJECTED", repo.errorCode.value)
        assertEquals(false, repo.busy.value)
        assertTrue(repo.spaces.value.isEmpty())
    }

    @Test
    fun `not found detail surfaces E_NOT_FOUND`() = runBlocking {
        val (repo, _) = repository(FakeSessions(session())) { _ ->
            404 to """{"error":{"code":"E_NOT_FOUND"}}"""
        }
        assertNull(repo.detail("space-404"))
        assertEquals("E_NOT_FOUND", repo.errorCode.value)
        assertNull(repo.detail.value)
    }

    @Test
    fun `missing scopes never reach the transport`() = runBlocking {
        val readOnly = FakeSessions(session(scopes = setOf("gerin.agent.read")))
        val (repo, transport) = repository(readOnly) { _ -> 200 to spacePageJson("space-1") }
        assertNull(repo.create("x"))
        assertEquals("E_FORBIDDEN_SCOPE", repo.errorCode.value)
        assertTrue(transport.requests.isEmpty())

        val writeOnly = FakeSessions(session(scopes = setOf("gerin.agent.write")))
        val (repo2, transport2) = repository(writeOnly) { _ -> 200 to spacePageJson("space-1") }
        repo2.load()
        assertEquals("E_FORBIDDEN_SCOPE", repo2.errorCode.value)
        assertTrue(transport2.requests.isEmpty())
    }

    @Test
    fun `not paired maps to NOT_PAIRED`() = runBlocking {
        val (repo, transport) = repository(FakeSessions(null)) { _ -> 200 to spacePageJson("space-1") }
        repo.load()
        assertEquals("NOT_PAIRED", repo.errorCode.value)
        assertTrue(transport.requests.isEmpty())
    }

    @Test
    fun `invalid ids throw before any request`() = runBlocking {
        val (repo, transport) = repository(FakeSessions(session())) { _ -> 200 to spacePageJson("space-1") }
        try {
            repo.rename("../bad", "name")
            throw AssertionError("accepted unsafe id")
        } catch (expected: IllegalArgumentException) {
            // expected
        }
        try {
            repo.delete("a b")
            throw AssertionError("accepted unsafe id")
        } catch (expected: IllegalArgumentException) {
            // expected
        }
        try {
            repo.detail("")
            throw AssertionError("accepted unsafe id")
        } catch (expected: IllegalArgumentException) {
            // expected
        }
        assertTrue(transport.requests.isEmpty())
    }

    @Test
    fun `gallery helper json stays parseable for shared fixtures`() {
        // Guards the shared test fixtures used by both feature test packages.
        assertTrue(galleryPageJson("g-1").contains("\"total\":1"))
    }
}
