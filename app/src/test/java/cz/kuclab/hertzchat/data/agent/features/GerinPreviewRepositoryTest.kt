package cz.kuclab.hertzchat.data.agent.features

import cz.kuclab.hertzchat.data.agent.NotPairedException
import cz.kuclab.hertzchat.network.agent.AgentApiException
import cz.kuclab.hertzchat.network.agent.AgentContractException
import cz.kuclab.hertzchat.network.agent.AgentSession
import cz.kuclab.hertzchat.network.agent.features.AgentScopeException
import cz.kuclab.hertzchat.network.agent.features.GerinPreviewApi
import cz.kuclab.hertzchat.network.agent.features.GerinPreviewContract
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class GerinPreviewRepositoryTest {

    private class FakeSessions(
        private val session: AgentSession?,
    ) : GerinFeatureSessionAccess {
        var calls = 0
        override suspend fun <T> withFreshSession(block: suspend (AgentSession) -> T): T {
            calls += 1
            return block(session ?: throw NotPairedException())
        }
    }

    private data class Captured(
        val method: String,
        val path: String,
        val query: String?,
        val authorization: String?,
    )

    private class FakeTransport(
        private val handler: (Captured) -> Triple<Int, ByteArray, String>,
    ) {
        val requests = mutableListOf<Captured>()
        val client: OkHttpClient = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                val request = chain.request()
                val captured = Captured(
                    method = request.method,
                    path = request.url.encodedPath,
                    query = request.url.encodedQuery,
                    authorization = request.header("Authorization"),
                )
                requests += captured
                val (status, body, contentType) = handler(captured)
                Response.Builder()
                    .request(request)
                    .protocol(Protocol.HTTP_1_1)
                    .code(status)
                    .message("unit-test")
                    .body(body.toResponseBody(contentType.toMediaType()))
                    .build()
            })
            .build()
    }

    private fun session(scopes: Set<String> = setOf("gerin.agent.read")) = AgentSession(
        accessToken = "access-token",
        refreshToken = "refresh-token",
        expiresAtEpochMs = Long.MAX_VALUE,
        linkId = "link-1",
        conversationId = "conversation-1",
        baselineSeq = 0L,
        scopes = scopes,
    )

    private val pngBytes = byteArrayOf(
        0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
        0, 0, 0, 0x0D, 0x49, 0x48, 0x44, 0x52,
        0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0,
    )

    private fun metaBody(fileId: String = "file-1", pageCount: Int = 2): String {
        val pages = (1..pageCount).joinToString(",") { "\"page-$it.png\"" }
        return """{"pages":[$pages],"type":"pdf","name":"doc.pdf","download":"/app/api/agent/channel/v1/files/$fileId","pageCount":$pageCount}"""
    }

    private fun repository(
        sessions: GerinFeatureSessionAccess,
        handler: (Captured) -> Triple<Int, ByteArray, String>,
    ): Pair<GerinPreviewRepository, FakeTransport> {
        val transport = FakeTransport(handler)
        return GerinPreviewRepository(sessions, GerinPreviewApi("https://unit.test", transport.client)) to transport
    }

    @Test
    fun `meta loads through the shared session with the read scope`() = runBlocking {
        val sessions = FakeSessions(session())
        val (repo, transport) = repository(sessions) { _ ->
            Triple(200, metaBody().toByteArray(), "application/json")
        }
        val meta = repo.meta("file-1")
        assertEquals(2, meta.pageCount)
        assertEquals(1, sessions.calls)
        val request = transport.requests.single()
        assertEquals("/app/api/agent/channel/v1/files/file-1/preview", request.path)
        assertEquals("Bearer access-token", request.authorization)
    }

    @Test
    fun `page loads PNG bytes for a valid page`() = runBlocking {
        val (repo, transport) = repository(FakeSessions(session())) { captured ->
            if (captured.query == "page=2") {
                Triple(200, pngBytes, "image/png")
            } else {
                Triple(200, metaBody().toByteArray(), "application/json")
            }
        }
        val bytes = repo.page("file-1", 2, pageCount = 2)
        assertTrue(bytes.isNotEmpty())
        assertEquals("page=2", transport.requests.single().query)
    }

    @Test
    fun `missing read scope fails before any transport call`() = runBlocking {
        val sessions = FakeSessions(session(scopes = setOf("gerin.agent.write")))
        val (repo, transport) = repository(sessions) { _ ->
            Triple(200, metaBody().toByteArray(), "application/json")
        }
        try {
            repo.meta("file-1")
            fail("accepted missing scope")
        } catch (expected: AgentScopeException) {
            assertEquals(GerinPreviewContract.SCOPE_READ, expected.requiredScope)
        }
        assertEquals(0, transport.requests.size)
        assertEquals(GerinPreviewContract.ERROR_SCOPE_DENIED, previewErrorCode(AgentScopeException("s")))
    }

    @Test
    fun `not paired maps to NOT_PAIRED`() = runBlocking {
        val (repo, transport) = repository(FakeSessions(null)) { _ ->
            Triple(200, metaBody().toByteArray(), "application/json")
        }
        try {
            repo.meta("file-1")
            fail("accepted not-paired session")
        } catch (expected: NotPairedException) {
            // expected
        }
        assertEquals(0, transport.requests.size)
        assertEquals("NOT_PAIRED", previewErrorCode(NotPairedException()))
    }

    @Test
    fun `invalid file ids and pages fail locally without transport`() = runBlocking {
        val (repo, transport) = repository(FakeSessions(session())) { _ ->
            Triple(200, metaBody().toByteArray(), "application/json")
        }
        try {
            repo.meta("../etc")
            fail("accepted invalid file id")
        } catch (expected: IllegalArgumentException) {
            // expected
        }
        try {
            repo.page("file-1", 0)
            fail("accepted page 0")
        } catch (expected: IllegalArgumentException) {
            // expected
        }
        try {
            repo.page("file-1", 101)
            fail("accepted page 101")
        } catch (expected: IllegalArgumentException) {
            // expected
        }
        try {
            repo.page("file-1", 3, pageCount = 2)
            fail("accepted page beyond pageCount")
        } catch (expected: IllegalArgumentException) {
            // expected
        }
        assertEquals(0, transport.requests.size)
        assertEquals("PREVIEW_INVALID_REQUEST", previewErrorCode(IllegalArgumentException("x")))
    }

    @Test
    fun `server error codes propagate through the repository`() = runBlocking {
        val (repo, _) = repository(FakeSessions(session())) { _ ->
            Triple(404, """{"error":{"code":"E_PREVIEW_PAGE_NOT_FOUND"}}""".toByteArray(), "application/json")
        }
        try {
            repo.page("file-1", 1)
            fail("accepted 404")
        } catch (expected: AgentApiException) {
            assertEquals("E_PREVIEW_PAGE_NOT_FOUND", expected.code)
            assertEquals("E_PREVIEW_PAGE_NOT_FOUND", previewErrorCode(expected))
        }
    }

    @Test
    fun `contract violations map to PREVIEW_CONTRACT_ERROR`() = runBlocking {
        val (repo, _) = repository(FakeSessions(session())) { _ ->
            // Metadata whose download path points at a different file.
            Triple(200, metaBody(fileId = "other").toByteArray(), "application/json")
        }
        try {
            repo.meta("file-1")
            fail("accepted foreign metadata")
        } catch (expected: AgentContractException) {
            assertEquals("PREVIEW_CONTRACT_ERROR", previewErrorCode(expected))
        }
    }

    @Test
    fun `error code mapping covers the stable UI codes`() {
        assertEquals("E_PREVIEW_FAILED", previewErrorCode(AgentApiException(422, "E_PREVIEW_FAILED")))
        assertEquals("E_PREVIEW_TOO_LARGE", previewErrorCode(AgentApiException(413, "E_PREVIEW_TOO_LARGE")))
        assertEquals("PREVIEW_CONTRACT_ERROR", previewErrorCode(AgentContractException("x")))
        assertEquals("PREVIEW_NETWORK_ERROR", previewErrorCode(RuntimeException("boom")))
    }
}
