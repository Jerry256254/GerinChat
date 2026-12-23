package cz.kuclab.hertzchat.data.agent.features

import cz.kuclab.hertzchat.data.agent.NotPairedException
import cz.kuclab.hertzchat.network.agent.AgentSession
import cz.kuclab.hertzchat.network.agent.features.CapturedFeatureRequest
import cz.kuclab.hertzchat.network.agent.features.FakeFeatureTransport
import cz.kuclab.hertzchat.network.agent.features.GerinDevicesApi
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GerinDevicesRepositoryTest {
    private class FakeSessions(
        private val session: AgentSession?,
    ) : GerinFeatureSessionAccess {
        override suspend fun <T> withFreshSession(block: suspend (AgentSession) -> T): T =
            block(session ?: throw NotPairedException())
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
        revocations: MutableList<String?>,
        handler: (CapturedFeatureRequest) -> Pair<Int, String>,
    ): Pair<GerinDevicesRepository, FakeFeatureTransport> {
        val transport = FakeFeatureTransport(handler)
        val repository = GerinDevicesRepository(
            sessions,
            GerinDevicesApi("https://unit.test", transport.client),
            CurrentLinkRevocationRunner { expected -> revocations += expected },
        )
        return repository to transport
    }

    @Test
    fun `current revoke tears down only after confirmed response`() = runBlocking {
        val revocations = mutableListOf<String?>()
        val (repo, transport) = repository(FakeSessions(session()), revocations) {
            200 to """{"revoked":true,"linkId":"link-1","alreadyRevoked":false}"""
        }
        assertTrue(repo.revoke("link-1"))
        assertEquals(listOf<String?>("link-1"), revocations)
        assertEquals("DELETE", transport.requests.single().method)
        assertEquals(null, repo.state.value.errorCode)
    }

    @Test
    fun `other device revoke does not tear down the current session`() = runBlocking {
        val revocations = mutableListOf<String?>()
        val (repo, _) = repository(FakeSessions(session()), revocations) {
            200 to """{"revoked":true,"linkId":"link-2","alreadyRevoked":false}"""
        }
        assertTrue(repo.revoke("link-2"))
        assertTrue(revocations.isEmpty())
    }

    @Test
    fun `network failure keeps session and reports error`() = runBlocking {
        val revocations = mutableListOf<String?>()
        val (repo, _) = repository(FakeSessions(session()), revocations) {
            503 to """{"error":{"code":"E_UNAVAILABLE","retryable":true}}"""
        }
        assertFalse(repo.revoke("link-1"))
        assertTrue(revocations.isEmpty())
        assertEquals("E_UNAVAILABLE", repo.state.value.errorCode)
        assertFalse(repo.state.value.busy)
    }

    @Test
    fun `reset prevents a stale device list from repopulating account state`() = runBlocking {
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val revocations = mutableListOf<String?>()
        val (repo, _) = repository(FakeSessions(session()), revocations) {
            entered.complete(Unit)
            runBlocking { release.await() }
            200 to """{"links":[{"linkId":"link-1","deviceName":"Old account","appVersion":"1","scopes":["gerin.agent.read"],"createdAt":"2026-12-22T21:57:47.988Z","lastSeenAt":"2026-12-22T21:58:47.988Z","revokedAt":null,"current":true}]}"""
        }
        val loading = async { repo.load() }
        entered.await()
        repo.reset()
        release.complete(Unit)
        loading.await()
        assertTrue(repo.state.value.links.isEmpty())
        assertFalse(repo.state.value.busy)
    }

    @Test
    fun `missing write scope is rejected before transport`() = runBlocking {
        val revocations = mutableListOf<String?>()
        val (repo, transport) = repository(FakeSessions(session(emptySet())), revocations) {
            200 to """{"revoked":true,"linkId":"link-1","alreadyRevoked":false}"""
        }
        assertFalse(repo.revoke("link-1"))
        assertEquals(0, transport.requests.size)
        assertEquals("E_FORBIDDEN_SCOPE", repo.state.value.errorCode)
        assertTrue(revocations.isEmpty())
    }
}
