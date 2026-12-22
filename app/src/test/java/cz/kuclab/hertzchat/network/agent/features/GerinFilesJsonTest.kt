package cz.kuclab.hertzchat.network.agent.features

import cz.kuclab.hertzchat.network.agent.AgentContractException
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GerinFilesJsonTest {
    private val checksum = "BA7816BF8F01CFEA414140DE5DAE2223B00361A396177A9CB410FF61F20015AD"

    private val entry =
        """{"id":"f1","filename":"a.txt","mime":"text/plain","sizeBytes":12,"checksum":null,"createdAt":"2026-12-22T21:57:47.988Z"}"""

    private fun pageJson(fields: Map<String, String>): String =
        fields.entries.joinToString(",") { (key, value) -> "\"$key\":$value" }.let { "{$it}" }

    private fun validPage(
        overrides: Map<String, String> = emptyMap(),
        omit: Set<String> = emptySet(),
    ): String {
        val fields = linkedMapOf(
            "files" to "[$entry]",
            "total" to "1",
            "limit" to "50",
            "offset" to "0",
            "hasMore" to "false",
            "usedBytes" to "12",
            "quotaBytes" to "4294967296",
        )
        fields.putAll(overrides)
        omit.forEach { fields.remove(it) }
        return pageJson(fields)
    }

    private fun expectContract(block: () -> Unit) {
        try {
            block()
            throw AssertionError("accepted invalid body")
        } catch (expected: AgentContractException) {
            // expected
        }
    }

    @Test
    fun `parses a full list page with quota counters`() {
        val second = entry
            .replace("\"id\":\"f1\"", "\"id\":\"f2\"")
            .replace("\"checksum\":null", "\"checksum\":\"$checksum\"")
            .replace("\"createdAt\":\"2026-12-22T21:57:47.988Z\"", "\"createdAt\":1766000000000")
        val page = GerinFilesJson.parseList(validPage(overrides = mapOf("files" to "[$entry,$second]", "total" to "2")))
        assertEquals(2, page.files.size)
        assertEquals(2, page.total)
        assertEquals(50, page.limit)
        assertEquals(0, page.offset)
        assertEquals(false, page.hasMore)
        assertEquals(12L, page.usedBytes)
        assertEquals(4294967296L, page.quotaBytes)
        val first = page.files[0]
        assertEquals("f1", first.id)
        assertEquals("a.txt", first.filename)
        assertEquals("text/plain", first.mime)
        assertEquals(12L, first.sizeBytes)
        assertNull(first.checksum)
        assertEquals(Instant.parse("2026-12-22T21:57:47.988Z").toEpochMilli(), first.createdAtEpochMs)
        val other = page.files[1]
        assertEquals("f2", other.id)
        assertEquals(checksum.lowercase(), other.checksum)
        assertEquals(1766000000000L, other.createdAtEpochMs)
    }

    @Test
    fun `rejects list pages with any missing field`() {
        listOf("files", "total", "limit", "offset", "hasMore", "usedBytes", "quotaBytes").forEach { field ->
            expectContract { GerinFilesJson.parseList(validPage(omit = setOf(field))) }
        }
    }

    @Test
    fun `rejects list pages with invalid values`() {
        expectContract { GerinFilesJson.parseList(validPage(overrides = mapOf("total" to "-1"))) }
        expectContract { GerinFilesJson.parseList(validPage(overrides = mapOf("limit" to "0"))) }
        expectContract { GerinFilesJson.parseList(validPage(overrides = mapOf("limit" to "101"))) }
        expectContract { GerinFilesJson.parseList(validPage(overrides = mapOf("offset" to "-1"))) }
        expectContract { GerinFilesJson.parseList(validPage(overrides = mapOf("usedBytes" to "-1"))) }
        expectContract { GerinFilesJson.parseList(validPage(overrides = mapOf("quotaBytes" to "0"))) }
        // More entries than the echoed limit is a contract violation.
        expectContract {
            GerinFilesJson.parseList(
                validPage(overrides = mapOf("files" to "[$entry,$entry]", "limit" to "1")),
            )
        }
    }

    @Test
    fun `rejects invalid file entries inside a list`() {
        val badId = entry.replace("\"id\":\"f1\"", "\"id\":\"../bad\"")
        expectContract { GerinFilesJson.parseList(validPage(overrides = mapOf("files" to "[$badId]"))) }
        val badSize = entry.replace("\"sizeBytes\":12", "\"sizeBytes\":-1")
        expectContract { GerinFilesJson.parseList(validPage(overrides = mapOf("files" to "[$badSize]"))) }
        val badChecksum = entry.replace("\"checksum\":null", "\"checksum\":\"short\"")
        expectContract { GerinFilesJson.parseList(validPage(overrides = mapOf("files" to "[$badChecksum]"))) }
    }

    @Test
    fun `rejects malformed list bodies`() {
        expectContract { GerinFilesJson.parseList("not json") }
        expectContract { GerinFilesJson.parseList("[1,2]") }
    }

    @Test
    fun `parses the upload and meta wrapper`() {
        val wrapper = "{\"file\":$entry}"
        val meta = GerinFilesJson.parseFileWrapper(wrapper)
        assertEquals("f1", meta.id)
        assertEquals(12L, meta.sizeBytes)
        assertNull(meta.checksum)
        // The optional data envelope is accepted like the other channel-v1 parsers.
        val enveloped = GerinFilesJson.parseFileWrapper("{\"data\":$wrapper}")
        assertEquals("f1", enveloped.id)
    }

    @Test
    fun `rejects bodies without the file wrapper`() {
        expectContract { GerinFilesJson.parseFileWrapper("{}") }
        expectContract { GerinFilesJson.parseFileWrapper("{\"file\":null}") }
        expectContract { GerinFilesJson.parseFileWrapper(entry) }
        expectContract { GerinFilesJson.parseFileWrapper("not json") }
    }

    @Test
    fun `mime falls back to octet-stream when absent`() {
        val noMime = entry.replace("\"mime\":\"text/plain\",", "")
        val meta = GerinFilesJson.parseFileWrapper("{\"file\":$noMime}")
        assertEquals("application/octet-stream", meta.mime)
    }

    @Test
    fun `explicit JSON nulls are treated as absent`() {
        // JsonNull is a JsonPrimitive whose content is the literal "null"; it must not leak through.
        val nullMime = entry.replace("\"mime\":\"text/plain\"", "\"mime\":null")
        val meta = GerinFilesJson.parseFileWrapper("{\"file\":$nullMime}")
        assertEquals("application/octet-stream", meta.mime)
        assertNull(meta.checksum)
        val nullCreated = entry.replace("\"createdAt\":\"2026-12-22T21:57:47.988Z\"", "\"createdAt\":null")
        expectContract { GerinFilesJson.parseFileWrapper("{\"file\":$nullCreated}") }
    }

    @Test
    fun `checksum must be sha256 hex when present`() {
        val bad = entry.replace("\"checksum\":null", "\"checksum\":\"nothex\"")
        expectContract { GerinFilesJson.parseFileWrapper("{\"file\":$bad}") }
        val good = entry.replace("\"checksum\":null", "\"checksum\":\"$checksum\"")
        val meta = GerinFilesJson.parseFileWrapper("{\"file\":$good}")
        assertEquals(checksum.lowercase(), meta.checksum)
    }

    @Test
    fun `delete requires an explicit confirmation`() {
        GerinFilesJson.parseDelete("{\"deleted\":true}")
        expectContract { GerinFilesJson.parseDelete("{\"deleted\":false}") }
        expectContract { GerinFilesJson.parseDelete("{}") }
        expectContract { GerinFilesJson.parseDelete("[]") }
    }

    @Test
    fun `hasMore true is preserved for pagination`() {
        val page = GerinFilesJson.parseList(validPage(overrides = mapOf("hasMore" to "true")))
        assertTrue(page.hasMore)
    }
}
