package cz.kuclab.hertzchat.data.agent.features

import cz.kuclab.hertzchat.data.agent.NotPairedException
import cz.kuclab.hertzchat.network.agent.AgentSession
import cz.kuclab.hertzchat.network.agent.account.GerinAccountApi
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GerinAccountRepositoryTest {
    private data class Captured(
        val method: String,
        val path: String,
        val query: String?,
        val vaultToken: String?,
        val body: String,
    )

    private class FakeTransport(
        private val handler: (Captured) -> Pair<Int, String>,
    ) {
        val requests = mutableListOf<Captured>()
        val client: OkHttpClient = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                val request = chain.request()
                val buffer = okio.Buffer()
                request.body?.writeTo(buffer)
                val captured = Captured(
                    method = request.method,
                    path = request.url.encodedPath,
                    query = request.url.encodedQuery,
                    vaultToken = request.header("X-Gerin-Vault-Token"),
                    body = buffer.readUtf8(),
                )
                requests += captured
                val (status, body) = handler(captured)
                Response.Builder()
                    .request(request)
                    .protocol(Protocol.HTTP_1_1)
                    .code(status)
                    .message("unit-test")
                    .body(body.toResponseBody("application/json".toMediaType()))
                    .build()
            })
            .build()
    }

    private class FakeSessions(
        private val session: AgentSession?,
    ) : GerinFeatureSessionAccess {
        override suspend fun <T> withFreshSession(block: suspend (AgentSession) -> T): T =
            block(session ?: throw NotPairedException())
    }

    /** Retained only as a test fixture marker; production has no vault-token seam. */
    private class FakeVaultAccess(
        @Suppress("UNUSED_PARAMETER") session: AgentSession?,
        @Suppress("UNUSED_PARAMETER") token: String?,
    ) {
        val tokens = mutableListOf<String>()
        var locked: Boolean = false
    }

    private fun session(scopes: Set<String> = setOf("gerin.agent.read", "gerin.agent.write", "gerin.agent.vault")) =
        AgentSession(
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
        @Suppress("UNUSED_PARAMETER") vault: FakeVaultAccess,
        handler: (Captured) -> Pair<Int, String>,
    ): Pair<GerinAccountRepository, FakeTransport> {
        val transport = FakeTransport(handler)
        val repository = GerinAccountRepository(
            sessions,
            GerinAccountApi("https://unit.test/app/api/agent/channel/v1", transport.client),
        )
        return repository to transport
    }

    private val usageBody =
        """{"subscription":{"active":true,"lifetime":false},"allowance":{"active":true,"lifetime":false,"connected":true},"usage":{"messages":1,"inputTokens":2,"outputTokens":3,"days":[]}}"""

    private val connectionsBody =
        """{"calendar":{"connected":false},"gmail":{"connected":false,"accounts":[]},"email":{"connected":false,"accounts":[]}}"""

    @Test
    fun `load publishes section data`() = runBlocking {
        val vault = FakeVaultAccess(session(), "vault-token")
        val (repo, transport) = repository(FakeSessions(session()), vault) { 200 to usageBody }
        repo.loadUsage()
        assertEquals(1L, repo.usage.value.data?.usage?.messages)
        assertFalse(repo.usage.value.busy)
        assertNull(repo.usage.value.errorCode)
        assertEquals(1, transport.requests.size)
    }

    @Test
    fun `missing read scope fails before transport`() = runBlocking {
        val vault = FakeVaultAccess(session(), "vault-token")
        val (repo, transport) = repository(FakeSessions(session(emptySet())), vault) { 200 to usageBody }
        repo.loadUsage()
        assertEquals("E_FORBIDDEN_SCOPE", repo.usage.value.errorCode)
        assertEquals(0, transport.requests.size)
    }

    @Test
    fun `not paired surfaces NOT_PAIRED without transport`() = runBlocking {
        val vault = FakeVaultAccess(null, null)
        val (repo, transport) = repository(FakeSessions(null), vault) { 200 to usageBody }
        repo.loadUsage()
        assertEquals("NOT_PAIRED", repo.usage.value.errorCode)
        assertEquals(0, transport.requests.size)
    }

    @Test
    fun `vault mutation without vault scope never reaches transport`() = runBlocking {
        val vault = FakeVaultAccess(session(), "vault-token").apply { locked = true }
        val scopes = setOf("gerin.agent.read", "gerin.agent.write")
        val (repo, transport) = repository(FakeSessions(session(scopes)), vault) { 200 to "{}" }
        assertFalse(repo.connectConnector("github", mapOf("token" to "secret")))
        assertEquals("E_FORBIDDEN_SCOPE", repo.connectors.value.errorCode)
        assertEquals(0, transport.requests.size)
        assertTrue(vault.tokens.isEmpty())
    }

    @Test
    fun `connector connect uses bearer only and reloads the list`() = runBlocking {
        val vault = FakeVaultAccess(session(), "vault-token")
        val (repo, transport) = repository(FakeSessions(session()), vault) { request ->
            if (request.method == "GET") {
                200 to """{"providers":[{"id":"github","name":"GitHub","fields":[],"connected":true,"account":"octocat"}]}"""
            } else {
                200 to "{}"
            }
        }
        assertTrue(repo.connectConnector("github", mapOf("token" to "secret")))
        assertTrue(vault.tokens.isEmpty())
        val post = transport.requests.first { it.method == "POST" }
        assertNull(post.vaultToken)
        assertEquals("/app/api/agent/channel/v1/account/connectors", post.path)
        // success reloads the connector list
        assertEquals("octocat", repo.connectors.value.data?.single()?.account)
        assertNull(repo.connectors.value.errorCode)
    }

    @Test
    fun `calendar sync requires vault scope but no unlock token`() = runBlocking {
        val vault = FakeVaultAccess(session(), "vault-token")
        val (repo, transport) = repository(FakeSessions(session()), vault) { request ->
            if (request.method == "GET") 200 to connectionsBody else 200 to "{}"
        }
        assertTrue(repo.syncCalendar())
        val sync = transport.requests.first { it.path.endsWith("/calendar/sync") }
        assertEquals("POST", sync.method)
        assertNull(sync.vaultToken)
        assertTrue(vault.tokens.isEmpty())
    }

    @Test
    fun `calendar sync without vault scope is refused before transport`() = runBlocking {
        val vault = FakeVaultAccess(session(), "vault-token").apply { locked = true }
        val scopes = setOf("gerin.agent.read", "gerin.agent.write")
        val (repo, transport) = repository(FakeSessions(session(scopes)), vault) { 200 to "{}" }
        assertFalse(repo.syncCalendar())
        assertEquals("E_FORBIDDEN_SCOPE", repo.connections.value.errorCode)
        assertEquals(0, transport.requests.size)
    }

    @Test
    fun `server rejection inside a vault mutation surfaces the server code`() = runBlocking {
        val vault = FakeVaultAccess(session(), "vault-token")
        val (repo, transport) = repository(FakeSessions(session()), vault) {
            400 to """{"error":{"code":"E_GMAIL_REJECTED","retryable":false}}"""
        }
        assertFalse(repo.connectGmail("user@gmail.com", "abcdefghijklmnop", null))
        assertEquals("E_GMAIL_REJECTED", repo.connections.value.errorCode)
        assertEquals(1, transport.requests.size)
    }

    @Test
    fun `gmail connect enforces max ten accounts from the accounts array`() = runBlocking {
        val vault = FakeVaultAccess(session(), "vault-token")
        val tenAccounts = (1..10).joinToString(",") { """{"address":"user$it@gmail.com"}""" }
        val (repo, transport) = repository(FakeSessions(session()), vault) { request ->
            if (request.method == "GET") {
                200 to """{"calendar":{"connected":false},"gmail":{"connected":true,"accounts":[$tenAccounts]},"email":{"connected":false,"accounts":[]}}"""
            } else {
                200 to "{}"
            }
        }
        repo.loadConnections()
        assertEquals(10, repo.connections.value.data?.gmail?.accounts?.size)
        // 11th account is rejected locally, before any transport call
        val before = transport.requests.size
        assertFalse(repo.connectGmail("new@gmail.com", "abcdefghijklmnop", null))
        assertEquals("E_INVALID_REQUEST", repo.connections.value.errorCode)
        assertEquals(before, transport.requests.size)
    }

    @Test
    fun `schedule action validates the uuid id before transport`() = runBlocking {
        val vault = FakeVaultAccess(session(), "vault-token")
        val (repo, transport) = repository(FakeSessions(session()), vault) { 200 to "{}" }
        assertFalse(repo.scheduleAction("pause", "UPPERCASE-ID"))
        assertFalse(repo.scheduleAction("pause", "short"))
        assertEquals("E_INVALID_REQUEST", repo.schedules.value.errorCode)
        assertEquals(0, transport.requests.size)
    }

    @Test
    fun `schedule resume 402 surfaces E_SUBSCRIPTION`() = runBlocking {
        val vault = FakeVaultAccess(session(), "vault-token")
        val taskId = "123e4567-e89b-42d3-a456-556642440000"
        val (repo, transport) = repository(FakeSessions(session()), vault) { request ->
            if (request.method == "GET") {
                200 to """{"tasks":[]}"""
            } else {
                402 to """{"error":{"code":"E_SUBSCRIPTION","retryable":false}}"""
            }
        }
        assertFalse(repo.scheduleAction("resume", taskId))
        assertEquals("E_SUBSCRIPTION", repo.schedules.value.errorCode)
        assertEquals(1, transport.requests.count { it.method == "POST" })
    }

    @Test
    fun `watch creation rejects private urls before transport`() = runBlocking {
        val vault = FakeVaultAccess(session(), "vault-token")
        val (repo, transport) = repository(FakeSessions(session()), vault) { 200 to "{}" }
        assertFalse(repo.createWatch("http://192.168.1.1/admin", null, "zmena", null, 60))
        assertEquals("E_INVALID_REQUEST", repo.watches.value.errorCode)
        assertEquals(0, transport.requests.size)
    }

    @Test
    fun `watch toggle and delete use the watch id path`() = runBlocking {
        val vault = FakeVaultAccess(session(), "vault-token")
        val (repo, transport) = repository(FakeSessions(session()), vault) { request ->
            if (request.method == "GET") 200 to """{"watches":[]}""" else 200 to "{}"
        }
        assertTrue(repo.setWatchActive("w1", false))
        assertTrue(repo.deleteWatch("w1"))
        val patch = transport.requests.first { it.method == "PATCH" }
        assertEquals("/app/api/agent/channel/v1/account/watches/w1", patch.path)
        val delete = transport.requests.first { it.method == "DELETE" }
        assertEquals("/app/api/agent/channel/v1/account/watches/w1", delete.path)
    }

    @Test
    fun `brain node load accepts opaque ids and rejects controls`() = runBlocking {
        val vault = FakeVaultAccess(session(), "vault-token")
        val (repo, transport) = repository(FakeSessions(session()), vault) {
            200 to """{"node":{"id":"hermes/SOUL.md","content":"# SOUL"}}"""
        }
        repo.loadBrainNode("hermes/SOUL.md")
        assertEquals("# SOUL", repo.brainNode.value.data?.content)
        assertEquals("node=hermes%2FSOUL.md", transport.requests.single().query)
        repo.loadBrainNode("bad\u0000id")
        assertEquals("E_INVALID_REQUEST", repo.brainNode.value.errorCode)
        assertEquals(1, transport.requests.size)
    }

    @Test
    fun `behavior patch uses current version and surfaces conflicts`() = runBlocking {
        val oldVersion = "a".repeat(64)
        val newVersion = "b".repeat(64)
        val vault = FakeVaultAccess(session(), "vault-token")
        var patched = false
        val (repo, transport) = repository(FakeSessions(session()), vault) { request ->
            if (request.method == "PATCH") {
                patched = true
                200 to """{"behavior":"thorough","version":"$newVersion","options":["balanced","concise","thorough"]}"""
            } else if (patched) {
                200 to """{"behavior":"thorough","version":"$newVersion","options":["balanced","concise","thorough"]}"""
            } else {
                200 to """{"behavior":"balanced","version":"$oldVersion","options":["balanced","concise","thorough"]}"""
            }
        }
        repo.loadBehavior()
        assertTrue(repo.updateBehavior("thorough", oldVersion))
        assertEquals("thorough", repo.behavior.value.data?.behavior)
        assertEquals(newVersion, repo.behavior.value.data?.version)
        assertEquals("GET", transport.requests.last().method)
        assertEquals(1, transport.requests.count { it.method == "PATCH" })

        val (conflictRepo, _) = repository(FakeSessions(session()), vault) {
            409 to """{"error":{"code":"E_VERSION_CONFLICT","retryable":false}}"""
        }
        assertFalse(conflictRepo.updateBehavior("concise", oldVersion))
        assertEquals("E_VERSION_CONFLICT", conflictRepo.behavior.value.errorCode)
    }

    @Test
    fun `native calendar CRUD needs write scope but not vault scope`() = runBlocking {
        val id = "b42fb664-4404-42eb-a7fe-9fc2737b763e"
        val event = """{"id":"$id","revision":1,"title":"Event","date":"2026-12-24","endDate":"2026-12-24","time":"09:30","endTime":"10:30","allDay":false,"timeZone":"Europe/Prague","kind":"event","calendar":"default","notes":"test","description":"test","done":false,"status":"scheduled","createdAt":"2026-12-23T21:31:01.116Z","updatedAt":"2026-12-23T21:31:01.116Z","deletedAt":null}"""
        val scopes = setOf("gerin.agent.read", "gerin.agent.write")
        val vault = FakeVaultAccess(session(scopes), null)
        val (repo, transport) = repository(FakeSessions(session(scopes)), vault) { request ->
            when (request.method) {
                "GET" -> 200 to """{"events":[],"total":0,"limit":2000,"offset":0,"hasMore":false}"""
                "POST" -> 201 to """{"event":$event}"""
                "PATCH" -> 200 to """{"event":$event}"""
                else -> 200 to ""
            }
        }
        val input = cz.kuclab.hertzchat.network.agent.account.AccountCalendarEventInput(
            title = "Event",
            date = "2026-12-24",
            time = "09:30",
            endTime = "10:30",
            timeZone = "Europe/Prague",
        )
        repo.loadCalendarEvents("2026-12-01", "2026-12-31")
        assertTrue(repo.createCalendarEvent(input))
        assertTrue(repo.updateCalendarEvent(id, 1L, input.copy(done = true)))
        assertTrue(repo.deleteCalendarEvent(id, 1L))
        assertEquals(1, transport.requests.count { it.method == "POST" })
        assertEquals(1, transport.requests.count { it.method == "PATCH" })
        assertEquals(1, transport.requests.count { it.method == "DELETE" })
        assertTrue(transport.requests.all { it.vaultToken == null })
    }

    @Test
    fun `missing write scope fails mutations before transport`() = runBlocking {
        val readOnly = session(setOf("gerin.agent.read", "gerin.agent.vault"))
        val vault = FakeVaultAccess(readOnly, "vault-token")
        val (repo, transport) = repository(FakeSessions(readOnly), vault) { 200 to "{}" }
        assertFalse(repo.deleteWatch("w1"))
        assertEquals("E_FORBIDDEN_SCOPE", repo.watches.value.errorCode)
        assertEquals(0, transport.requests.size)
    }

    @Test
    fun `newer section response wins when older request finishes last`() = runBlocking {
        val firstEntered = CompletableDeferred<Unit>()
        val releaseFirst = CompletableDeferred<Unit>()
        var calls = 0
        val vault = FakeVaultAccess(session(), "vault-token")
        val (repo, _) = repository(FakeSessions(session()), vault) {
            val call = ++calls
            if (call == 1) {
                firstEntered.complete(Unit)
                runBlocking { releaseFirst.await() }
                200 to usageBody
            } else {
                200 to usageBody.replace("\"messages\":1", "\"messages\":2")
            }
        }
        val first = async { repo.loadUsage() }
        firstEntered.await()
        val second = async { repo.loadUsage() }
        second.await()
        assertEquals(2L, repo.usage.value.data?.usage?.messages)
        releaseFirst.complete(Unit)
        first.await()
        assertEquals(2L, repo.usage.value.data?.usage?.messages)
    }

    @Test
    fun `calendar consumes every page`() = runBlocking {
        val firstId = "b42fb664-4404-42eb-a7fe-9fc2737b763e"
        val secondId = "c42fb664-4404-42eb-a7fe-9fc2737b763e"
        fun event(id: String, title: String) =
            """{"id":"$id","revision":1,"title":"$title","date":"2026-12-24","endDate":"2026-12-24","time":"09:30","endTime":"10:30","allDay":false,"timeZone":"Europe/Prague","kind":"event","calendar":"default","notes":null,"description":null,"done":false,"status":"scheduled","createdAt":null,"updatedAt":null,"deletedAt":null}"""
        val vault = FakeVaultAccess(session(), "vault-token")
        val (repo, transport) = repository(FakeSessions(session()), vault) { request ->
            if (request.query?.contains("offset=1") == true) {
                200 to """{"events":[${event(secondId, "Second")}],"total":2,"limit":2000,"offset":1,"hasMore":false}"""
            } else {
                200 to """{"events":[${event(firstId, "First")}],"total":2,"limit":2000,"offset":0,"hasMore":true}"""
            }
        }
        repo.loadCalendarEvents("2026-12-01", "2026-12-31")
        assertEquals(listOf(firstId, secondId), repo.calendarEvents.value.data?.events?.map { it.id })
        assertEquals(2, transport.requests.size)
        assertFalse(repo.calendarEvents.value.data?.hasMore == true)
    }

    @Test
    fun `calendar cannot show an older month after a newer range loads`() = runBlocking {
        val oldEntered = CompletableDeferred<Unit>()
        val releaseOld = CompletableDeferred<Unit>()
        val oldId = "b42fb664-4404-42eb-a7fe-9fc2737b763e"
        val newId = "c42fb664-4404-42eb-a7fe-9fc2737b763e"
        fun event(id: String, date: String) =
            """{"id":"$id","revision":1,"title":"Event","date":"$date","endDate":"$date","time":null,"endTime":null,"allDay":true,"timeZone":"Europe/Prague","kind":"event","calendar":"default","notes":null,"description":null,"done":false,"status":"scheduled","createdAt":null,"updatedAt":null,"deletedAt":null}"""
        val vault = FakeVaultAccess(session(), "vault-token")
        val (repo, _) = repository(FakeSessions(session()), vault) { request ->
            if (request.query?.contains("from=2026-12-01") == true) {
                oldEntered.complete(Unit)
                runBlocking { releaseOld.await() }
                200 to """{"events":[${event(oldId, "2026-12-24")}],"total":1,"limit":2000,"offset":0,"hasMore":false}"""
            } else {
                200 to """{"events":[${event(newId, "2027-01-05")}],"total":1,"limit":2000,"offset":0,"hasMore":false}"""
            }
        }
        val oldLoad = async { repo.loadCalendarEvents("2026-12-01", "2026-12-31") }
        oldEntered.await()
        val newLoad = async { repo.loadCalendarEvents("2027-01-01", "2027-01-31") }
        newLoad.await()
        assertEquals(listOf(newId), repo.calendarEvents.value.data?.events?.map { it.id })
        releaseOld.complete(Unit)
        oldLoad.await()
        assertEquals(listOf(newId), repo.calendarEvents.value.data?.events?.map { it.id })
    }

    @Test
    fun `confirmed create stays successful when a newer read supersedes it`() = runBlocking {
        val id = "b42fb664-4404-42eb-a7fe-9fc2737b763e"
        val event = """{"id":"$id","revision":1,"title":"Created","date":"2026-12-24","endDate":"2026-12-24","time":null,"endTime":null,"allDay":true,"timeZone":"Europe/Prague","kind":"event","calendar":"default","notes":null,"description":null,"done":false,"status":"scheduled","createdAt":null,"updatedAt":null,"deletedAt":null}"""
        val postEntered = CompletableDeferred<Unit>()
        val releasePost = CompletableDeferred<Unit>()
        var getCount = 0
        val vault = FakeVaultAccess(session(), "vault-token")
        val (repo, transport) = repository(FakeSessions(session()), vault) { request ->
            when (request.method) {
                "POST" -> {
                    postEntered.complete(Unit)
                    runBlocking { releasePost.await() }
                    201 to """{"event":$event}"""
                }
                "GET" -> {
                    getCount += 1
                    if (getCount == 1) {
                        200 to """{"events":[],"total":0,"limit":2000,"offset":0,"hasMore":false}"""
                    } else {
                        200 to """{"events":[$event],"total":1,"limit":2000,"offset":0,"hasMore":false}"""
                    }
                }
                else -> 200 to ""
            }
        }
        val input = cz.kuclab.hertzchat.network.agent.account.AccountCalendarEventInput(
            title = "Created",
            date = "2026-12-24",
            timeZone = "Europe/Prague",
        )
        val creating = async { repo.createCalendarEvent(input) }
        postEntered.await()
        repo.loadCalendarEvents("2026-12-01", "2026-12-31")
        assertTrue(repo.calendarEvents.value.data?.events?.isEmpty() == true)
        releasePost.complete(Unit)
        assertTrue(creating.await())
        assertEquals(listOf(id), repo.calendarEvents.value.data?.events?.map { it.id })
        assertEquals(1, transport.requests.count { it.method == "POST" })
    }

    @Test
    fun `superseded calendar pagination stops before another page`() = runBlocking {
        val oldSecondEntered = CompletableDeferred<Unit>()
        val releaseOldSecond = CompletableDeferred<Unit>()
        val newId = "c42fb664-4404-42eb-a7fe-9fc2737b763e"
        fun event(id: String, date: String) =
            """{"id":"$id","revision":1,"title":"Event","date":"$date","endDate":"$date","time":null,"endTime":null,"allDay":true,"timeZone":"Europe/Prague","kind":"event","calendar":"default","notes":null,"description":null,"done":false,"status":"scheduled","createdAt":null,"updatedAt":null,"deletedAt":null}"""
        val oldId1 = "b42fb664-4404-42eb-a7fe-9fc2737b763e"
        val oldId2 = "d42fb664-4404-42eb-a7fe-9fc2737b763e"
        val vault = FakeVaultAccess(session(), "vault-token")
        val (repo, transport) = repository(FakeSessions(session()), vault) { request ->
            val query = request.query.orEmpty()
            when {
                query.contains("from=2027-01-01") ->
                    200 to """{"events":[${event(newId, "2027-01-05")}],"total":1,"limit":2000,"offset":0,"hasMore":false}"""
                query.contains("offset=1") -> {
                    oldSecondEntered.complete(Unit)
                    runBlocking { releaseOldSecond.await() }
                    200 to """{"events":[${event(oldId2, "2026-12-25")}],"total":3,"limit":2000,"offset":1,"hasMore":true}"""
                }
                query.contains("from=2026-12-01") && query.contains("offset=0") ->
                    200 to """{"events":[${event(oldId1, "2026-12-24")}],"total":3,"limit":2000,"offset":0,"hasMore":true}"""
                else -> 200 to """{"events":[],"total":3,"limit":2000,"offset":2,"hasMore":false}"""
            }
        }
        val oldLoad = async { repo.loadCalendarEvents("2026-12-01", "2026-12-31") }
        oldSecondEntered.await()
        repo.loadCalendarEvents("2027-01-01", "2027-01-31")
        releaseOldSecond.complete(Unit)
        assertTrue(runCatching { oldLoad.await() }.isFailure)
        assertEquals(listOf(newId), repo.calendarEvents.value.data?.events?.map { it.id })
        assertEquals(2, transport.requests.count { it.query?.contains("from=2026-12-01") == true })
    }

    @Test
    fun `superseded refresh cannot change a confirmed create result`() = runBlocking {
        val createdId = "b42fb664-4404-42eb-a7fe-9fc2737b763e"
        val latestId = "c42fb664-4404-42eb-a7fe-9fc2737b763e"
        fun event(id: String) =
            """{"id":"$id","revision":1,"title":"Event","date":"2026-12-24","endDate":"2026-12-24","time":null,"endTime":null,"allDay":true,"timeZone":"Europe/Prague","kind":"event","calendar":"default","notes":null,"description":null,"done":false,"status":"scheduled","createdAt":null,"updatedAt":null,"deletedAt":null}"""
        val refreshEntered = CompletableDeferred<Unit>()
        val releaseRefresh = CompletableDeferred<Unit>()
        var getCount = 0
        val vault = FakeVaultAccess(session(), "vault-token")
        val (repo, _) = repository(FakeSessions(session()), vault) { request ->
            when (request.method) {
                "POST" -> 201 to """{"event":${event(createdId)}}"""
                "GET" -> {
                    getCount += 1
                    when (getCount) {
                        1 -> 200 to """{"events":[],"total":0,"limit":2000,"offset":0,"hasMore":false}"""
                        2 -> {
                            refreshEntered.complete(Unit)
                            runBlocking { releaseRefresh.await() }
                            200 to """{"events":[${event(createdId)}],"total":2,"limit":2000,"offset":0,"hasMore":true}"""
                        }
                        else -> 200 to """{"events":[${event(latestId)}],"total":1,"limit":2000,"offset":0,"hasMore":false}"""
                    }
                }
                else -> 200 to ""
            }
        }
        val input = cz.kuclab.hertzchat.network.agent.account.AccountCalendarEventInput(
            title = "Event",
            date = "2026-12-24",
            timeZone = "Europe/Prague",
        )
        repo.loadCalendarEvents("2026-12-01", "2026-12-31")
        val creating = async { repo.createCalendarEvent(input) }
        refreshEntered.await()
        repo.loadCalendarEvents("2026-12-01", "2026-12-31")
        releaseRefresh.complete(Unit)
        assertTrue(creating.await())
        assertEquals(listOf(latestId), repo.calendarEvents.value.data?.events?.map { it.id })
    }

    @Test
    fun `reset during automatic refresh cannot republish private rows`() = runBlocking {
        val id = "b42fb664-4404-42eb-a7fe-9fc2737b763e"
        val event = """{"id":"$id","revision":1,"title":"Private","date":"2026-12-24","endDate":"2026-12-24","time":null,"endTime":null,"allDay":true,"timeZone":"Europe/Prague","kind":"event","calendar":"default","notes":null,"description":null,"done":false,"status":"scheduled","createdAt":null,"updatedAt":null,"deletedAt":null}"""
        val refreshEntered = CompletableDeferred<Unit>()
        val releaseRefresh = CompletableDeferred<Unit>()
        var getCount = 0
        val vault = FakeVaultAccess(session(), "vault-token")
        val (repo, _) = repository(FakeSessions(session()), vault) { request ->
            when (request.method) {
                "POST" -> 201 to """{"event":$event}"""
                "GET" -> {
                    getCount += 1
                    if (getCount == 1) {
                        200 to """{"events":[],"total":0,"limit":2000,"offset":0,"hasMore":false}"""
                    } else {
                        refreshEntered.complete(Unit)
                        runBlocking { releaseRefresh.await() }
                        200 to """{"events":[$event],"total":1,"limit":2000,"offset":0,"hasMore":false}"""
                    }
                }
                else -> 200 to ""
            }
        }
        val input = cz.kuclab.hertzchat.network.agent.account.AccountCalendarEventInput(
            title = "Private",
            date = "2026-12-24",
            timeZone = "Europe/Prague",
        )
        repo.loadCalendarEvents("2026-12-01", "2026-12-31")
        val creating = async { repo.createCalendarEvent(input) }
        refreshEntered.await()
        repo.reset()
        releaseRefresh.complete(Unit)
        assertTrue(creating.await())
        assertNull(repo.calendarEvents.value.data)
        assertFalse(repo.calendarEvents.value.busy)
    }

    @Test
    fun `mutation conflict survives a newer read clearing section error`() = runBlocking {
        val oldVersion = "a".repeat(64)
        val patchEntered = CompletableDeferred<Unit>()
        val releasePatch = CompletableDeferred<Unit>()
        val vault = FakeVaultAccess(session(), "vault-token")
        val (repo, _) = repository(FakeSessions(session()), vault) { request ->
            when (request.method) {
                "PATCH" -> {
                    patchEntered.complete(Unit)
                    runBlocking { releasePatch.await() }
                    409 to """{"error":{"code":"E_VERSION_CONFLICT","retryable":false}}"""
                }
                else -> 200 to """{"behavior":"balanced","version":"$oldVersion","options":["balanced","concise","thorough"]}"""
            }
        }
        repo.loadBehavior()
        val updating = async { repo.updateBehavior("concise", oldVersion) }
        patchEntered.await()
        repo.loadBehavior()
        assertNull(repo.behavior.value.errorCode)
        releasePatch.complete(Unit)
        assertFalse(updating.await())
        assertEquals("E_VERSION_CONFLICT", repo.behavior.value.errorCode)
    }

    @Test
    fun `reset discards stale in-flight results`() = runBlocking {
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val vault = FakeVaultAccess(session(), "vault-token")
        val (repo, _) = repository(FakeSessions(session()), vault) {
            entered.complete(Unit)
            runBlocking { release.await() }
            200 to usageBody
        }
        val loading = async { repo.loadUsage() }
        entered.await()
        repo.reset()
        release.complete(Unit)
        loading.await()
        assertNull(repo.usage.value.data)
        assertFalse(repo.usage.value.busy)
    }

    @Test
    fun `network failure isolates to the section error code`() = runBlocking {
        val vault = FakeVaultAccess(session(), "vault-token")
        val (repo, _) = repository(FakeSessions(session()), vault) {
            503 to """{"error":{"code":"E_UNAVAILABLE","retryable":true}}"""
        }
        repo.loadUsage()
        assertEquals("E_UNAVAILABLE", repo.usage.value.errorCode)
        assertNull(repo.usage.value.data)
        // other sections are untouched
        assertNull(repo.connectors.value.errorCode)
    }
}
