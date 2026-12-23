package cz.kuclab.hertzchat.network.agent.features

import cz.kuclab.hertzchat.network.agent.AgentApiException
import cz.kuclab.hertzchat.network.agent.AgentContractException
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

class GerinPreviewApiTest {

    private data class CapturedRequest(
        val method: String,
        val path: String,
        val query: String?,
        val authorization: String?,
    )

    private fun api(
        status: Int,
        body: ByteArray,
        contentType: String = "application/json",
        headers: Map<String, String> = emptyMap(),
        onRequest: (CapturedRequest) -> Unit = {},
    ): GerinPreviewApi {
        val interceptor = Interceptor { chain ->
            val request = chain.request()
            onRequest(
                CapturedRequest(
                    method = request.method,
                    path = request.url.encodedPath,
                    query = request.url.encodedQuery,
                    authorization = request.header("Authorization"),
                ),
            )
            val builder = Response.Builder()
                .request(request)
                .protocol(Protocol.HTTP_1_1)
                .code(status)
                .message("unit-test")
                .body(body.toResponseBody(contentType.toMediaType()))
            headers.forEach { (name, value) -> builder.header(name, value) }
            builder.build()
        }
        return GerinPreviewApi("https://unit.test", OkHttpClient.Builder().addInterceptor(interceptor).build())
    }

    private fun apiJson(status: Int, body: String, onRequest: (CapturedRequest) -> Unit = {}): GerinPreviewApi =
        api(status, body.toByteArray(), "application/json", emptyMap(), onRequest)

    /** Minimal PNG-shaped payload: magic + IHDR header + padding. */
    private val pngBytes = byteArrayOf(
        0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
        0, 0, 0, 0x0D, 0x49, 0x48, 0x44, 0x52,
        0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0,
    )

    private val metaBody =
        """{"pages":["page-1.png","page-2.png"],"type":"pdf","name":"doc.pdf","download":"/app/api/agent/channel/v1/files/file-1","pageCount":2}"""

    @Test
    fun `meta uses the canonical preview path with bearer header only`() = runBlocking {
        lateinit var captured: CapturedRequest
        val api = apiJson(200, metaBody) { captured = it }
        val meta = api.meta("access-token", "file-1")
        assertEquals("GET", captured.method)
        assertEquals("/app/api/agent/channel/v1/files/file-1/preview", captured.path)
        assertEquals(null, captured.query)
        assertEquals("Bearer access-token", captured.authorization)
        assertTrue(!captured.path.contains("access-token"))
        assertEquals(2, meta.pageCount)
        assertEquals("file-1", meta.fileId)
    }

    @Test
    fun `meta rejects invalid file ids without any transport call`() = runBlocking {
        var calls = 0
        val api = apiJson(200, metaBody) { calls += 1 }
        for (bad in listOf("", "../etc", "a b", "x".repeat(129))) {
            try {
                api.meta("t", bad)
                fail("accepted file id '$bad'")
            } catch (expected: IllegalArgumentException) {
                // expected
            }
        }
        assertEquals(0, calls)
    }

    @Test
    fun `meta propagates server error codes`() = runBlocking {
        val api = apiJson(404, """{"error":{"code":"E_FILE_NOT_FOUND"}}""")
        try {
            api.meta("t", "file-1")
            fail("accepted 404")
        } catch (expected: AgentApiException) {
            assertEquals(404, expected.httpStatus)
            assertEquals("E_FILE_NOT_FOUND", expected.code)
        }
    }

    @Test
    fun `meta rejects metadata of a different file`() = runBlocking {
        val foreign = """{"pages":["page-1.png"],"type":"pdf","name":"d","download":"/app/api/agent/channel/v1/files/other","pageCount":1}"""
        val api = apiJson(200, foreign)
        try {
            api.meta("t", "file-1")
            fail("accepted foreign metadata")
        } catch (expected: AgentContractException) {
            // expected
        }
    }

    @Test
    fun `page uses the page query and returns validated PNG bytes`() = runBlocking {
        lateinit var captured: CapturedRequest
        val api = api(200, pngBytes, "image/png") { captured = it }
        val bytes = api.page("access-token", "file-1", 2)
        assertEquals("GET", captured.method)
        assertEquals("/app/api/agent/channel/v1/files/file-1/preview", captured.path)
        assertEquals("page=2", captured.query)
        assertEquals("Bearer access-token", captured.authorization)
        assertTrue(isPngBytes(bytes))
    }

    @Test
    fun `page validates the page number locally without transport`() = runBlocking {
        var calls = 0
        val api = api(200, pngBytes, "image/png") { calls += 1 }
        for (bad in listOf(0, -1, 101)) {
            try {
                api.page("t", "file-1", bad)
                fail("accepted page $bad")
            } catch (expected: IllegalArgumentException) {
                // expected
            }
        }
        assertEquals(0, calls)
    }

    @Test
    fun `page rejects non-PNG bodies even with a 200`() = runBlocking {
        val api = api(200, "<html>error page</html>".toByteArray(), "text/html")
        try {
            api.page("t", "file-1", 1)
            fail("accepted non-PNG content type")
        } catch (expected: AgentContractException) {
            // expected
        }
        // PNG content type but wrong magic must also fail.
        val fakePng = api(200, "not really a png........".toByteArray(), "image/png")
        try {
            fakePng.page("t", "file-1", 1)
            fail("accepted wrong magic")
        } catch (expected: AgentContractException) {
            // expected
        }
    }

    @Test
    fun `page enforces the byte cap from Content-Length and from the stream`() = runBlocking {
        val stated = api(
            200,
            pngBytes,
            "image/png",
            headers = mapOf("Content-Length" to "99999999"),
        )
        try {
            stated.page("t", "file-1", 1, maxBytes = 1024L)
            fail("accepted oversized Content-Length")
        } catch (expected: GerinPreviewLocalException) {
            assertEquals(GerinPreviewContract.ERROR_TOO_LARGE, expected.code)
        }
        // No Content-Length: the streaming cap must catch it.
        val streamed = api(200, ByteArray(4096) { 0x41 }, "image/png")
        try {
            streamed.page("t", "file-1", 1, maxBytes = 1024L)
            fail("accepted oversized stream")
        } catch (expected: GerinPreviewLocalException) {
            assertEquals(GerinPreviewContract.ERROR_TOO_LARGE, expected.code)
        }
    }

    @Test
    fun `page propagates the documented server error codes`() = runBlocking {
        val cases = listOf(
            413 to "E_PREVIEW_TOO_LARGE",
            415 to "E_PREVIEW_UNSUPPORTED",
            422 to "E_PREVIEW_FAILED",
            404 to "E_PREVIEW_PAGE_NOT_FOUND",
        )
        for ((status, code) in cases) {
            val api = apiJson(status, """{"error":{"code":"$code"}}""")
            try {
                api.page("t", "file-1", 1)
                fail("accepted HTTP $status")
            } catch (expected: AgentApiException) {
                assertEquals(status, expected.httpStatus)
                assertEquals(code, expected.code)
            }
        }
    }

    @Test
    fun `redirects are never followed with the bearer token`() = runBlocking {
        var calls = 0
        val api = apiJson(302, "") { calls += 1 }
        try {
            api.meta("t", "file-1")
            fail("accepted redirect")
        } catch (expected: AgentApiException) {
            assertEquals(302, expected.httpStatus)
        }
        assertEquals(1, calls)
    }
}
