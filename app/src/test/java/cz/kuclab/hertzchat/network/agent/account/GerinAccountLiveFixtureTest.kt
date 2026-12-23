package cz.kuclab.hertzchat.network.agent.account

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Exact public shapes from Durry's anonymized live account fixture. */
class GerinAccountLiveFixtureTest {
    @Test
    fun `live usage and connections fixtures parse`() {
        val usage = GerinAccountJson.parseUsage(
            """{"subscription":{"active":true,"state":"active","expiresAt":"2099-12-31T23:59:59+00:00","lifetime":true},"allowance":{"remainingPercent":100,"resetAt":"2027-01-21T18:24:54.984Z","active":true,"lifetime":true,"connected":true},"usage":{"messages":28,"inputTokens":0,"outputTokens":0,"days":[{"date":"2026-12-22","messages":6,"inputTokens":0,"outputTokens":0}]}}""",
        )
        assertEquals(28L, usage.usage.messages)
        assertEquals(6L, usage.usage.days.single().messages)
        val connections = GerinAccountJson.parseConnections(
            """{"calendar":{"connected":false,"timeZone":"","lastSyncAt":"","lastError":"","imported":0,"host":""},"gmail":{"connected":false,"address":"","accounts":[],"lastCheckAt":"","lastError":""},"email":{"connected":false,"accounts":[],"lastError":""}}""",
        )
        assertTrue(connections.gmail.accounts.isEmpty())
        assertTrue(connections.email.accounts.isEmpty())
    }

    @Test
    fun `live brain skills documents dreams and timezone fixtures parse`() {
        val brain = GerinAccountJson.parseBrainList(
            """{"nodes":[{"id":"hermes/SOUL.md","title":"SOUL","type":"soul","words":290,"links":[]}],"edges":[{"from":"dreams/INDEX.md","to":"dreams/2026-12-22.md"}],"brokenLinks":["DREAM"]}""",
        )
        assertEquals(emptyList<String>(), brain.nodes.single().links)
        val skills = GerinAccountJson.parseSkillsList(
            """{"skills":[{"path":"software-development/codebase-inspection/SKILL.md","name":"codebase-inspection","description":"Inspect codebases..."}],"ready":true,"truncated":false}""",
        )
        assertEquals("codebase-inspection", skills.skills.single().name)
        val documents = GerinAccountJson.parseAgentDocuments(
            """{"ready":true,"soul":"<redacted SOUL.md>","memory":"","soulVersion":"<sha256>","memoryVersion":"<sha256>","name":"Gerin","instructions":"","behavior":"balanced","heartbeat":{"enabled":false,"intervalMinutes":30,"prompt":"","conversationId":null,"lastRun":null},"timeZone":null}""",
        )
        assertEquals("Gerin", documents.name)
        val dreams = GerinAccountJson.parseDreamsList(
            """{"available":true,"files":[{"name":"2026-12-22.md","size":1253}]}""",
        )
        assertEquals(1253L, dreams.files.single().sizeBytes)
        assertEquals(null, GerinAccountJson.parseTimeZone("""{"timeZone":null}""").timeZone)
    }

    @Test
    fun `live connector fixture parses without exposing secrets`() {
        val providers = GerinAccountJson.parseConnectors(
            """{"providers":[{"id":"github","name":"GitHub","description":"Repositories, issues, pull requests and Actions.","docs":"https://github.com/settings/tokens","fields":[{"key":"token","label":"Personal access token","secret":true}],"hint":"Fine-grained token with repo and issues, or a classic token.","connected":false,"account":"","connectedAt":""}]}""",
        )
        assertEquals("github", providers.single().id)
        assertEquals("token", providers.single().fields.single().key)
    }
}
