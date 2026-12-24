package cz.kuclab.hertzchat.network.agent.account

import cz.kuclab.hertzchat.network.agent.AgentContractException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GerinAccountJsonTest {

    private fun expectContractFailure(body: String, parse: (String) -> Unit) {
        try {
            parse(body)
            throw AssertionError("expected AgentContractException for: $body")
        } catch (expected: AgentContractException) {
            // expected
        }
    }

    // ---------- usage ----------

    @Test
    fun `usage parses the documented shape`() {
        val usage = GerinAccountJson.parseUsage(
            """{"subscription":{"active":true,"state":"trial","expiresAt":"2026-12-31T23:59:59Z","lifetime":false},"allowance":{"remainingPercent":42.5,"resetAt":"2026-12-23T00:00:00Z","active":true,"lifetime":false,"connected":true},"usage":{"messages":10,"inputTokens":100,"outputTokens":50,"days":[{"date":"2026-12-22","messages":4,"inputTokens":40,"outputTokens":20}]}}""",
        )
        assertTrue(usage.subscription.active)
        assertEquals("trial", usage.subscription.state)
        assertFalse(usage.subscription.lifetime)
        assertEquals(42.5, usage.allowance.remainingPercent!!, 0.001)
        assertTrue(usage.allowance.connected)
        assertEquals(10L, usage.usage.messages)
        assertEquals(1, usage.usage.days.size)
        assertEquals("2026-12-22", usage.usage.days[0].date)
        assertEquals(20L, usage.usage.days[0].outputTokens)
    }

    @Test
    fun `usage rejects negative counters and bad percent`() {
        expectContractFailure(
            """{"subscription":{"active":true,"lifetime":false},"allowance":{"remainingPercent":150,"active":true,"lifetime":false,"connected":true},"usage":{"messages":0,"inputTokens":0,"outputTokens":0,"days":[]}}""",
        ) { GerinAccountJson.parseUsage(it) }
        expectContractFailure(
            """{"subscription":{"active":true,"lifetime":false},"allowance":{"active":true,"lifetime":false,"connected":true},"usage":{"messages":-1,"inputTokens":0,"outputTokens":0,"days":[]}}""",
        ) { GerinAccountJson.parseUsage(it) }
    }

    // ---------- connectors ----------

    @Test
    fun `connectors parse providers without secrets`() {
        val providers = GerinAccountJson.parseConnectors(
            """{"providers":[{"id":"github","name":"GitHub","description":"Code","docs":"https://heygerin.com/docs/github","fields":[{"key":"token","label":"Token","secret":true}],"hint":"Use a fine-grained token","connected":true,"account":"octocat","connectedAt":"2026-12-22T21:57:47.988Z"}]}""",
        )
        val provider = providers.single()
        assertEquals("github", provider.id)
        assertTrue(provider.connected)
        assertEquals("octocat", provider.account)
        assertEquals(1, provider.fields.size)
        assertTrue(provider.fields[0].secret)
        assertTrue(provider.connectedAtEpochMs!! > 0L)
    }

    @Test
    fun `connectors reject secret-shaped response keys`() {
        expectContractFailure(
            """{"providers":[{"id":"github","name":"GitHub","fields":[],"connected":false,"apiToken":"leak"}]}""",
        ) { GerinAccountJson.parseConnectors(it) }
        expectContractFailure(
            """{"providers":[{"id":"github","name":"GitHub","fields":[{"key":"token","label":"T","secret":true,"password":"leak"}],"connected":false}]}""",
        ) { GerinAccountJson.parseConnectors(it) }
    }

    @Test
    fun `connectors reject duplicate ids`() {
        expectContractFailure(
            """{"providers":[{"id":"a","name":"A","fields":[],"connected":false},{"id":"a","name":"B","fields":[],"connected":false}]}""",
        ) { GerinAccountJson.parseConnectors(it) }
    }

    // ---------- connections: exact fixture arrays ----------

    @Test
    fun `connections parse the exact fixture with empty accounts arrays`() {
        // Durry live fixture shape: gmail.accounts and email.accounts are JSON arrays.
        val connections = GerinAccountJson.parseConnections(
            """{"calendar":{"connected":false,"timeZone":null,"lastSyncAt":null,"lastError":null,"imported":0,"host":null},"gmail":{"connected":false,"address":null,"accounts":[],"lastCheckAt":null,"lastError":null},"email":{"connected":false,"accounts":[],"lastError":null}}""",
        )
        assertFalse(connections.calendar.connected)
        assertFalse(connections.gmail.connected)
        assertTrue(connections.gmail.accounts.isEmpty())
        assertTrue(connections.email.accounts.isEmpty())
        assertEquals(0, connections.gmail.accounts.size)
    }

    @Test
    fun `connections parse populated accounts arrays`() {
        val connections = GerinAccountJson.parseConnections(
            """{"calendar":{"connected":true,"timeZone":"Europe/Prague","lastSyncAt":"2026-12-22T21:57:47.988Z","lastError":null,"imported":12,"host":"calendar.example.com"},"gmail":{"connected":true,"address":"user@gmail.com","accounts":[{"address":"user@gmail.com","label":"Personal"},{"address":"work@gmail.com"}],"lastCheckAt":"2026-12-22T21:58:47.988Z","lastError":null},"email":{"connected":true,"accounts":[{"address":"user@gmail.com"}],"lastError":null}}""",
        )
        assertTrue(connections.calendar.connected)
        assertEquals(12L, connections.calendar.imported)
        assertEquals(2, connections.gmail.accounts.size)
        assertEquals("user@gmail.com", connections.gmail.accounts[0].address)
        assertEquals("Personal", connections.gmail.accounts[0].label)
        assertEquals("work@gmail.com", connections.gmail.accounts[1].address)
        assertNull(connections.gmail.accounts[1].label)
        assertEquals(1, connections.email.accounts.size)
    }

    @Test
    fun `connections reject numeric legacy accounts count`() {
        // The documented shape is the array; a numeric count is not guessed.
        expectContractFailure(
            """{"calendar":{"connected":false},"gmail":{"connected":false,"accounts":3},"email":{"connected":false,"accounts":[]}}""",
        ) { GerinAccountJson.parseConnections(it) }
    }

    @Test
    fun `connections reject invalid account addresses`() {
        expectContractFailure(
            """{"calendar":{"connected":false},"gmail":{"connected":true,"accounts":[{"address":"not-an-email"}]},"email":{"connected":false,"accounts":[]}}""",
        ) { GerinAccountJson.parseConnections(it) }
    }

    // ---------- schedules ----------

    private val taskId = "123e4567-e89b-42d3-a456-556642440000"

    @Test
    fun `schedules parse tasks with uuid ids`() {
        val tasks = GerinAccountJson.parseSchedules(
            """{"tasks":[{"id":"$taskId","title":"Daily","prompt":"Summarize","conversationId":"conv-1","status":"active","schedule":{"type":"daily","time":"09:00","timezone":"Europe/Prague","days":[1,2,3,4,5]},"nextRunAt":"2026-12-23T09:00:00Z","lastRunAt":"2026-12-22T09:00:00Z","lastOutcome":"ok","lastError":null,"runCount":7,"pending":{"phase":"claimed","runId":"run-1","jobId":"job-1","messageId":"message-1","claimedAt":"2026-12-23T08:59:00Z","dueAt":"2026-12-23T09:00:00Z","futureField":true},"createdAt":"2026-12-20T09:00:00Z","updatedAt":"2026-12-23T08:59:00Z"}]}""",
        )
        val task = tasks.single()
        assertEquals(taskId, task.id)
        assertEquals(7L, task.runCount)
        assertEquals("daily", task.schedule?.type)
        assertEquals("09:00", task.schedule?.time)
        assertEquals(listOf(1, 2, 3, 4, 5), task.schedule?.days)
        assertEquals("claimed", task.pending?.phase)
        assertEquals("job-1", task.pending?.jobId)
        assertTrue(task.pending?.claimedAtEpochMs!! > 0L)
        assertTrue(task.pending?.dueAtEpochMs!! > 0L)
        assertTrue(task.pending?.rawJson!!.contains("futureField"))
        assertTrue(task.createdAtEpochMs!! > 0L)
        assertTrue(task.updatedAtEpochMs!! > 0L)
        assertTrue(task.nextRunAtEpochMs!! > 0L)
    }

    @Test
    fun `schedules reject uppercase and wrong-length ids`() {
        expectContractFailure(
            """{"tasks":[{"id":"123E4567-E89B-42D3-A456-556642440000"}]}""",
        ) { GerinAccountJson.parseSchedules(it) }
        expectContractFailure(
            """{"tasks":[{"id":"short-id"}]}""",
        ) { GerinAccountJson.parseSchedules(it) }
        expectContractFailure(
            """{"tasks":[{"id":"123e4567-e89b-42d3-a456-55664244000"}]}""",
        ) { GerinAccountJson.parseSchedules(it) }
    }

    @Test
    fun `schedule action ack verifies echoed identity`() {
        GerinAccountJson.parseScheduleActionAck(
            """{"id":"$taskId","action":"pause","status":"paused"}""",
            taskId,
            "pause",
        )
        expectContractFailure("""{"id":"other","action":"pause"}""") {
            GerinAccountJson.parseScheduleActionAck(it, taskId, "pause")
        }
        expectContractFailure("""{"id":"$taskId","action":"resume"}""") {
            GerinAccountJson.parseScheduleActionAck(it, taskId, "pause")
        }
    }

    // ---------- watches ----------

    @Test
    fun `watches parse and reject invalid urls or modes`() {
        val watches = GerinAccountJson.parseWatches(
            """{"watches":[{"id":"w1","url":"https://example.com/page","title":"Page","mode":"zmena","expression":null,"intervalMinutes":60,"active":true,"lastError":null}]}""",
        )
        assertEquals("w1", watches.single().id)
        assertTrue(watches.single().active)
        expectContractFailure(
            """{"watches":[{"id":"w1","url":"http://127.0.0.1/admin","mode":"zmena"}]}""",
        ) { GerinAccountJson.parseWatches(it) }
        expectContractFailure(
            """{"watches":[{"id":"w1","url":"https://example.com","mode":"bogus"}]}""",
        ) { GerinAccountJson.parseWatches(it) }
    }

    @Test
    fun `watch mutation ack verifies id echo`() {
        assertEquals("w1", GerinAccountJson.parseWatchMutationAck("""{"id":"w1"}""", expectedId = "w1"))
        assertNull(GerinAccountJson.parseWatchMutationAck("""{"ok":true}""", expectedId = "w1"))
        expectContractFailure("""{"id":"w2"}""") {
            GerinAccountJson.parseWatchMutationAck(it, expectedId = "w1")
        }
    }

    // ---------- brain ----------

    @Test
    fun `brain list parses path-shaped node ids`() {
        val brain = GerinAccountJson.parseBrainList(
            """{"nodes":[{"id":"hermes/SOUL.md","title":"SOUL","type":"file","words":120,"links":3},{"id":"dreams/2026-12-22.md","title":null,"type":null,"words":null,"links":null}],"edges":[{"from":"hermes/SOUL.md","to":"dreams/2026-12-22.md"}],"brokenLinks":["missing/node.md"]}""",
        )
        assertEquals(2, brain.nodes.size)
        assertEquals("hermes/SOUL.md", brain.nodes[0].id)
        assertEquals(1, brain.edges.size)
        assertEquals(listOf("missing/node.md"), brain.brokenLinks)
    }

    @Test
    fun `brain list accepts live link id arrays`() {
        val brain = GerinAccountJson.parseBrainList(
            """{"nodes":[{"id":"hermes/SOUL.md","title":"SOUL","type":"soul","words":290,"links":["dreams/2026-12-22.md"]}],"edges":[{"from":"dreams/INDEX.md","to":"dreams/2026-12-22.md"}],"brokenLinks":["DREAM"]}""",
        )
        assertEquals(listOf("dreams/2026-12-22.md"), brain.nodes.single().links)
        assertEquals(1L, brain.nodes.single().linkCount)
    }

    @Test
    fun `brain list treats ids as opaque and rejects controls`() {
        val brain = GerinAccountJson.parseBrainList(
            """{"nodes":[{"id":"../opaque-server-id"}],"edges":[{"from":"a.md","to":"/opaque/id"}],"brokenLinks":["DREAM"]}""",
        )
        assertEquals("../opaque-server-id", brain.nodes.single().id)
        expectContractFailure(
            """{"nodes":[{"id":"bad\u0000id"}],"edges":[],"brokenLinks":[]}""",
        ) { GerinAccountJson.parseBrainList(it) }
    }

    @Test
    fun `brain node detail verifies the requested path echo`() {
        val detail = GerinAccountJson.parseBrainNode(
            """{"node":{"id":"hermes/SOUL.md","content":"# SOUL"}}""",
            "hermes/SOUL.md",
        )
        assertEquals("# SOUL", detail.content)
        expectContractFailure("""{"id":"other.md","content":"x"}""") {
            GerinAccountJson.parseBrainNode(it, "hermes/SOUL.md")
        }
    }

    // ---------- skills ----------

    @Test
    fun `skills list and detail parse`() {
        val list = GerinAccountJson.parseSkillsList(
            """{"skills":[{"path":"skills/demo/SKILL.md","name":"Demo","description":"D"}],"ready":true,"truncated":false}""",
        )
        assertTrue(list.ready)
        assertEquals("skills/demo/SKILL.md", list.skills.single().path)
        val detail = GerinAccountJson.parseSkillDetail(
            """{"path":"skills/demo/SKILL.md","content":"# Demo"}""",
            "skills/demo/SKILL.md",
        )
        assertEquals("# Demo", detail.content)
        expectContractFailure("""{"path":"other/SKILL.md","content":"x"}""") {
            GerinAccountJson.parseSkillDetail(it, "skills/demo/SKILL.md")
        }
        expectContractFailure(
            """{"skills":[{"path":"../SKILL.md"}],"ready":true,"truncated":false}""",
        ) { GerinAccountJson.parseSkillsList(it) }
    }

    // ---------- agent documents ----------

    @Test
    fun `agent documents parse text and flag forms of soul and memory`() {
        val docs = GerinAccountJson.parseAgentDocuments(
            """{"ready":true,"soul":"# SOUL text","memory":true,"soulVersion":"v1","memoryVersion":"v2","name":"Gerin","instructions":"Be helpful","behavior":"Calm","heartbeat":{"enabled":true,"intervalMinutes":60,"prompt":"Check","conversationId":"conv-1","lastRun":"2026-12-22T21:57:47.988Z"},"timeZone":"Europe/Prague"}""",
        )
        assertTrue(docs.ready)
        assertEquals("# SOUL text", docs.soulContent)
        assertTrue(docs.soulAvailable)
        assertNull(docs.memoryContent)
        assertTrue(docs.memoryAvailable)
        assertEquals("v1", docs.soulVersion)
        assertTrue(docs.heartbeat.enabled)
        assertEquals(60, docs.heartbeat.intervalMinutes)
        assertEquals("Europe/Prague", docs.timeZone)
    }

    @Test
    fun `agent documents reject wrong soul shape`() {
        expectContractFailure(
            """{"ready":true,"soul":42,"memory":false}""",
        ) { GerinAccountJson.parseAgentDocuments(it) }
    }

    // ---------- dreams ----------

    @Test
    fun `dreams list parses and rejects bad file names`() {
        val dreams = GerinAccountJson.parseDreamsList(
            """{"available":true,"files":[{"name":"2026-12-22.md","size":128}]}""",
        )
        assertTrue(dreams.available)
        assertEquals(128L, dreams.files.single().sizeBytes)
        expectContractFailure(
            """{"available":true,"files":[{"name":"../secret.md","size":1}]}""",
        ) { GerinAccountJson.parseDreamsList(it) }
    }

    @Test
    fun `dream file accepts json content and raw text`() {
        val json = GerinAccountJson.parseDreamFile(
            """{"files":[{"name":"2026-12-22.md","size":1253},{"name":"INDEX.md","size":227}],"name":"2026-12-22.md","content":"# Dream"}""",
            "2026-12-22.md",
        )
        assertEquals("# Dream", json.content)
        assertEquals(2, json.files.size)
        assertEquals(1253L, json.files[0].sizeBytes)
        val raw = GerinAccountJson.parseDreamFile("# Raw dream\ntext", "2026-12-22.md")
        assertEquals("# Raw dream\ntext", raw.content)
        expectContractFailure("""{"name":"other.md","content":"x"}""") {
            GerinAccountJson.parseDreamFile(it, "2026-12-22.md")
        }
        expectContractFailure("""{"name":"2026-12-22.md"}""") {
            GerinAccountJson.parseDreamFile(it, "2026-12-22.md")
        }
    }

    // ---------- timezone ----------

    @Test
    fun `timezone parses string and null and rejects invalid zones`() {
        assertEquals("Europe/Prague", GerinAccountJson.parseTimeZone("""{"timeZone":"Europe/Prague"}""").timeZone)
        assertNull(GerinAccountJson.parseTimeZone("""{"timeZone":null}""").timeZone)
        expectContractFailure("""{"timeZone":"Not/AZone"}""") { GerinAccountJson.parseTimeZone(it) }
        expectContractFailure("""{"other":1}""") { GerinAccountJson.parseTimeZone(it) }
    }

    // ---------- request bodies ----------

    @Test
    fun `request bodies carry the documented fields`() {
        val connector = GerinAccountJson.connectorConnectBody("github", mapOf("token" to "secret"))
        assertTrue(connector.contains("\"provider\":\"github\""))
        assertTrue(connector.contains("\"token\":\"secret\""))
        val calendar = GerinAccountJson.calendarConnectBody("https://x.example/feed.ics", "Europe/Prague")
        assertTrue(calendar.contains("\"icsUrl\":\"https://x.example/feed.ics\""))
        assertTrue(calendar.contains("\"timeZone\":\"Europe/Prague\""))
        val gmail = GerinAccountJson.gmailConnectBody("user@gmail.com", "abcdefghijklmnop", null)
        assertTrue(gmail.contains("\"appPassword\":\"abcdefghijklmnop\""))
        assertFalse(gmail.contains("label"))
        val schedule = GerinAccountJson.scheduleActionBody("pause", taskId)
        assertTrue(schedule.contains("\"action\":\"pause\""))
        assertTrue(schedule.contains("\"id\":\"$taskId\""))
        val watch = GerinAccountJson.watchCreateBody("https://example.com", null, "zmena", null, 60)
        assertTrue(watch.contains("\"intervalMinutes\":60"))
        assertFalse(watch.contains("title"))
        assertEquals("""{"active":false}""", GerinAccountJson.watchPatchBody(false))
        assertEquals("""{"timeZone":null}""", GerinAccountJson.timeZoneBody(null))
        assertEquals("""{"timeZone":"UTC"}""", GerinAccountJson.timeZoneBody("UTC"))
    }
}
