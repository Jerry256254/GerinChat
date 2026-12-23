package cz.kuclab.hertzchat.network.agent.features

import cz.kuclab.hertzchat.network.agent.AgentContractException
import cz.kuclab.hertzchat.network.agent.GerinAgentApi
import cz.kuclab.hertzchat.network.agent.GerinAgentJson
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GerinAgentJobsListTest {
    private val active = """{"jobId":"job-1","conversationId":"conversation-1","messageId":"message-1","state":"bezi","code":null,"resultMessageId":null,"stopped":false,"terminal":false,"createdAt":"2026-12-22T21:57:47.988Z","updatedAt":"2026-12-22T21:57:48.988Z"}"""

    @Test
    fun `jobs list parses shared active snapshots`() {
        val jobs = GerinAgentJson.parseJobList("""{"jobs":[$active]}""")
        assertEquals(1, jobs.size)
        assertEquals("job-1", jobs.single().jobId)
        assertTrue(jobs.single().active)
    }

    @Test
    fun `jobs list rejects duplicates and missing array`() {
        listOf(
            """{"jobs":[$active,$active]}""",
            """{}""",
        ).forEach { body ->
            try {
                GerinAgentJson.parseJobList(body)
                throw AssertionError("accepted invalid jobs list")
            } catch (expected: AgentContractException) {
                // expected
            }
        }
    }

    @Test
    fun `jobs API uses collection GET with bearer token`() = runBlocking {
        val transport = FakeFeatureTransport { 200 to """{"jobs":[$active]}""" }
        val api = GerinAgentApi("https://unit.test", transport.client)
        val jobs = api.jobs("access-token")
        assertEquals(1, jobs.size)
        val request = transport.requests.single()
        assertEquals("GET", request.method)
        assertEquals("/app/api/agent/channel/v1/jobs", request.path)
        assertEquals("Bearer access-token", request.authorization)
    }
}
