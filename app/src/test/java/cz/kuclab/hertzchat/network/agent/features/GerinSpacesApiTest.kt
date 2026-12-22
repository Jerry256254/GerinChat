package cz.kuclab.hertzchat.network.agent.features

import cz.kuclab.hertzchat.network.agent.AgentApiException
import cz.kuclab.hertzchat.network.agent.AgentContractException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GerinSpacesApiTest {
    private fun api(
        status: Int = 200,
        body: String = spacePageJson("space-1"),
        onRequest: (CapturedFeatureRequest) -> Unit = {},
    ): Pair<GerinSpacesApi, FakeFeatureTransport> {
        val transport = FakeFeatureTransport { request ->
            onRequest(request)
            status to body
        }
        return GerinSpacesApi("https://unit.test", transport.client) to transport
    }

    @Test
    fun `list uses GET with bearer token and pagination query`() = runBlocking {
        val (api, transport) = api(body = spacePageJson("space-1", "space-2", total = 7, hasMore = true))
        val page = api.listSpaces("access-token", limit = 50, offset = 0)
        val captured = transport.requests.single()
        assertEquals("GET", captured.method)
        assertEquals("/app/api/agent/channel/v1/spaces", captured.path)
        assertEquals("limit=50&offset=0", captured.query)
        assertEquals("Bearer access-token", captured.authorization)
        assertEquals(2, page.spaces.size)
        assertEquals(7, page.total)
        assertTrue(page.hasMore)
        assertEquals("space-1", page.spaces[0].id)
        assertTrue(page.spaces[0].isPublic)
        assertEquals("https://heygerin.com/s/space-1", page.spaces[0].url)
    }

    @Test
    fun `list defaults to limit 50 and rejects out-of-range pagination before transport`() = runBlocking {
        val (api, transport) = api()
        api.listSpaces("access-token")
        assertEquals("limit=50&offset=0", transport.requests.single().query)

        val (api2, transport2) = api()
        try {
            api2.listSpaces("access-token", limit = 101)
            throw AssertionError("accepted limit above max")
        } catch (expected: IllegalArgumentException) {
            // expected
        }
        try {
            api2.listSpaces("access-token", offset = -1)
            throw AssertionError("accepted negative offset")
        } catch (expected: IllegalArgumentException) {
            // expected
        }
        assertTrue(transport2.requests.isEmpty())
    }

    @Test
    fun `create posts optional name and expects HTTP 201`() = runBlocking {
        val (api, transport) = api(status = 201, body = """{"space":${spaceJson("space-9", name = "My Space")}}""")
        val space = api.createSpace("access-token", "  My Space  ")
        val captured = transport.requests.single()
        assertEquals("POST", captured.method)
        assertEquals("/app/api/agent/channel/v1/spaces", captured.path)
        assertEquals("""{"name":"My Space"}""", captured.body)
        assertEquals("Bearer access-token", captured.authorization)
        assertEquals("space-9", space.id)
        assertEquals("My Space", space.name)

        val (api2, transport2) = api(status = 201, body = """{"space":${spaceJson("space-10")}}""")
        api2.createSpace("access-token", null)
        assertEquals("{}", transport2.requests.single().body)

        val (api3, _) = api(status = 200, body = """{"space":${spaceJson("space-11")}}""")
        try {
            api3.createSpace("access-token", "x")
            throw AssertionError("accepted wrong create status")
        } catch (expected: AgentContractException) {
            assertEquals("Create space expected HTTP 201", expected.message)
        }
    }

    @Test
    fun `rename patches only the name and never the title`() = runBlocking {
        val (api, transport) = api(body = """{"space":${spaceJson("space-1", name = "New Name")}}""")
        val space = api.renameSpace("access-token", "space-1", "New Name")
        val captured = transport.requests.single()
        assertEquals("PATCH", captured.method)
        assertEquals("/app/api/agent/channel/v1/spaces/space-1", captured.path)
        assertEquals("""{"name":"New Name"}""", captured.body)
        assertTrue(!captured.body.contains("title"))
        assertEquals("New Name", space.name)
        // The HTML title comes from the server and is not a rename input.
        assertEquals("HTML title", space.title)
    }

    @Test
    fun `detail reads the single space resource`() = runBlocking {
        val (api, transport) = api(body = """{"space":${spaceJson("space-1")}}""")
        val space = api.getSpace("access-token", "space-1")
        val captured = transport.requests.single()
        assertEquals("GET", captured.method)
        assertEquals("/app/api/agent/channel/v1/spaces/space-1", captured.path)
        assertEquals("space-1", space.id)
    }

    @Test
    fun `delete requires an explicit deleted true confirmation`() = runBlocking {
        val (api, transport) = api(body = """{"deleted":true}""")
        api.deleteSpace("access-token", "space-1")
        val captured = transport.requests.single()
        assertEquals("DELETE", captured.method)
        assertEquals("/app/api/agent/channel/v1/spaces/space-1", captured.path)

        val (api2, _) = api(body = """{"deleted":false}""")
        try {
            api2.deleteSpace("access-token", "space-1")
            throw AssertionError("accepted deleted false")
        } catch (expected: AgentContractException) {
            assertEquals("Space was not deleted", expected.message)
        }
    }

    @Test
    fun `moderation and scope errors keep their server codes`() = runBlocking {
        val cases = listOf(
            Triple(400, "E_INVALID_REQUEST", "create"),
            Triple(403, "E_SPACE_REJECTED", "create"),
            Triple(404, "E_NOT_FOUND", "get"),
            Triple(403, "E_FORBIDDEN_SCOPE", "list"),
        )
        cases.forEach { (status, code, call) ->
            val (api, _) = api(status = status, body = """{"error":{"code":"$code"}}""")
            try {
                when (call) {
                    "create" -> api.createSpace("access-token", "x")
                    "get" -> api.getSpace("access-token", "space-1")
                    else -> api.listSpaces("access-token")
                }
                throw AssertionError("accepted $code")
            } catch (expected: AgentApiException) {
                assertEquals(status, expected.httpStatus)
                assertEquals(code, expected.code)
            }
        }
    }

    @Test
    fun `unsafe space ids never reach the transport`() = runBlocking {
        val (api, transport) = api()
        val badIds = listOf("../private", "a b", ".", "..", "", "x".repeat(129), "id/with/slash")
        badIds.forEach { bad ->
            try {
                api.getSpace("access-token", bad)
                throw AssertionError("accepted unsafe id: $bad")
            } catch (expected: IllegalArgumentException) {
                // expected
            }
            try {
                api.renameSpace("access-token", bad, "name")
                throw AssertionError("accepted unsafe rename id: $bad")
            } catch (expected: IllegalArgumentException) {
                // expected
            }
            try {
                api.deleteSpace("access-token", bad)
                throw AssertionError("accepted unsafe delete id: $bad")
            } catch (expected: IllegalArgumentException) {
                // expected
            }
        }
        assertTrue(transport.requests.isEmpty())
    }

    @Test
    fun `non heygerin or non https space urls reject the response`() = runBlocking {
        val badUrls = listOf(
            "http://heygerin.com/s/space-1",
            "https://evil.com/s/space-1",
            "https://heygerin.com.evil.com/s/space-1",
            "https://user@heygerin.com/s/space-1",
        )
        badUrls.forEach { bad ->
            val (api, _) = api(body = spacePageJson("space-1").replace("https://heygerin.com/s/space-1", bad))
            try {
                api.listSpaces("access-token")
                throw AssertionError("accepted bad url: $bad")
            } catch (expected: AgentContractException) {
                // expected
            }
        }
        val (good, _) = api(body = spacePageJson("space-1"))
        assertEquals("https://heygerin.com/s/space-1", good.listSpaces("access-token").spaces.single().url)
    }

    @Test
    fun `blank rename name is rejected before transport`() = runBlocking {
        val (api, transport) = api()
        try {
            api.renameSpace("access-token", "space-1", "   ")
            throw AssertionError("accepted blank name")
        } catch (expected: IllegalArgumentException) {
            // expected
        }
        assertTrue(transport.requests.isEmpty())
        assertNull(transport.requests.firstOrNull())
    }
}
