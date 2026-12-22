package cz.kuclab.hertzchat.network.agent.features

import cz.kuclab.hertzchat.network.agent.AgentApiException
import cz.kuclab.hertzchat.network.agent.AgentContractException
import java.io.File
import java.io.RandomAccessFile
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GerinFilesApiTest {
    private data class CapturedRequest(
        val method: String,
        val path: String,
        val query: String?,
        val authorization: String?,
        val body: ByteArray,
    )

    private fun apiBytes(
        status: Int,
        body: ByteArray,
        contentType: String = "application/json",
        headers: Map<String, String> = emptyMap(),
        onRequest: (CapturedRequest) -> Unit = {},
    ): GerinFilesApi {
        val interceptor = Interceptor { chain ->
            val request = chain.request()
            val buffer = Buffer()
            request.body?.writeTo(buffer)
            onRequest(
                CapturedRequest(
                    method = request.method,
                    path = request.url.encodedPath,
                    query = request.url.encodedQuery,
                    authorization = request.header("Authorization"),
                    body = buffer.readByteArray(),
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
        return GerinFilesApi("https://unit.test", OkHttpClient.Builder().addInterceptor(interceptor).build())
    }

    private fun api(status: Int, body: String, onRequest: (CapturedRequest) -> Unit = {}): GerinFilesApi =
        apiBytes(status, body.toByteArray(), "application/json", emptyMap(), onRequest)

    private val listBody =
        """{"files":[{"id":"f1","filename":"a.txt","mime":"text/plain","sizeBytes":12,"checksum":null,"createdAt":"2026-12-22T21:57:47.988Z"}],"total":1,"limit":50,"offset":0,"hasMore":false,"usedBytes":12,"quotaBytes":4294967296}"""

    private val fileWrapper =
        """{"file":{"id":"f2","filename":"note.txt","mime":"text/plain","sizeBytes":11,"checksum":"BA7816BF8F01CFEA414140DE5DAE2223B00361A396177A9CB410FF61F20015AD","createdAt":"2026-12-22T21:57:47.988Z"}}"""

    @Test
    fun `list uses only pagination query and maps quota fields`() = runBlocking {
        lateinit var captured: CapturedRequest
        val api = api(200, listBody) { captured = it }
        val page = api.list("access-token", limit = 50, offset = 0)
        assertEquals("GET", captured.method)
        assertEquals("/app/api/agent/channel/v1/files", captured.path)
        assertEquals("limit=50&offset=0", captured.query)
        assertEquals("Bearer access-token", captured.authorization)
        assertFalse(captured.path.contains("access-token"))
        assertEquals(1, page.total)
        assertEquals(50, page.limit)
        assertEquals(0, page.offset)
        assertFalse(page.hasMore)
        assertEquals(12L, page.usedBytes)
        assertEquals(4294967296L, page.quotaBytes)
        assertEquals(1, page.files.size)
        assertEquals("f1", page.files.first().id)
        assertEquals(12L, page.files.first().sizeBytes)
    }

    @Test
    fun `list paginates with explicit limit and offset`() = runBlocking {
        lateinit var captured: CapturedRequest
        val body =
            """{"files":[],"total":120,"limit":100,"offset":50,"hasMore":true,"usedBytes":100,"quotaBytes":4294967296}"""
        val api = api(200, body) { captured = it }
        val page = api.list("access-token", limit = 100, offset = 50)
        assertEquals("limit=100&offset=50", captured.query)
        assertTrue(page.hasMore)
        assertEquals(120, page.total)
        assertEquals(100, page.limit)
        assertEquals(50, page.offset)
    }

    @Test
    fun `list rejects invalid pagination without any transport call`() = runBlocking {
        var calls = 0
        val api = api(200, listBody) { calls += 1 }
        try {
            api.list("t", limit = 0)
            throw AssertionError("accepted limit 0")
        } catch (expected: IllegalArgumentException) {
            // expected
        }
        try {
            api.list("t", limit = 101)
            throw AssertionError("accepted limit 101")
        } catch (expected: IllegalArgumentException) {
            // expected
        }
        try {
            api.list("t", offset = -1)
            throw AssertionError("accepted negative offset")
        } catch (expected: IllegalArgumentException) {
            // expected
        }
        assertEquals(0, calls)
    }

    @Test
    fun `list rejects a non 200 status even with a valid body`() = runBlocking {
        val api = api(201, listBody)
        try {
            api.list("t")
            throw AssertionError("accepted wrong list status")
        } catch (expected: AgentContractException) {
            assertEquals("List files expected HTTP 200", expected.message)
        }
    }

    @Test
    fun `upload posts exactly one multipart field named file and parses 201`() = runBlocking {
        val temp = File.createTempFile("files-upload", ".txt")
        try {
            temp.writeText("hello files")
            lateinit var captured: CapturedRequest
            val api = api(201, fileWrapper) { captured = it }
            val meta = api.upload("access-token", temp, "text/plain", "note.txt")
            assertEquals("POST", captured.method)
            assertEquals("/app/api/agent/channel/v1/files", captured.path)
            assertNull(captured.query)
            assertEquals("Bearer access-token", captured.authorization)
            val bodyText = String(captured.body, Charsets.UTF_8)
            // Exactly one part, and its field name is exactly "file" (no chat clientUploadId).
            assertEquals(1, Regex("Content-Disposition: form-data;").findAll(bodyText).count())
            assertEquals(1, Regex("; name=\"").findAll(bodyText).count())
            assertTrue(bodyText.contains("name=\"file\""))
            assertTrue(bodyText.contains("filename=\"note.txt\""))
            assertFalse(bodyText.contains("clientUploadId"))
            assertTrue(bodyText.contains("hello files"))
            assertEquals("f2", meta.id)
            assertEquals("note.txt", meta.filename)
            assertEquals(11L, meta.sizeBytes)
            // Checksums are normalized to lowercase sha256 hex.
            assertEquals(
                "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
                meta.checksum,
            )
        } finally {
            temp.delete()
        }
    }

    @Test
    fun `upload rejects a non 201 status even with a valid body`() = runBlocking {
        val temp = File.createTempFile("files-upload", ".txt")
        try {
            temp.writeText("x")
            val api = api(200, fileWrapper)
            try {
                api.upload("t", temp, "text/plain", "n.txt")
                throw AssertionError("accepted wrong upload status")
            } catch (expected: AgentContractException) {
                assertEquals("Upload expected HTTP 201", expected.message)
            }
        } finally {
            temp.delete()
        }
    }

    @Test
    fun `upload enforces the 50MB local cap without transport`() = runBlocking {
        val huge = File.createTempFile("files-huge", ".bin")
        try {
            RandomAccessFile(huge, "rw").use { it.setLength(GerinFilesContract.MAX_FILE_BYTES + 1L) }
            var calls = 0
            val api = api(201, fileWrapper) { calls += 1 }
            try {
                api.upload("t", huge, "application/octet-stream", "huge.bin")
                throw AssertionError("accepted oversized upload")
            } catch (expected: GerinFilesLocalException) {
                assertEquals("E_FILE_TOO_LARGE", expected.code)
            }
            assertEquals(0, calls)
        } finally {
            huge.delete()
        }
    }

    @Test
    fun `upload rejects an empty file locally without transport`() = runBlocking {
        val empty = File.createTempFile("files-empty", ".txt")
        try {
            empty.writeText("")
            var calls = 0
            val api = api(201, fileWrapper) { calls += 1 }
            try {
                api.upload("t", empty, "text/plain", "empty.txt")
                throw AssertionError("accepted empty upload")
            } catch (expected: GerinFilesLocalException) {
                assertEquals("E_INVALID_FILE", expected.code)
            }
            assertEquals(0, calls)
        } finally {
            empty.delete()
        }
    }

    @Test
    fun `meta reads the file wrapper without query parameters`() = runBlocking {
        lateinit var captured: CapturedRequest
        val api = api(200, fileWrapper) { captured = it }
        val meta = api.meta("access-token", "f2")
        assertEquals("GET", captured.method)
        assertEquals("/app/api/agent/channel/v1/files/f2/meta", captured.path)
        assertNull(captured.query)
        assertEquals("Bearer access-token", captured.authorization)
        assertEquals("f2", meta.id)
    }

    @Test
    fun `download streams binary content into the destination`() = runBlocking {
        val directory = java.nio.file.Files.createTempDirectory("files-download").toFile()
        try {
            val content = byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8)
            lateinit var captured: CapturedRequest
            val api = apiBytes(200, content, "application/octet-stream") { captured = it }
            val destination = File(directory, "f1")
            val written = api.download("access-token", "f1", destination)
            assertEquals(content.size.toLong(), written)
            assertEquals("GET", captured.method)
            assertEquals("/app/api/agent/channel/v1/files/f1", captured.path)
            assertNull(captured.query)
            assertEquals("Bearer access-token", captured.authorization)
            assertTrue(destination.isFile)
            assertEquals(content.toList(), destination.readBytes().toList())
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun `download enforces the size cap and leaves no partial file`() = runBlocking {
        val directory = java.nio.file.Files.createTempDirectory("files-cap").toFile()
        try {
            val api = apiBytes(200, ByteArray(64) { it.toByte() }, "application/octet-stream")
            val destination = File(directory, "f1")
            try {
                api.download("t", "f1", destination, maxBytes = 10L)
                throw AssertionError("accepted oversized download")
            } catch (expected: GerinFilesLocalException) {
                assertEquals("E_FILE_TOO_LARGE", expected.code)
            }
            assertFalse(destination.exists())
            assertEquals(0, directory.listFiles()?.size ?: 0)
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun `download rejects an oversized Content-Length before streaming`() = runBlocking {
        val directory = java.nio.file.Files.createTempDirectory("files-length").toFile()
        try {
            val api = apiBytes(
                200,
                ByteArray(4),
                "application/octet-stream",
                mapOf("Content-Length" to "99999"),
            )
            val destination = File(directory, "f1")
            try {
                api.download("t", "f1", destination, maxBytes = 10L)
                throw AssertionError("accepted oversized content length")
            } catch (expected: GerinFilesLocalException) {
                assertEquals("E_FILE_TOO_LARGE", expected.code)
            }
            assertFalse(destination.exists())
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun `download maps contract errors before touching the destination`() = runBlocking {
        val directory = java.nio.file.Files.createTempDirectory("files-error").toFile()
        try {
            val api = api(404, """{"error":{"code":"E_FILE_NOT_FOUND"}}""")
            val destination = File(directory, "missing")
            try {
                api.download("t", "missing", destination)
                throw AssertionError("accepted missing file")
            } catch (expected: AgentApiException) {
                assertEquals(404, expected.httpStatus)
                assertEquals("E_FILE_NOT_FOUND", expected.code)
            }
            assertFalse(destination.exists())
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun `delete uses DELETE and requires the deleted confirmation`() = runBlocking {
        lateinit var captured: CapturedRequest
        val api = api(200, """{"deleted":true}""") { captured = it }
        api.delete("access-token", "f1")
        assertEquals("DELETE", captured.method)
        assertEquals("/app/api/agent/channel/v1/files/f1", captured.path)
        assertNull(captured.query)
        assertEquals("Bearer access-token", captured.authorization)
    }

    @Test
    fun `delete rejects an unconfirmed or wrong-status response`() = runBlocking {
        val unconfirmed = api(200, """{"deleted":false}""")
        try {
            unconfirmed.delete("t", "f1")
            throw AssertionError("accepted unconfirmed delete")
        } catch (expected: AgentContractException) {
            // expected
        }
        val wrongStatus = api(201, """{"deleted":true}""")
        try {
            wrongStatus.delete("t", "f1")
            throw AssertionError("accepted wrong delete status")
        } catch (expected: AgentContractException) {
            assertEquals("Delete expected HTTP 200", expected.message)
        }
    }

    @Test
    fun `error mapping preserves every files contract code`() = runBlocking {
        val cases = listOf(
            400 to "E_INVALID_FILE",
            415 to "E_UNSUPPORTED_MEDIA",
            413 to "E_FILE_TOO_LARGE",
            413 to "E_STORAGE_FULL",
            402 to "E_SUBSCRIPTION",
            404 to "E_FILE_NOT_FOUND",
            503 to "E_UNAVAILABLE",
        )
        cases.forEach { (status, code) ->
            val api = api(status, """{"error":{"code":"$code","retryable":${status >= 500}}}""")
            try {
                api.list("t")
                throw AssertionError("accepted $code")
            } catch (expected: AgentApiException) {
                assertEquals(status, expected.httpStatus)
                assertEquals(code, expected.code)
                assertEquals(status >= 500, expected.retryable)
            }
        }
    }

    @Test
    fun `unparseable error bodies fall back to the HTTP status`() = runBlocking {
        val api = api(503, "gateway timeout")
        try {
            api.list("t")
            throw AssertionError("accepted 503")
        } catch (expected: AgentApiException) {
            assertEquals(503, expected.httpStatus)
            assertEquals("HTTP_503", expected.code)
            assertTrue(expected.retryable)
        }
    }

    @Test
    fun `unsafe file ids never reach the transport`() = runBlocking {
        var calls = 0
        val api = api(200, listBody) { calls += 1 }
        val directory = java.nio.file.Files.createTempDirectory("files-ids").toFile()
        try {
            val unsafe = listOf("../private", "a/b", "a b", "", ".", "..", "x".repeat(129))
            unsafe.forEach { id ->
                try {
                    api.meta("t", id)
                    throw AssertionError("accepted unsafe meta id: $id")
                } catch (expected: IllegalArgumentException) {
                    // expected
                }
                try {
                    api.download("t", id, File(directory, "d"))
                    throw AssertionError("accepted unsafe download id: $id")
                } catch (expected: IllegalArgumentException) {
                    // expected
                }
                try {
                    api.delete("t", id)
                    throw AssertionError("accepted unsafe delete id: $id")
                } catch (expected: IllegalArgumentException) {
                    // expected
                }
            }
            assertEquals(0, calls)
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun `file id validation accepts only path-safe tokens`() {
        assertTrue(isValidAgentFileId("abc-DEF_123.txt"))
        assertTrue(isValidAgentFileId("f1"))
        assertFalse(isValidAgentFileId("../x"))
        assertFalse(isValidAgentFileId("a/b"))
        assertFalse(isValidAgentFileId("a b"))
        assertFalse(isValidAgentFileId(""))
        assertFalse(isValidAgentFileId("."))
        assertFalse(isValidAgentFileId(".."))
        assertFalse(isValidAgentFileId("x".repeat(129)))
    }

    @Test
    fun `checksum must be sha256 hex when present`() = runBlocking {
        val badChecksum = fileWrapper.replace(
            "\"BA7816BF8F01CFEA414140DE5DAE2223B00361A396177A9CB410FF61F20015AD\"",
            "\"not-a-sha256\"",
        )
        val metaApi = api(200, badChecksum)
        try {
            metaApi.meta("t", "f2")
            throw AssertionError("accepted malformed checksum")
        } catch (expected: AgentContractException) {
            // expected
        }
        val badListChecksum = listBody.replace("\"checksum\":null", "\"checksum\":\"xyz\"")
        val listApi = api(200, badListChecksum)
        try {
            listApi.list("t")
            throw AssertionError("accepted malformed list checksum")
        } catch (expected: AgentContractException) {
            // expected
        }
    }

    @Test
    fun `plain HTTP base URLs are rejected`() {
        try {
            GerinFilesApi("http://unit.test", OkHttpClient())
            throw AssertionError("accepted plain HTTP")
        } catch (expected: IllegalArgumentException) {
            // expected
        }
    }
}
