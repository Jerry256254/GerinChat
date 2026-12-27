package cz.kuclab.hertzchat.network.agent.account

import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GerinAccountApiTest {
    private data class Captured(
        val method: String,
        val path: String,
        val query: String?,
        val authorization: String?,
        val vaultToken: String?,
        val body: String,
    )

    private fun api(
        status: Int = 200,
        body: String = "{}",
        onRequest: (Captured) -> Unit = {},
    ): GerinAccountApi {
        val interceptor = Interceptor { chain ->
            val request = chain.request()
            val buffer = okio.Buffer()
            request.body?.writeTo(buffer)
            onRequest(
                Captured(
                    method = request.method,
                    path = request.url.encodedPath,
                    query = request.url.encodedQuery,
                    authorization = request.header("Authorization"),
                    vaultToken = request.header("X-Gerin-Vault-Token"),
                    body = buffer.readUtf8(),
                ),
            )
            Response.Builder()
                .request(request)
                .protocol(Protocol.HTTP_1_1)
                .code(status)
                .message("unit-test")
                .body(body.toResponseBody("application/json".toMediaType()))
                .build()
        }
        return GerinAccountApi("https://unit.test/app/api/agent/channel/v1", OkHttpClient.Builder().addInterceptor(interceptor).build())
    }

    private val usageBody =
        """{"subscription":{"active":true,"lifetime":false},"allowance":{"active":true,"lifetime":false,"connected":true},"usage":{"messages":1,"inputTokens":2,"outputTokens":3,"days":[]}}"""

    @Test
    fun `usage uses the live GET path and bearer header`() = runBlocking {
        lateinit var captured: Captured
        val result = api(body = usageBody) { captured = it }.getUsage("access-token")
        assertEquals("GET", captured.method)
        assertEquals("/app/api/agent/channel/v1/account/usage", captured.path)
        assertEquals("Bearer access-token", captured.authorization)
        assertNull(captured.vaultToken)
        assertEquals(1L, result.usage.messages)
    }

    @Test
    fun `brain node and skill detail and dream file use validated query params`() = runBlocking {
        val captured = mutableListOf<Captured>()
        val client = api(
            body = """{"node":{"id":"hermes/SOUL.md","content":"x"}}""",
        ) { captured += it }
        client.getBrainNode("access-token", "hermes/SOUL.md")
        assertEquals("/app/api/agent/channel/v1/account/brain", captured[0].path)
        assertEquals("node=hermes%2FSOUL.md", captured[0].query)

        val skillClient = api(body = """{"content":"x"}""") { captured += it }
        skillClient.getSkillDetail("access-token", "skills/demo/SKILL.md")
        assertEquals("path=skills%2Fdemo%2FSKILL.md", captured[1].query)

        val dreamClient = api(body = """{"content":"x"}""") { captured += it }
        dreamClient.getDreamFile("access-token", "2026-12-22.md")
        assertEquals("file=2026-12-22.md", captured[2].query)
    }

    @Test
    fun `connector connect sends vault header and credentials body`() = runBlocking {
        lateinit var captured: Captured
        api { captured = it }.connectConnector(
            "access-token",
            "vault-token",
            "github",
            mapOf("token" to "secret-value"),
        )
        assertEquals("POST", captured.method)
        assertEquals("/app/api/agent/channel/v1/account/connectors", captured.path)
        assertEquals("Bearer access-token", captured.authorization)
        assertEquals("vault-token", captured.vaultToken)
        assertTrue(captured.body.contains("\"provider\":\"github\""))
        assertTrue(captured.body.contains("\"token\":\"secret-value\""))
    }

    @Test
    fun `connector disconnect uses DELETE with provider query and vault header`() = runBlocking {
        lateinit var captured: Captured
        api { captured = it }.disconnectConnector("access-token", "vault-token", "github")
        assertEquals("DELETE", captured.method)
        assertEquals("provider=github", captured.query)
        assertEquals("vault-token", captured.vaultToken)
    }

    @Test
    fun `calendar connect disconnect and sync all require the vault token`() = runBlocking {
        val captured = mutableListOf<Captured>()
        val client = api { captured += it }
        client.connectCalendar("access-token", "vault-token", "https://cal.example.com/feed.ics", "Europe/Prague")
        client.disconnectCalendar("access-token", "vault-token")
        client.syncCalendar("access-token", "vault-token")
        assertEquals("POST", captured[0].method)
        assertEquals("/app/api/agent/channel/v1/account/connections/calendar", captured[0].path)
        assertEquals("vault-token", captured[0].vaultToken)
        assertTrue(captured[0].body.contains("\"icsUrl\":\"https://cal.example.com/feed.ics\""))
        assertEquals("DELETE", captured[1].method)
        assertEquals("vault-token", captured[1].vaultToken)
        assertEquals("POST", captured[2].method)
        assertEquals("/app/api/agent/channel/v1/account/connections/calendar/sync", captured[2].path)
        assertEquals("vault-token", captured[2].vaultToken)
        assertEquals("Bearer access-token", captured[2].authorization)
    }

    @Test
    fun `gmail connect and disconnect require the vault token`() = runBlocking {
        val captured = mutableListOf<Captured>()
        val client = api { captured += it }
        client.connectGmail("access-token", "vault-token", "user@gmail.com", "abcdefghijklmnop", "Personal")
        client.disconnectGmail("access-token", "vault-token", "user@gmail.com")
        assertEquals("POST", captured[0].method)
        assertEquals("/app/api/agent/channel/v1/account/connections/gmail", captured[0].path)
        assertEquals("vault-token", captured[0].vaultToken)
        assertTrue(captured[0].body.contains("\"appPassword\":\"abcdefghijklmnop\""))
        assertTrue(captured[0].body.contains("\"label\":\"Personal\""))
        assertEquals("DELETE", captured[1].method)
        assertEquals("address=user%40gmail.com", captured[1].query)
        assertEquals("vault-token", captured[1].vaultToken)
    }

    @Test
    fun `schedule action and watch mutations use write endpoints without vault header`() = runBlocking {
        val captured = mutableListOf<Captured>()
        val client = api { captured += it }
        val taskId = "123e4567-e89b-42d3-a456-556642440000"
        client.scheduleAction("access-token", "pause", taskId)
        client.createWatch("access-token", "https://example.com", null, "zmena", null, 60)
        client.setWatchActive("access-token", "w1", false)
        client.deleteWatch("access-token", "w1")
        assertEquals("/app/api/agent/channel/v1/account/schedules", captured[0].path)
        assertTrue(captured[0].body.contains("\"action\":\"pause\""))
        assertNull(captured[0].vaultToken)
        assertEquals("/app/api/agent/channel/v1/account/watches", captured[1].path)
        assertEquals("PATCH", captured[2].method)
        assertEquals("/app/api/agent/channel/v1/account/watches/w1", captured[2].path)
        assertEquals("""{"active":false}""", captured[2].body)
        assertEquals("DELETE", captured[3].method)
        assertNull(captured[3].vaultToken)
    }

    @Test
    fun `agent profile and timezone use PUT`() = runBlocking {
        val captured = mutableListOf<Captured>()
        val client = api { captured += it }
        client.putAgentProfile(
            "access-token",
            AccountAgentProfileUpdate(
                name = "Gerin",
                instructions = "Be helpful",
                behavior = "Calm",
                heartbeat = AccountHeartbeatUpdate(
                    enabled = true,
                    intervalMinutes = 60,
                    prompt = "Check",
                    conversationId = "conv-1",
                ),
            ),
        )
        client.putTimeZone("access-token", "Europe/Prague")
        client.putTimeZone("access-token", null)
        assertEquals("PUT", captured[0].method)
        assertEquals("/app/api/agent/channel/v1/account/agent-profile", captured[0].path)
        assertTrue(captured[0].body.contains("\"heartbeat\""))
        assertEquals("PUT", captured[1].method)
        assertEquals("/app/api/agent/channel/v1/account/timezone", captured[1].path)
        assertTrue(captured[1].body.contains("\"timeZone\":\"Europe/Prague\""))
        assertTrue(captured[2].body.contains("\"timeZone\":null"))
    }

    @Test
    fun `behavior uses dedicated GET and PATCH with profile version`() = runBlocking {
        val version = "a".repeat(64)
        val body = """{"behavior":"concise","version":"$version","options":["balanced","concise","thorough"]}"""
        val captured = mutableListOf<Captured>()
        val client = api(body = body) { captured += it }
        client.getBehavior("access-token")
        client.patchBehavior("access-token", "thorough", version)
        assertEquals("GET", captured[0].method)
        assertEquals("/app/api/agent/channel/v1/account/behavior", captured[0].path)
        assertEquals("PATCH", captured[1].method)
        assertTrue(captured[1].body.contains("\"behavior\":\"thorough\""))
        assertTrue(captured[1].body.contains("\"version\":\"$version\""))
    }

    @Test
    fun `calendar CRUD uses range pagination and revision`() = runBlocking {
        val id = "b42fb664-4404-42eb-a7fe-9fc2737b763e"
        val event = """{"id":"$id","revision":1,"title":"Event","date":"2026-12-24","endDate":"2026-12-24","time":"09:30","endTime":"10:30","allDay":false,"timeZone":"Europe/Prague","kind":"event","calendar":"default","notes":"test","description":"test","done":false,"status":"scheduled","createdAt":"2026-12-23T21:31:01.116Z","updatedAt":"2026-12-23T21:31:01.116Z","deletedAt":null}"""
        val captured = mutableListOf<Captured>()
        val listClient = api(body = """{"events":[],"total":0,"limit":500,"offset":0,"hasMore":false}""") { captured += it }
        listClient.getCalendarEvents("access-token", "2026-12-01", "2026-12-31")
        assertTrue(captured[0].query!!.contains("from=2026-12-01"))
        assertTrue(captured[0].query!!.contains("to=2026-12-31"))
        assertTrue(captured[0].query!!.contains("limit=500"))
        assertTrue(captured[0].query!!.contains("offset=0"))

        val createClient = api(status = 201, body = """{"event":$event}""") { captured += it }
        val input = AccountCalendarEventInput(
            title = "Event",
            date = "2026-12-24",
            time = "09:30",
            endTime = "10:30",
            timeZone = "Europe/Prague",
            notes = "test",
        )
        createClient.createCalendarEvent("access-token", input)
        assertEquals("POST", captured[1].method)
        assertEquals("/app/api/agent/channel/v1/account/calendar", captured[1].path)

        val patchClient = api(body = """{"event":$event}""") { captured += it }
        patchClient.updateCalendarEvent("access-token", id, 1L, input)
        assertEquals("PATCH", captured[2].method)
        assertTrue(captured[2].body.contains("\"revision\":1"))

        val deleteClient = api(body = """{"deleted":true}""") { captured += it }
        deleteClient.deleteCalendarEvent("access-token", id, 1L)
        assertEquals("DELETE", captured[3].method)
        assertEquals("revision=1", captured[3].query)
    }

    @Test
    fun `unsafe ids and paths never reach the transport`() = runBlocking {
        var calls = 0
        val client = api { calls += 1 }
        val taskId = "123e4567-e89b-42d3-a456-556642440000"
        val checks: List<() -> Unit> = listOf(
            { runBlocking { client.scheduleAction("t", "pause", "UPPERCASE-ID") } },
            { runBlocking { client.scheduleAction("t", "pause", "short") } },
            { runBlocking { client.scheduleAction("t", "run", taskId) } },
            { runBlocking { client.getBrainNode("t", "bad\u0000id") } },
            { runBlocking { client.getBrainNode("t", "") } },
            { runBlocking { client.getSkillDetail("t", "../SKILL.md") } },
            { runBlocking { client.getDreamFile("t", "../x.md") } },
            { runBlocking { client.setWatchActive("t", "../w1", true) } },
            { runBlocking { client.deleteWatch("t", "bad id") } },
            { runBlocking { client.connectConnector("t", "v", "../bad", mapOf("k" to "v")) } },
            { runBlocking { client.connectConnector("t", "v", "github", mapOf("bad key" to "v")) } },
            { runBlocking { client.connectCalendar("t", "v", "http://insecure.example/feed.ics", "Europe/Prague") } },
            { runBlocking { client.connectCalendar("t", "v", "https://cal.example.com/f.ics", "Not/AZone") } },
            { runBlocking { client.connectGmail("t", "v", "not-an-email", "abcdefghijklmnop", null) } },
            { runBlocking { client.connectGmail("t", "v", "user@gmail.com", "short", null) } },
            { runBlocking { client.createWatch("t", "http://127.0.0.1/x", null, "zmena", null, 60) } },
            { runBlocking { client.createWatch("t", "https://example.com", null, "bogus", null, 60) } },
            { runBlocking { client.createWatch("t", "https://example.com", null, "zmena", null, 5) } },
            { runBlocking { client.putTimeZone("t", "Not/AZone") } },
            { runBlocking { client.patchBehavior("t", "balanced", "stale") } },
            { runBlocking { client.getCalendarEvents("t", "2026-12-31", "2026-12-01") } },
            { runBlocking { client.deleteCalendarEvent("t", "bad-id", 1L) } },
            {
                runBlocking {
                    client.createCalendarEvent(
                        "t",
                        AccountCalendarEventInput(title = "bad", date = "2026-02-30", timeZone = "UTC"),
                    )
                }
            },
        )
        checks.forEach { check ->
            try {
                check()
                throw AssertionError("accepted unsafe input")
            } catch (expected: IllegalArgumentException) {
                // expected: require() validation fired before the transport
            }
        }
        assertEquals(0, calls)
    }

    @Test
    fun `server error body maps to AgentApiException with code`() = runBlocking {
        val client = api(
            status = 401,
            body = """{"error":{"code":"E_VAULT_LOCKED","message":"locked","retryable":false,"requestId":"req-1"}}""",
        )
        try {
            client.getUsage("access-token")
            throw AssertionError("expected AgentApiException")
        } catch (expected: cz.kuclab.hertzchat.network.agent.AgentApiException) {
            assertEquals(401, expected.httpStatus)
            assertEquals("E_VAULT_LOCKED", expected.code)
            assertEquals("req-1", expected.requestId)
        }
    }

    @Test
    fun `todos uses GET account todos with bearer and read scope path`() = runBlocking {
        lateinit var captured: Captured
        val result = api(
            body = """{"lists":[{"id":"user","items":[{"id":"u1","text":"mine","status":"open"}]},{"id":"agent","items":[]}]}""",
        ) { captured = it }.getTodos("access-token")
        assertEquals("GET", captured.method)
        assertEquals("/app/api/agent/channel/v1/account/todos", captured.path)
        assertEquals("Bearer access-token", captured.authorization)
        assertEquals("mine", result.user.items.single().text)
        assertTrue(result.agent.items.isEmpty())
    }

    @Test
    fun `browser preview status tabs input and handover use the documented paths`() = runBlocking {
        val captured = mutableListOf<Captured>()
        val jpegClient = api(body = "jpeg-bytes") { captured += it }
        // The interceptor always returns JSON content-type; preview still records the query.
        jpegClient.getBrowserPreview("access-token", "main")
        assertEquals("/app/api/agent/channel/v1/account/browser", captured.last().path)
        assertEquals("session=main", captured.last().query)

        api(body = """{"active":true,"url":"https://example.test","session":"main","pendingLogin":false,"status":"ok"}""") { captured += it }
            .getBrowserStatus("access-token", "main")
        assertEquals("session=main&status=1", captured.last().query)

        api(body = """{"tabs":[{"title":"One"}],"activeIndex":0}""") { captured += it }
            .getBrowserTabs("access-token", "main")
        assertEquals("session=main&tabs=1", captured.last().query)

        api(body = """{"handover":null}""") { captured += it }.getBrowserHandover("access-token")
        assertEquals("/app/api/agent/channel/v1/account/browser/handover", captured.last().path)

        api { captured += it }.postBrowserInput(
            "access-token",
            """{"type":"click","x":0.5,"y":0.25,"session":"main"}""",
        )
        assertEquals("POST", captured.last().method)
        assertEquals("/app/api/agent/channel/v1/account/browser/input", captured.last().path)

        api { captured += it }.postBrowserHandover("access-token", "h1", "done")
        assertEquals("POST", captured.last().method)
        assertEquals("/app/api/agent/channel/v1/account/browser/handover", captured.last().path)
        assertTrue(captured.last().body.contains("\"request\":\"h1\""))
        assertTrue(captured.last().body.contains("\"action\":\"done\""))

        api { captured += it }.postBrowserTab("access-token", "select_tab", 0, "main")
        assertEquals("/app/api/agent/channel/v1/account/browser", captured.last().path)
        assertTrue(captured.last().body.contains("select_tab"))
        assertTrue(captured.last().body.contains("\"session\":\"main\""))

        api { captured += it }.postBrowserTab("access-token", "close_tab", 1, "main")
        assertTrue(captured.last().body.contains("\"action\":\"close_tab\""))
        assertTrue(captured.last().body.contains("\"index\":1"))
    }
}
