package cz.kuclab.hertzchat.network.agent.features

import cz.kuclab.hertzchat.network.agent.AgentContractException
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GerinHistoryJsonTest {

    private val json = Json.Default

    private fun appUserJson(
        id: String,
        createdAt: String,
        text: String = "hello",
        origin: String = "app",
        appLinkId: String = "lnk_one",
        clientMessageId: String = "client-1",
        tools: String = "[]",
        extra: String = "",
    ): String =
        "{\"messageId\":\"$id\",\"role\":\"user\",\"origin\":\"$origin\",\"text\":\"$text\"," +
            "\"createdAt\":\"$createdAt\",\"final\":true,\"attachments\":[]," +
            "\"appLinkId\":\"$appLinkId\",\"clientMessageId\":\"$clientMessageId\",\"tools\":$tools$extra}"

    private fun assistantJson(
        id: String,
        createdAt: String,
        text: String = "answer",
        origin: String = "agent",
        content: String = "null",
        spaces: String = "[]",
        replyToOrigin: String = "null",
        extra: String = "",
    ): String =
        "{\"messageId\":\"$id\",\"role\":\"assistant\",\"origin\":\"$origin\",\"text\":\"$text\"," +
            "\"createdAt\":\"$createdAt\",\"final\":true,\"attachments\":[]," +
            "\"content\":$content,\"spaces\":$spaces,\"replyToOrigin\":$replyToOrigin$extra}"

    private fun pageJson(messages: String, nextBefore: String? = null, hasMore: Boolean = false, limit: Int = 100): String =
        "{\"messages\":[$messages],\"nextBefore\":${nextBefore?.let { "\"$it\"" } ?: "null"}," +
            "\"hasMore\":$hasMore,\"limit\":$limit}"

    private fun expectContractError(body: String, expectedLimit: Int? = null) {
        try {
            GerinHistoryJson.parseHistoryPage(body, expectedLimit)
            throw AssertionError("accepted invalid history page: $body")
        } catch (expected: AgentContractException) {
            // expected
        }
    }

    @Test
    fun `valid page with app user and assistant messages parses`() {
        val body = pageJson(
            appUserJson("m1", "2026-12-22T10:00:00Z", tools = "[\"search\"]") + "," +
                assistantJson(
                    "m2",
                    "2026-12-22T10:01:00Z",
                    content = "\"rich\"",
                    spaces = "[\"sp_one\"]",
                    replyToOrigin = "\"app\"",
                ),
            nextBefore = "m1",
            hasMore = true,
        )
        val page = GerinHistoryJson.parseHistoryPage(body, expectedLimit = 100)
        assertEquals(2, page.messages.size)
        val user = page.messages[0]
        assertEquals("m1", user.messageId)
        assertEquals("user", user.role)
        assertEquals("app", user.origin)
        assertTrue(user.fromMe)
        assertEquals("lnk_one", user.appLinkId)
        assertEquals("client-1", user.clientMessageId)
        assertEquals(json.parseToJsonElement("[\"search\"]"), user.tools)
        val assistant = page.messages[1]
        assertEquals("assistant", assistant.role)
        assertEquals(false, assistant.fromMe)
        assertEquals(json.parseToJsonElement("\"rich\""), assistant.content)
        assertEquals(json.parseToJsonElement("[\"sp_one\"]"), assistant.spaces)
        assertEquals("app", assistant.replyToOrigin)
        assertEquals("m1", page.nextBefore)
        assertEquals(true, page.hasMore)
        assertEquals(100, page.limit)
    }

    @Test
    fun `channel attachment filenames MIME and sizes are accepted`() {
        val body = pageJson(
            """{"messageId":"m1","role":"assistant","origin":"agent","text":"answer","createdAt":"2026-12-22T10:00:00Z","final":true,"attachments":[{"attachmentId":"file-1","filename":"report.pdf","mime":"application/pdf","size":245678}],"content":null,"spaces":[],"replyToOrigin":null}""",
        )
        val attachment = GerinHistoryJson.parseHistoryPage(body).messages.single().attachments.single()
        assertEquals("report.pdf", attachment.fileName)
        assertEquals("application/pdf", attachment.mimeType)
        assertEquals(245678L, attachment.sizeBytes)
    }

    @Test
    fun `nested tools content and spaces survive unchanged`() {
        val nestedTools = """[{"name":"search","args":{"query":"hertz","filters":{"deep":[1,2,{"x":true}]}}}]"""
        val nestedContent = """{"blocks":[{"type":"text","text":"hi"},{"type":"tool","call":{"id":"c1","input":{"a":{"b":[null,1.5]}}}}],"meta":{"version":2}}"""
        val nestedSpaces = """[{"id":"sp_one","ref":{"spaceId":"sp_one","meta":{"tags":["a","b"]}}}]"""
        val body = pageJson(
            appUserJson("m1", "2026-12-22T10:00:00Z", tools = nestedTools) + "," +
                assistantJson(
                    "m2",
                    "2026-12-22T10:01:00Z",
                    content = nestedContent,
                    spaces = nestedSpaces,
                ),
        )
        val page = GerinHistoryJson.parseHistoryPage(body)
        // Raw payloads are preserved byte-structure unchanged for the parent's parsers.
        assertEquals(json.parseToJsonElement(nestedTools), page.messages[0].tools)
        assertEquals(json.parseToJsonElement(nestedContent), page.messages[1].content)
        assertEquals(json.parseToJsonElement(nestedSpaces), page.messages[1].spaces)
        assertEquals(nestedTools, page.messages[0].tools.toString())
        assertEquals(nestedContent, page.messages[1].content.toString())
        assertEquals(nestedSpaces, page.messages[1].spaces.toString())
    }

    @Test
    fun `json null structured fields map to kotlin null`() {
        val page = GerinHistoryJson.parseHistoryPage(
            pageJson(
                appUserJson("m1", "2026-12-22T10:00:00Z", tools = "null") + "," +
                    assistantJson("m2", "2026-12-22T10:01:00Z", content = "null", spaces = "null"),
            ),
        )
        assertNull(page.messages[0].tools)
        assertNull(page.messages[1].content)
        assertNull(page.messages[1].spaces)
    }

    @Test
    fun `raw structured fields enforce a strict size bound`() {
        val under = "x".repeat(GerinHistoryContract.MAX_RAW_FIELD_BYTES - 64)
        val over = "x".repeat(GerinHistoryContract.MAX_RAW_FIELD_BYTES + 1)
        val okBody = pageJson(assistantJson("m1", "2026-12-22T10:00:00Z", content = "\"$under\""))
        assertEquals(under, GerinHistoryJson.parseHistoryPage(okBody).messages.single().content.toString().removeSurrounding("\""))
        val overBody = pageJson(assistantJson("m1", "2026-12-22T10:00:00Z", content = "\"$over\""))
        expectContractError(overBody)
        val overTools = pageJson(appUserJson("m1", "2026-12-22T10:00:00Z", tools = "[\"$over\"]"))
        expectContractError(overTools)
        val overSpaces = pageJson(assistantJson("m1", "2026-12-22T10:00:00Z", spaces = "[\"$over\"]"))
        expectContractError(overSpaces)
    }

    @Test
    fun `terminal page without nextBefore parses`() {
        val page = GerinHistoryJson.parseHistoryPage(
            pageJson(assistantJson("m1", "2026-12-22T10:00:00Z")),
        )
        assertNull(page.nextBefore)
        assertEquals(false, page.hasMore)
    }

    @Test
    fun `empty terminal page parses`() {
        val page = GerinHistoryJson.parseHistoryPage(pageJson(""))
        assertEquals(0, page.messages.size)
        assertNull(page.nextBefore)
    }

    @Test
    fun `limit outside the valid range is rejected`() {
        expectContractError(pageJson("", limit = 0))
        expectContractError(pageJson("", limit = 201))
    }

    @Test
    fun `limit mismatch with the request is rejected`() {
        expectContractError(pageJson("", limit = 50), expectedLimit = 100)
    }

    @Test
    fun `page larger than its limit is rejected`() {
        val body = pageJson(
            assistantJson("m1", "2026-12-22T10:00:00Z") + "," + assistantJson("m2", "2026-12-22T10:01:00Z"),
            limit = 1,
        )
        expectContractError(body)
    }

    @Test
    fun `invalid message ids are rejected`() {
        expectContractError(pageJson(appUserJson("../bad", "2026-12-22T10:00:00Z")))
        expectContractError(pageJson(assistantJson("bad id", "2026-12-22T10:00:00Z")))
    }

    @Test
    fun `unknown roles and origins are rejected`() {
        expectContractError(pageJson(appUserJson("m1", "2026-12-22T10:00:00Z").replace("\"role\":\"user\"", "\"role\":\"system\"")))
        expectContractError(pageJson(assistantJson("m1", "2026-12-22T10:00:00Z", origin = "unknown")))
    }

    @Test
    fun `web-origin user messages are never accepted`() {
        expectContractError(pageJson(appUserJson("m1", "2026-12-22T10:00:00Z", origin = "web")))
    }

    @Test
    fun `agent-origin user messages are never accepted`() {
        expectContractError(pageJson(appUserJson("m1", "2026-12-22T10:00:00Z", origin = "agent")))
    }

    @Test
    fun `assistant messages keep every known trigger origin`() {
        for (origin in listOf("agent", "app", "web")) {
            val page = GerinHistoryJson.parseHistoryPage(
                pageJson(assistantJson("m1", "2026-12-22T10:00:00Z", origin = origin)),
            )
            assertEquals(origin, page.messages.single().origin)
        }
    }

    @Test
    fun `history message carrying an event seq is flagged as a contract mismatch`() {
        expectContractError(
            pageJson(assistantJson("m1", "2026-12-22T10:00:00Z", extra = ",\"seq\":42")),
        )
        expectContractError(
            pageJson(appUserJson("m1", "2026-12-22T10:00:00Z", extra = ",\"seq\":7")),
        )
    }

    @Test
    fun `invalid timestamps are rejected`() {
        expectContractError(pageJson(assistantJson("m1", "not-a-time")))
        expectContractError(pageJson(assistantJson("m1", "1969-12-31T23:59:59Z")))
    }

    @Test
    fun `non-final history messages are rejected`() {
        expectContractError(
            pageJson(assistantJson("m1", "2026-12-22T10:00:00Z").replace("\"final\":true", "\"final\":false")),
        )
    }

    @Test
    fun `descending pages are rejected instead of silently reordered`() {
        val body = pageJson(
            assistantJson("m2", "2026-12-22T10:01:00Z") + "," + assistantJson("m1", "2026-12-22T10:00:00Z"),
        )
        expectContractError(body)
    }

    @Test
    fun `same-timestamp pages must ascend by messageId`() {
        val ok = pageJson(
            assistantJson("m1", "2026-12-22T10:00:00Z") + "," + assistantJson("m2", "2026-12-22T10:00:00Z"),
        )
        assertEquals(2, GerinHistoryJson.parseHistoryPage(ok).messages.size)
        val bad = pageJson(
            assistantJson("m2", "2026-12-22T10:00:00Z") + "," + assistantJson("m1", "2026-12-22T10:00:00Z"),
        )
        expectContractError(bad)
    }

    @Test
    fun `duplicate message ids in one page are rejected`() {
        val body = pageJson(
            assistantJson("m1", "2026-12-22T10:00:00Z") + "," + assistantJson("m1", "2026-12-22T10:01:00Z"),
        )
        expectContractError(body)
    }

    @Test
    fun `nextBefore must be the first returned messageId`() {
        val body = pageJson(
            assistantJson("m1", "2026-12-22T10:00:00Z") + "," + assistantJson("m2", "2026-12-22T10:01:00Z"),
            nextBefore = "m2",
            hasMore = true,
        )
        expectContractError(body)
    }

    @Test
    fun `hasMore without a nextBefore cursor is rejected`() {
        val body = pageJson(assistantJson("m1", "2026-12-22T10:00:00Z"), nextBefore = null, hasMore = true)
        expectContractError(body)
        val empty = pageJson("", nextBefore = null, hasMore = true)
        expectContractError(empty)
    }

    @Test
    fun `invalid nextBefore cursor format is rejected`() {
        val body = pageJson(
            assistantJson("m1", "2026-12-22T10:00:00Z"),
            nextBefore = "../bad",
            hasMore = true,
        )
        expectContractError(body)
    }

    @Test
    fun `app user messages require identity but allow legacy missing tools`() {
        expectContractError(
            pageJson(appUserJson("m1", "2026-12-22T10:00:00Z").replace("\"appLinkId\":\"lnk_one\",", "")),
        )
        expectContractError(
            pageJson(appUserJson("m1", "2026-12-22T10:00:00Z").replace("\"clientMessageId\":\"client-1\",", "")),
        )
        val legacy = GerinHistoryJson.parseHistoryPage(
            pageJson(appUserJson("m1", "2026-12-22T10:00:00Z").replace(",\"tools\":[]", "")),
        )
        assertNull(legacy.messages.single().tools)
        expectContractError(pageJson(appUserJson("m1", "2026-12-22T10:00:00Z", appLinkId = "../bad")))
        expectContractError(pageJson(appUserJson("m1", "2026-12-22T10:00:00Z", clientMessageId = " ")))
    }

    @Test
    fun `assistant messages allow legacy missing structured fields`() {
        val legacy = GerinHistoryJson.parseHistoryPage(
            pageJson(
                assistantJson("m1", "2026-12-22T10:00:00Z")
                    .replace("\"content\":null,", "")
                    .replace("\"spaces\":[],", "")
                    .replace(",\"replyToOrigin\":null", ""),
            ),
        )
        assertNull(legacy.messages.single().content)
        assertNull(legacy.messages.single().spaces)
        assertNull(legacy.messages.single().replyToOrigin)
        expectContractError(pageJson(assistantJson("m1", "2026-12-22T10:00:00Z", replyToOrigin = "\"nowhere\"")))
    }

    @Test
    fun `attachments are validated`() {
        val good = assistantJson("m1", "2026-12-22T10:00:00Z")
            .replace("\"attachments\":[]", "\"attachments\":[{\"attachmentId\":\"att_1\",\"fileName\":\"a.png\",\"mimeType\":\"image/png\",\"size\":12}]")
        val page = GerinHistoryJson.parseHistoryPage(pageJson(good))
        assertEquals("att_1", page.messages.single().attachments.single().attachmentId)
        assertEquals(12L, page.messages.single().attachments.single().sizeBytes)
        val bad = assistantJson("m1", "2026-12-22T10:00:00Z")
            .replace("\"attachments\":[]", "\"attachments\":[{\"attachmentId\":\"../bad\"}]")
        expectContractError(pageJson(bad))
    }

    @Test
    fun `delete result validates confirmation identity and origin`() {
        val result = GerinHistoryJson.parseDeleteResult(
            """{"deleted":true,"messageId":"m1","origin":"app"}""",
            expectedMessageId = "m1",
        )
        assertEquals(true, result.deleted)
        assertEquals("m1", result.messageId)
        assertEquals("app", result.origin)
    }

    @Test
    fun `delete result rejects unconfirmed mismatched and invalid origins`() {
        for (body in listOf(
            """{"deleted":false,"messageId":"m1","origin":"app"}""",
            """{"deleted":true,"messageId":"m2","origin":"app"}""",
            """{"deleted":true,"messageId":"m1","origin":"nowhere"}""",
            """{"deleted":true,"messageId":"../bad","origin":"app"}""",
            """{"messageId":"m1","origin":"app"}""",
        )) {
            try {
                GerinHistoryJson.parseDeleteResult(body, expectedMessageId = "m1")
                throw AssertionError("accepted invalid delete result: $body")
            } catch (expected: AgentContractException) {
                // expected
            }
        }
    }
}
